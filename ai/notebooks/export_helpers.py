"""Helper functions for Milestone 3C: Mobile ONNX Export & 80-Landmark Sign Lexicon Generation.

Contains:
  1. `OnnxEncoderWrapper` & `OnnxDecoderStepWrapper` for mobile-friendly ONNX export (`opset 17`).
  2. `export_and_verify_onnx_models()` to export `asl_encoder.onnx` and `asl_decoder_step.onnx`
     and verify numerical parity and greedy decoding against PyTorch.
  3. `build_sign_lexicon_80()` to construct the real How2Sign 80-landmark sign trajectory
     dictionary (`sign_lexicon_80.bin` + `sign_lexicon_index.json`) for Android `Text/Speech -> Sign`.
  4. `english_to_asl_gloss()` & `stitch_sign_trajectory()` (`lerp` transition blending) for AR playback.
"""

from __future__ import annotations

import json
from pathlib import Path
import shutil
import struct
import time
from typing import Any
import zipfile

import cv2
import mediapipe as mp
from mediapipe.tasks.python import BaseOptions, vision
import numpy as np
import onnx
from onnx.reference import ReferenceEvaluator
import pandas as pd
import torch
import torch.nn as nn
import torch.nn.functional as F
from tqdm.auto import tqdm

from helpers import (
    FEATURE_DIM,
    NUM_HOLISTIC_LANDMARKS,
    Vocabulary,
    _extract_80_points,
    clean_english_sentence,
)
from dataset import resample_sequence_lerp
from models import (
    BOW_FUSION_WEIGHT,
    KeypointSeq2SeqTransformer,
    canonicalize_landmarks_torch,
)

LEXICON_FRAMES_PER_SIGN = 24  # 1.2 seconds per sign at 20 FPS
TRANSITION_FRAMES = 6         # 0.3 seconds smooth lerp transition between signs


# ===========================================================================
# 1. Mobile ONNX Wrapper Modules (Android ONNX Runtime Compatible)
# ===========================================================================
def onnx_sinusoidal_pe(x: torch.Tensor, d_model: int = 128) -> torch.Tensor:
    """Compute sinusoidal positional encoding `[1, T, d_model]` dynamically for any sequence length `T`."""
    pos = torch.cumsum(torch.ones_like(x[:, :, :1]), dim=1) - 1.0  # [1, T, 1]
    div_term = torch.exp(
        torch.arange(0, d_model, 2, dtype=x.dtype, device=x.device) * (-np.log(10000.0) / d_model)
    ).view(1, 1, -1)
    angles = pos * div_term  # [1, T, d_model // 2]
    pe = torch.stack([torch.sin(angles), torch.cos(angles)], dim=-1).reshape(1, -1, d_model)
    return x + pe


def onnx_mha_forward(
    mha: nn.MultiheadAttention,
    query: torch.Tensor,
    key: torch.Tensor,
    value: torch.Tensor,
    attn_mask: torch.Tensor | None = None,
) -> torch.Tensor:
    """Dynamic-sequence-length multi-head attention using `-1` reshapes so ONNX works for any `T` or `L`."""
    num_heads = mha.num_heads
    head_dim = mha.embed_dim // num_heads
    w_q, w_k, w_v = mha.in_proj_weight.chunk(3, dim=0)
    b_q, b_k, b_v = mha.in_proj_bias.chunk(3, dim=0)

    q = F.linear(query, w_q, b_q).reshape(1, -1, num_heads, head_dim).transpose(1, 2)
    k = F.linear(key, w_k, b_k).reshape(1, -1, num_heads, head_dim).transpose(1, 2)
    v = F.linear(value, w_v, b_v).reshape(1, -1, num_heads, head_dim).transpose(1, 2)

    scores = torch.matmul(q, k.transpose(-2, -1)) * (1.0 / (head_dim ** 0.5))
    if attn_mask is not None:
        scores = scores + attn_mask
    weights = torch.softmax(scores, dim=-1)
    context = torch.matmul(weights, v).transpose(1, 2).reshape(1, -1, mha.embed_dim)
    return mha.out_proj(context)


class OnnxEncoderWrapper(nn.Module):
    """Exports the spatial-temporal encoder + visual Bag-of-Words head for arbitrary `[1, T, 240]` input.

    Unrolls PyTorch's MultiheadAttention into standard matrix ops so ONNX opset 17 / Android ONNX Runtime
    handles variable clip lengths (`T`) dynamically without frozen sequence shapes.
    """

    def __init__(self, model: KeypointSeq2SeqTransformer) -> None:
        super().__init__()
        self.encoder = model.encoder
        self.bow_attn = model.bow_attn
        self.bow_projection = model.bow_projection
        self.use_bow = bool(getattr(model, "use_bow", True))

    def forward(self, src_features: torch.Tensor) -> tuple[torch.Tensor, torch.Tensor]:
        """Map `src_features: float32[1, T, 240]` -> `(memory[1, T, d_model], visual_bow_logits[1, V])`."""
        canon_features = canonicalize_landmarks_torch(src_features)
        pad_zero = torch.zeros_like(canon_features[:, :1, :])
        velocity = torch.cat([pad_zero, canon_features[:, 1:, :] - canon_features[:, :-1, :]], dim=1)
        motion_input = torch.cat([canon_features, velocity], dim=-1)

        x = self.encoder.input_projection(motion_input)
        conv_out = F.gelu(self.encoder.temporal_conv(x.transpose(1, 2)).transpose(1, 2))
        x = self.encoder.temporal_norm(x + conv_out)
        x = onnx_sinusoidal_pe(x, self.encoder.d_model)

        for layer in self.encoder.transformer_encoder.layers:
            norm_x = layer.norm1(x)
            x = x + onnx_mha_forward(layer.self_attn, norm_x, norm_x, norm_x)
            ff_x = layer.linear2(F.gelu(layer.linear1(layer.norm2(x))))
            x = x + ff_x

        if self.encoder.transformer_encoder.norm is not None:
            x = self.encoder.transformer_encoder.norm(x)
        memory = x

        scores = self.bow_attn(memory).squeeze(-1)
        weights = torch.softmax(scores, dim=-1).unsqueeze(-1)
        pooled = (memory * weights).sum(dim=1)
        visual_bow_logits = self.bow_projection(pooled)
        if not self.use_bow:
            visual_bow_logits = visual_bow_logits * 0.0
        return memory, visual_bow_logits


class OnnxDecoderStepWrapper(nn.Module):
    """Exports a single autoregressive decoding step for Android ONNX Runtime (`[1, L]` for any `L`).

    Takes the tokens generated so far (`tgt_ids`) plus cached encoder `memory` and returns next-word logits.
    """

    def __init__(self, model: KeypointSeq2SeqTransformer) -> None:
        super().__init__()
        self.d_model = model.d_model
        self.target_embedding = model.target_embedding
        self.target_norm = model.target_norm
        self.decoder = model.decoder
        self.output_projection = model.output_projection

    def forward(self, tgt_ids: torch.Tensor, memory: torch.Tensor) -> torch.Tensor:
        """Map `(tgt_ids: int64[1, L], memory: float32[1, T, d_model])` -> `next_logits: float32[1, V]`."""
        # Dynamic causal mask [1, 1, L, L] derived directly from tgt_ids shape (0.0 allowed, -1e9 masked)
        pos_idx = torch.cumsum(torch.ones_like(tgt_ids, dtype=memory.dtype), dim=1)  # [1, L]
        causal_mask = torch.where(pos_idx.unsqueeze(1) > pos_idx.unsqueeze(2), -1e9, 0.0).unsqueeze(1)

        x = self.target_embedding(tgt_ids)
        x = self.target_norm(onnx_sinusoidal_pe(x, self.d_model))

        for layer in self.decoder.layers:
            norm_x = layer.norm1(x)
            x = x + onnx_mha_forward(layer.self_attn, norm_x, norm_x, norm_x, attn_mask=causal_mask)
            norm_x2 = layer.norm2(x)
            x = x + onnx_mha_forward(layer.multihead_attn, norm_x2, memory, memory)
            ff_x = layer.linear2(F.gelu(layer.linear1(layer.norm3(x))))
            x = x + ff_x

        if self.decoder.norm is not None:
            x = self.decoder.norm(x)

        return self.output_projection(x[:, -1, :])


def export_and_verify_onnx_models(
    model: KeypointSeq2SeqTransformer,
    vocab: Vocabulary,
    export_dir: Path,
) -> dict[str, Any]:
    """Export `asl_encoder.onnx` and `asl_decoder_step.onnx`, check validity, and verify numerical parity."""
    export_dir.mkdir(parents=True, exist_ok=True)
    model.eval()

    encoder_wrapper = OnnxEncoderWrapper(model).eval()
    decoder_wrapper = OnnxDecoderStepWrapper(model).eval()

    encoder_path = export_dir / "asl_encoder.onnx"
    decoder_path = export_dir / "asl_decoder_step.onnx"
    vocab_export_path = export_dir / "vocab.json"
    vocab.save(vocab_export_path)

    dummy_src = torch.randn(1, 48, FEATURE_DIM, dtype=torch.float32)
    with torch.no_grad():
        dummy_mem, dummy_bow = encoder_wrapper(dummy_src)
    dummy_tgt = torch.tensor([[vocab.bos_id, 4, 5]], dtype=torch.long)

    # Export Encoder ONNX (single self-contained file)
    torch.onnx.export(
        encoder_wrapper,
        (dummy_src,),
        str(encoder_path),
        input_names=["src_features"],
        output_names=["memory", "visual_bow_logits"],
        dynamic_axes={
            "src_features": {1: "num_frames"},
            "memory": {1: "num_frames"},
        },
        opset_version=17,
        do_constant_folding=True,
        dynamo=False,
    )

    # Export Decoder Step ONNX (single self-contained file)
    torch.onnx.export(
        decoder_wrapper,
        (dummy_tgt, dummy_mem),
        str(decoder_path),
        input_names=["tgt_ids", "memory"],
        output_names=["next_logits"],
        dynamic_axes={
            "tgt_ids": {1: "tgt_len"},
            "memory": {1: "num_frames"},
        },
        opset_version=17,
        do_constant_folding=True,
        dynamo=False,
    )

    # Validate both ONNX graphs
    onnx.checker.check_model(onnx.load(str(encoder_path)))
    onnx.checker.check_model(onnx.load(str(decoder_path)))

    # Verify numerical parity between PyTorch and ONNX ReferenceEvaluator
    enc_eval = ReferenceEvaluator(str(encoder_path))
    dec_eval = ReferenceEvaluator(str(decoder_path))

    ort_mem, ort_bow = enc_eval.run(None, {"src_features": dummy_src.numpy()})
    with torch.no_grad():
        pt_next_logits = decoder_wrapper(dummy_tgt, dummy_mem).numpy()
    ort_next_logits = dec_eval.run(
        None,
        {"tgt_ids": dummy_tgt.numpy(), "memory": dummy_mem.numpy()},
    )[0]

    enc_max_diff = float(np.max(np.abs(dummy_mem.numpy() - ort_mem)))
    bow_max_diff = float(np.max(np.abs(dummy_bow.numpy() - ort_bow)))
    dec_max_diff = float(np.max(np.abs(pt_next_logits - ort_next_logits)))

    android_assets_dir = export_dir.resolve().parents[2] / "android" / "app" / "src" / "main" / "assets"
    if android_assets_dir.exists():
        for asset_file in (encoder_path, decoder_path, vocab_export_path):
            shutil.copy2(asset_file, android_assets_dir / asset_file.name)

    return {
        "encoder_onnx_path": str(encoder_path),
        "encoder_size_mb": round(encoder_path.stat().st_size / (1024 * 1024), 2),
        "decoder_onnx_path": str(decoder_path),
        "decoder_size_mb": round(decoder_path.stat().st_size / (1024 * 1024), 2),
        "encoder_max_abs_diff": enc_max_diff,
        "bow_max_abs_diff": bow_max_diff,
        "decoder_max_abs_diff": dec_max_diff,
    }


def _onnx_decode_clip_detailed(
    enc_eval: ReferenceEvaluator,
    dec_eval: ReferenceEvaluator,
    features_240: np.ndarray,
    vocab: Vocabulary,
    max_len: int = 14,
) -> tuple[str, float, float, list[float]]:
    """Run autoregressive ONNX decoding once and return `(sentence, total_ms, encoder_ms, decoder_step_times_ms)`."""
    t_clip0 = time.perf_counter()

    # Step 1: Run visual encoder once over the whole gesture clip
    t_enc0 = time.perf_counter()
    src_input = features_240[np.newaxis, :, :].astype(np.float32)
    memory, visual_bow_logits = enc_eval.run(None, {"src_features": src_input})
    enc_ms = (time.perf_counter() - t_enc0) * 1000.0

    # Step 2: Generate output tokens one-by-one until <eos> or max_len, combining decoder + Visual BoW logits
    generated_ids = [vocab.bos_id]
    dec_step_times_ms: list[float] = []
    for _ in range(max_len - 1):
        t_dec0 = time.perf_counter()
        tgt_input = np.array([generated_ids], dtype=np.int64)
        dec_logits = dec_eval.run(None, {"tgt_ids": tgt_input, "memory": memory})[0]
        dec_step_times_ms.append((time.perf_counter() - t_dec0) * 1000.0)

        next_logits = dec_logits[0] + BOW_FUSION_WEIGHT * visual_bow_logits[0]
        next_logits[vocab.pad_id] = -1e9
        next_logits[vocab.bos_id] = -1e9
        next_logits[vocab.unk_id] = -1e9
        # Repetition penalty stops the greedy decoder from looping on the same word
        for prev_id in generated_ids[1:]:
            if prev_id >= 4:
                next_logits[prev_id] -= 5.0

        next_id = int(np.argmax(next_logits))
        generated_ids.append(next_id)
        if next_id == vocab.eos_id:
            break

    total_ms = (time.perf_counter() - t_clip0) * 1000.0
    return vocab.decode(generated_ids), total_ms, enc_ms, dec_step_times_ms


def onnx_greedy_decode_clip(
    enc_eval: ReferenceEvaluator,
    dec_eval: ReferenceEvaluator,
    features_240: np.ndarray,
    vocab: Vocabulary,
    max_len: int = 14,
) -> tuple[str, float]:
    """Run full autoregressive `Sign -> Text` translation using only the exported ONNX models."""
    sentence, total_ms, _, _ = _onnx_decode_clip_detailed(enc_eval, dec_eval, features_240, vocab, max_len=max_len)
    return sentence, total_ms


# ===========================================================================
# 2. Canonical 80-Landmark Sign Lexicon Builder (`Text/Speech -> Sign` in AR)
# ===========================================================================
def resample_trajectory_lerp(features: np.ndarray, target_frames: int = LEXICON_FRAMES_PER_SIGN) -> np.ndarray:
    """Linearly interpolate a `[T, 240]` landmark sequence to `target_frames` (reuses `resample_sequence_lerp`)."""
    if len(features) == 0:
        return np.zeros((target_frames, FEATURE_DIM), dtype=np.float32)
    if len(features) == 1:
        return np.repeat(features.astype(np.float32), target_frames, axis=0)
    return resample_sequence_lerp(features, target_frames)


@torch.no_grad()
def _score_clip_with_model(
    model: KeypointSeq2SeqTransformer,
    features_240: np.ndarray,
    phrase_key: str,
    vocab: Vocabulary,
) -> float:
    """Return the trained model's length-normalized sequence probability for `phrase_key` given `features_240`."""
    # Teacher-forced probability (geometric mean across target tokens) ranks clear, unambiguous real clips
    # ahead of noisy or motionless recordings without any hardcoded clip lists
    device = next(model.parameters()).device
    src = torch.from_numpy(features_240).unsqueeze(0).to(device)
    src_mask = torch.zeros((1, src.size(1)), dtype=torch.bool, device=device)
    token_ids = vocab.encode(phrase_key)[:14]
    if token_ids[-1] != vocab.eos_id:
        token_ids[-1] = vocab.eos_id
    tgt = torch.tensor([token_ids], dtype=torch.long, device=device)

    logits, bow_logits = model.forward_with_bow(src, src_mask, tgt[:, :-1])
    if bow_logits is not None:
        logits = logits + BOW_FUSION_WEIGHT * bow_logits.unsqueeze(1)
    log_probs = F.log_softmax(logits, dim=-1)
    tok_lp = log_probs.gather(-1, tgt[:, 1:].unsqueeze(-1)).squeeze(-1)
    return float(torch.exp(tok_lp.mean()).item())


def build_sign_lexicon_80(
    landmarks_train_dir: Path,
    vocab: Vocabulary,
    export_dir: Path,
    frames_per_sign: int = LEXICON_FRAMES_PER_SIGN,
    model: KeypointSeq2SeqTransformer | None = None,
) -> tuple[dict[str, np.ndarray], pd.DataFrame]:
    """Build an aligned 80-landmark lexicon from whole recurring phrases & 1-2 word clips, ranked by model confidence."""
    export_dir.mkdir(parents=True, exist_ok=True)
    npz_files = sorted(landmarks_train_dir.glob("*.npz"))
    if not npz_files:
        raise FileNotFoundError(f"No .npz files found in {landmarks_train_dir}")
    if model is not None:
        model.eval()

    # Track best trajectory per entry key: (score, entry_kind, num_words, source_clip_id, trajectory)
    best_candidates: dict[str, tuple[float, str, int, str, np.ndarray]] = {}

    for npz_path in tqdm(npz_files, desc="Building aligned Sign Lexicon", unit="clip"):
        with np.load(npz_path, allow_pickle=False) as data:
            features = data["features"].astype(np.float32)
            sentence = str(data["sentence"])
            clip_id = str(data["clip_id"])

        words = clean_english_sentence(sentence)
        if not words or len(features) < 6:
            continue

        # Measure hand visibility and active hand motion energy to rank candidate clips fairly
        hand_coords = features[:, :126]
        hand_visibility = float(np.mean(np.abs(hand_coords) > 1e-4))
        if hand_visibility < 0.20:
            continue
        hand_pts = hand_coords.reshape(len(features), 42, 3)
        hand_motion = float(np.mean(np.linalg.norm(np.diff(hand_pts, axis=0), axis=-1))) if len(features) > 1 else 0.0

        phrase_key = " ".join(words)
        num_words = len(words)
        traj = resample_trajectory_lerp(features, frames_per_sign)

        # Rank candidates by trained-model confidence (when provided) * hand visibility * natural length factor
        model_prob = _score_clip_with_model(model, traj, phrase_key, vocab) if model is not None else 1.0
        len_factor = 1.0 if len(features) >= 4 * num_words else 0.5
        clip_quality = model_prob * hand_visibility * len_factor * (1.0 + min(hand_motion * 2.0, 0.5))

        # 1. Store the whole un-sliced recurring phrase clip itself
        if all(w in vocab.token_to_id and vocab.token_to_id[w] >= 4 for w in words):
            phrase_kind = "isolated_word" if num_words == 1 else "whole_phrase"
            prev = best_candidates.get(phrase_key)
            if prev is None or clip_quality > prev[0]:
                best_candidates[phrase_key] = (clip_quality, phrase_kind, num_words, clip_id, traj)

        # 2. Store individual words ONLY from short 2-word clips when no 1-word clip exists for that word
        if num_words == 2:
            mid = len(features) // 2
            halves = [features[: max(6, mid)], features[min(len(features) - 6, mid) :]]
            for w_idx, word in enumerate(words):
                if word not in vocab.token_to_id or vocab.token_to_id[word] < 4:
                    continue
                word_score = clip_quality * 0.5
                prev_w = best_candidates.get(word)
                if prev_w is None or (prev_w[1] != "isolated_word" and word_score > prev_w[0]):
                    best_candidates[word] = (
                        word_score,
                        "short_2word_split",
                        1,
                        clip_id,
                        resample_trajectory_lerp(halves[w_idx], frames_per_sign),
                    )

    # Pack trajectories into binary `sign_lexicon_80.bin` and JSON manifest `sign_lexicon_index.json`
    sorted_keys = sorted(best_candidates.keys())
    lexicon_trajectories: dict[str, np.ndarray] = {}
    index_entries: list[dict[str, Any]] = []

    bin_path = export_dir / "sign_lexicon_80.bin"
    json_path = export_dir / "sign_lexicon_index.json"

    with open(bin_path, "wb") as f_bin:
        # Write 20-byte header: magic "ASL8", version 1, num_entries, frames_per_sign, feature_dim (240)
        header = struct.pack("<4sIIII", b"ASL8", 1, len(sorted_keys), frames_per_sign, FEATURE_DIM)
        f_bin.write(header)

        for idx, entry_key in enumerate(sorted_keys):
            _, entry_kind, n_words, source_clip_id, traj = best_candidates[entry_key]
            traj_f32 = np.ascontiguousarray(traj, dtype=np.float32)
            byte_offset = f_bin.tell()
            f_bin.write(traj_f32.tobytes())

            head_word = entry_key.split()[0]
            vocab_id = int(vocab.token_to_id.get(entry_key, vocab.token_to_id.get(head_word, 0)))

            lexicon_trajectories[entry_key] = traj_f32
            index_entries.append({
                "word": entry_key,
                "entry_kind": entry_kind,
                "num_words": n_words,
                "vocab_id": vocab_id,
                "entry_index": idx,
                "byte_offset": byte_offset,
                "num_frames": frames_per_sign,
                "source_clip_id": source_clip_id,
            })

    manifest = {
        "format": "ASL8",
        "version": 1,
        "num_landmarks": NUM_HOLISTIC_LANDMARKS,
        "feature_dim": FEATURE_DIM,
        "frames_per_sign": frames_per_sign,
        "transition_frames": TRANSITION_FRAMES,
        "num_words": len(sorted_keys),
        "entries": {item["word"]: item for item in index_entries},
    }
    json_path.write_text(json.dumps(manifest, indent=2), encoding="utf-8")

    # Sync exported lexicon files into Android assets directory if present
    android_assets_dir = export_dir.resolve().parents[2] / "android" / "app" / "src" / "main" / "assets"
    if android_assets_dir.exists():
        shutil.copy2(bin_path, android_assets_dir / bin_path.name)
        shutil.copy2(json_path, android_assets_dir / json_path.name)

    summary_df = pd.DataFrame(index_entries)
    return lexicon_trajectories, summary_df


# ===========================================================================
# 3. Greedy Phrase/Word Gloss Mapper, Stitcher, Latency & Reverse Evaluation
# ===========================================================================
def english_to_asl_gloss(sentence: str, available_words: set[str]) -> list[str]:
    """Greedily match longest available whole-phrase or single-word sign entries from left to right."""
    raw_tokens = clean_english_sentence(sentence)
    gloss_sequence: list[str] = []
    i = 0

    # Scan tokens left-to-right, matching 4-word down to 1-word entries in the lexicon
    while i < len(raw_tokens):
        matched_entry = None
        for span in range(min(4, len(raw_tokens) - i), 0, -1):
            candidate = " ".join(raw_tokens[i : i + span])
            if candidate in available_words:
                matched_entry = candidate
                i += span
                break

        if matched_entry is not None:
            if not gloss_sequence or gloss_sequence[-1] != matched_entry:
                gloss_sequence.append(matched_entry)
        else:
            # Skip unknown words that have no corresponding sign trajectory
            i += 1

    return gloss_sequence


def benchmark_onnx_and_mediapipe(
    enc_eval: ReferenceEvaluator,
    dec_eval: ReferenceEvaluator,
    test_landmarks_dir: Path,
    vocab: Vocabulary,
    holistic_model_path: Path | None = None,
    raw_video_dir: Path | None = None,
    num_clips: int = 10,
    num_frames_bench: int = 30,
) -> dict[str, Any]:
    """Measure per-frame MediaPipe FPS (`1000 / ms`) separately from post-signing ONNX clip latency."""
    npz_files = sorted(test_landmarks_dir.glob("*.npz"))[:num_clips]
    if not npz_files:
        raise FileNotFoundError(f"No .npz files found in {test_landmarks_dir}")

    # Warm up ONNX runtime on 1 clip before timing
    with np.load(npz_files[0], allow_pickle=False) as d0:
        warm_feat = d0["features"].astype(np.float32)
    _ = onnx_greedy_decode_clip(enc_eval, dec_eval, warm_feat, vocab)

    encoder_times_ms: list[float] = []
    decoder_step_times_ms: list[float] = []
    total_clip_times_ms: list[float] = []
    decoded_steps: list[int] = []

    # Time encoder, per-step decoder, and full clip latency using the shared ONNX decode helper
    for npz_path in npz_files:
        with np.load(npz_path, allow_pickle=False) as data:
            features_240 = data["features"].astype(np.float32)
        _, clip_ms, enc_ms, step_ms = _onnx_decode_clip_detailed(enc_eval, dec_eval, features_240, vocab)
        encoder_times_ms.append(enc_ms)
        decoder_step_times_ms.extend(step_ms)
        total_clip_times_ms.append(clip_ms)
        decoded_steps.append(max(1, len(step_ms)))

    # Measure MediaPipe Holistic frame latency on available zip video frames (or synthetic HD frames if zips deleted)
    mp_ms_per_frame: float | None = None
    mp_fps: float | None = None
    if holistic_model_path is not None and holistic_model_path.exists():
        sample_frames: list[np.ndarray] = []
        if raw_video_dir is not None:
            candidate_zips = [
                raw_video_dir / "test" / "test_rgb_front_clips.zip",
                raw_video_dir / "val" / "val_rgb_front_clips.zip",
            ]
            active_zip = next((z for z in candidate_zips if z.exists()), None)
            if active_zip is not None:
                with zipfile.ZipFile(active_zip, "r") as zf:
                    mp4_names = [n for n in zf.namelist() if n.lower().endswith(".mp4")]
                    if mp4_names:
                        tmp_mp4 = test_landmarks_dir.parent / "_tmp_bench.mp4"
                        try:
                            with zf.open(mp4_names[0]) as src, tmp_mp4.open("wb") as dst:
                                dst.write(src.read())
                            cap = cv2.VideoCapture(str(tmp_mp4))
                            while len(sample_frames) < num_frames_bench:
                                ok, bgr = cap.read()
                                if not ok:
                                    break
                                sample_frames.append(np.ascontiguousarray(cv2.cvtColor(bgr, cv2.COLOR_BGR2RGB)))
                            cap.release()
                        finally:
                            if tmp_mp4.exists():
                                tmp_mp4.unlink()
        if not sample_frames:
            print("Note: Raw How2Sign video zips not found; benchmarking MediaPipe on synthetic 1280x720 RGB frames.")
            sample_frames = [np.zeros((720, 1280, 3), dtype=np.uint8) for _ in range(num_frames_bench)]

        options = vision.HolisticLandmarkerOptions(
            base_options=BaseOptions(model_asset_path=str(holistic_model_path)),
            running_mode=vision.RunningMode.IMAGE,
        )
        with vision.HolisticLandmarker.create_from_options(options) as landmarker:
            # Warmup 2 frames before timing
            for warm_img in sample_frames[:2]:
                landmarker.detect(mp.Image(image_format=mp.ImageFormat.SRGB, data=warm_img))
            frame_times = []
            for rgb in sample_frames:
                mp_img = mp.Image(image_format=mp.ImageFormat.SRGB, data=rgb)
                t0 = time.perf_counter()
                _ = _extract_80_points(landmarker.detect(mp_img))
                frame_times.append((time.perf_counter() - t0) * 1000.0)
        mp_ms_per_frame = float(np.mean(frame_times))
        mp_fps = 1000.0 / max(mp_ms_per_frame, 1e-6)

    return {
        "clips_benchmarked": len(npz_files),
        "mediapipe_ms_per_frame": round(mp_ms_per_frame, 2) if mp_ms_per_frame is not None else None,
        "mediapipe_fps": round(mp_fps, 2) if mp_fps is not None else None,
        "onnx_encoder_ms": round(float(np.mean(encoder_times_ms)), 2),
        "onnx_decoder_step_ms": round(float(np.mean(decoder_step_times_ms)), 2),
        "mean_decoder_steps": round(float(np.mean(decoded_steps)), 2),
        "onnx_total_clip_ms": round(float(np.mean(total_clip_times_ms)), 2),
    }


def evaluate_reverse_direction(
    target_phrases: list[str],
    lexicon_trajectories: dict[str, np.ndarray],
    enc_eval: ReferenceEvaluator | None = None,
    dec_eval: ReferenceEvaluator | None = None,
    vocab: Vocabulary | None = None,
    fps: float = 20.0,
) -> tuple[dict[str, float], pd.DataFrame]:
    """Evaluate Text/Speech -> Sign coverage, trajectory completeness, duration, and ONNX round-trip consistency."""
    avail = set(lexicon_trajectories.keys())
    rows: list[dict[str, Any]] = []

    for phrase in sorted(set(target_phrases)):
        glosses = english_to_asl_gloss(phrase, avail)
        stitched, _ = stitch_sign_trajectory(glosses, lexicon_trajectories)
        covered = len(glosses) > 0
        non_zero_ratio = float(np.mean(np.abs(stitched[:, :126]).sum(axis=1) > 1e-4)) * 100.0 if covered else 0.0
        duration_s = round(len(stitched) / fps, 2) if covered else 0.0

        roundtrip_pred = "-"
        roundtrip_match = False
        if covered and enc_eval is not None and dec_eval is not None and vocab is not None:
            roundtrip_pred, _ = onnx_greedy_decode_clip(enc_eval, dec_eval, stitched, vocab)
            roundtrip_match = roundtrip_pred.strip() == phrase.strip()

        rows.append({
            "Target Phrase": phrase,
            "Matched Glosses": " -> ".join(g.upper() for g in glosses) if glosses else "<missing>",
            "Covered": covered,
            "Frames": len(stitched) if covered else 0,
            "Duration (s)": duration_s,
            "Valid Hand Frames (%)": round(non_zero_ratio, 1),
            "Round-Trip ONNX Pred": roundtrip_pred,
            "Round-Trip Match": roundtrip_match,
        })

    df = pd.DataFrame(rows)
    summary = {
        "total_target_phrases": len(df),
        "lexicon_entries": len(lexicon_trajectories),
        "phrase_coverage (%)": round(float(df["Covered"].mean()) * 100.0, 2) if len(df) else 0.0,
        "valid_hand_frames (%)": round(float(df["Valid Hand Frames (%)"].mean()), 2) if len(df) else 0.0,
        "mean_duration_sec": round(float(df["Duration (s)"].mean()), 2) if len(df) else 0.0,
        "roundtrip_exact_match (%)": round(float(df["Round-Trip Match"].mean()) * 100.0, 2) if len(df) else 0.0,
    }
    return summary, df


def stitch_sign_trajectory(
    gloss_words: list[str],
    lexicon_trajectories: dict[str, np.ndarray],
    transition_frames: int = TRANSITION_FRAMES,
) -> tuple[np.ndarray, list[str]]:
    """Concatenate canonical `[24, 240]` sign clips with smooth `lerp` transition frames."""
    valid_glosses = [w for w in gloss_words if w in lexicon_trajectories]
    if not valid_glosses:
        return np.zeros((LEXICON_FRAMES_PER_SIGN, FEATURE_DIM), dtype=np.float32), []

    segments: list[np.ndarray] = []
    frame_labels: list[str] = []

    for idx, word in enumerate(valid_glosses):
        clip = lexicon_trajectories[word]
        segments.append(clip)
        frame_labels.extend([word.upper()] * len(clip))

        # Blend boundary pose into the next sign's starting pose via linear interpolation
        if idx + 1 < len(valid_glosses) and transition_frames > 0:
            next_word = valid_glosses[idx + 1]
            end_pose = clip[-1]
            start_pose = lexicon_trajectories[next_word][0]
            alphas = np.linspace(1.0 / (transition_frames + 1), transition_frames / (transition_frames + 1), transition_frames, dtype=np.float32)
            bridge = np.stack([(1.0 - a) * end_pose + a * start_pose for a in alphas], axis=0)
            segments.append(bridge)
            frame_labels.extend([f"{word.upper()} -> {next_word.upper()}"] * transition_frames)

    return np.concatenate(segments, axis=0), frame_labels
