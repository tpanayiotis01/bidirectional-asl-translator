"""How2Sign 80-landmark PyTorch Dataset, 3D geometric augmentations, balanced sampler, and batch collator."""

from __future__ import annotations

import math
from pathlib import Path
from typing import Any

import numpy as np
import pandas as pd
import torch
from torch.utils.data import DataLoader, Dataset, WeightedRandomSampler

from helpers import FEATURE_DIM, Vocabulary, clean_english_sentence


# ===========================================================================
# 1. Temporal Resampling & 3D Geometric Augmentations (Resize, Rotation, Speed)
# ===========================================================================
def resample_sequence_lerp(features: np.ndarray, target_len: int) -> np.ndarray:
    """Linearly interpolate a `[T, 240]` landmark sequence to `target_len` frames."""
    src_len = len(features)
    if src_len == target_len or src_len <= 1:
        return features.astype(np.float32)

    # Compute normalized [0, 1] timestamps and linearly blend neighboring frames
    src_pos = np.linspace(0.0, 1.0, src_len, dtype=np.float32)
    tgt_pos = np.linspace(0.0, 1.0, target_len, dtype=np.float32)
    right = np.clip(np.searchsorted(src_pos, tgt_pos, side="right"), 1, src_len - 1)
    left = right - 1
    span = np.maximum(src_pos[right] - src_pos[left], 1e-6)
    alpha = ((tgt_pos - src_pos[left]) / span).reshape((-1,) + (1,) * (features.ndim - 1))
    return ((1.0 - alpha) * features[left] + alpha * features[right]).astype(np.float32)


# Bilateral left/right landmark index pairs (hands, shoulders/elbows/wrists/hips, eyebrows, eyes, mouth corners)
_MIRROR_SWAP_PAIRS = (
    [(j, 21 + j) for j in range(21)]
    + [(43, 44), (45, 46), (47, 48), (49, 50)]
    + [(53 + k, 62 - k) for k in range(5)]
    + [(63 + k, 68 - k) for k in range(3)]
    + [(69, 70), (73, 74)]
)


def mirror_holistic_80(pts: np.ndarray) -> np.ndarray:
    """Horizontally mirror all 80 holistic landmarks and swap bilateral left/right pairs."""
    out = pts.copy()
    valid = np.linalg.norm(out, axis=-1) > 1e-5
    # Flip horizontal X coordinate around the body midline
    out[:, :, 0] = np.where(valid, -out[:, :, 0], 0.0)
    # Swap left and right anatomical joints so hand/body chirality remains consistent
    for left_idx, right_idx in _MIRROR_SWAP_PAIRS:
        left_copy = out[:, left_idx, :].copy()
        out[:, left_idx, :] = out[:, right_idx, :]
        out[:, right_idx, :] = left_copy
    return out


def augment_landmarks_3d(features_t240: np.ndarray) -> np.ndarray:
    """Apply speed resampling, hold padding, 2D rotation, 3D resize, mirroring, and hand dropout."""
    seq = features_t240.copy()

    # 1. Speed augmentation: resample temporal length by 0.85x .. 1.35x
    if len(seq) >= 8 and np.random.rand() < 0.40:
        new_len = int(np.clip(round(len(seq) * np.random.uniform(0.85, 1.35)), 12, 64))
        seq = resample_sequence_lerp(seq, new_len)

    # 2. Hold-frame padding (20% chance): repeat 1..3 start/end frames to simulate boundary latency
    if len(seq) >= 4 and np.random.rand() < 0.20:
        pad_start = int(np.random.randint(1, 4))
        pad_end = int(np.random.randint(1, 4))
        seq = np.concatenate(
            [np.repeat(seq[:1], pad_start, axis=0), seq, np.repeat(seq[-1:], pad_end, axis=0)],
            axis=0,
        )

    pts = seq.reshape(-1, 80, 3)
    valid = np.linalg.norm(pts, axis=-1, keepdims=True) > 1e-5

    # 3. 2D Rotation: rotate (x, y) around the camera axis by -12° .. +12°
    if np.random.rand() < 0.60:
        theta = np.deg2rad(float(np.random.uniform(-12.0, 12.0)))
        cos_t, sin_t = float(np.cos(theta)), float(np.sin(theta))
        x, y = pts[:, :, 0].copy(), pts[:, :, 1].copy()
        pts[:, :, 0] = cos_t * x - sin_t * y
        pts[:, :, 1] = sin_t * x + cos_t * y
        pts = np.where(valid, pts, 0.0)

    # 4. Resize (Scaling) & Shift: scale coordinates by 0.88x .. 1.15x
    if np.random.rand() < 0.60:
        scale = float(np.random.uniform(0.88, 1.15))
        shift = np.random.uniform(-0.08, 0.08, size=(1, 1, 3)).astype(np.float32)
        pts = np.where(valid, pts * scale + shift, 0.0)

    # 5. Full-body 80-landmark bilateral mirroring (10% chance)
    if np.random.rand() < 0.10:
        pts = mirror_holistic_80(pts)

    # 6. Single-hand occlusion drop (10% chance: drop the less active hand)
    if len(pts) > 4 and np.random.rand() < 0.10:
        lh_act = float(np.mean(np.abs(pts[1:, 0:21] - pts[:-1, 0:21])))
        rh_act = float(np.mean(np.abs(pts[1:, 21:42] - pts[:-1, 21:42])))
        if rh_act >= lh_act and rh_act > 1e-4:
            pts[:, 0:21, :] = 0.0
        elif lh_act > 1e-4:
            pts[:, 21:42, :] = 0.0

    # 7. Low-amplitude Gaussian sensor jitter on active joints
    out = pts.reshape(-1, FEATURE_DIM)
    noise = np.random.normal(0.0, 0.004, size=out.shape).astype(np.float32)
    return np.where(np.abs(out) > 1e-6, out + noise, 0.0)


# ===========================================================================
# 2. PyTorch Dataset & Dynamic Batch Collator
# ===========================================================================
class How2SignLandmarkDataset(Dataset):
    """Loads scoped `.npz` 80-landmark sequences and encodes target tokens, BoW targets, and phrase IDs."""

    def __init__(
        self,
        landmarks_split_dir: Path,
        vocab: Vocabulary,
        max_frames: int = 64,
        min_frames: int = 16,
        max_target_tokens: int = 14,
        augment: bool = False,
        phrase_to_id: dict[str, int] | None = None,
    ) -> None:
        self.vocab = vocab
        self.max_frames = max_frames
        self.min_frames = min_frames
        self.max_target_tokens = max_target_tokens
        self.augment = augment

        # Step 1: Resolve clip paths from `{split}_scoped.csv`
        split_name = landmarks_split_dir.name
        scoped_csv = landmarks_split_dir.parent.parent / f"{split_name}_scoped.csv"
        df = pd.read_csv(scoped_csv)
        records = [
            (landmarks_split_dir / f"{row['clip_id']}.npz", str(row["clean_sentence"]))
            for _, row in df.iterrows()
            if (landmarks_split_dir / f"{row['clip_id']}.npz").exists()
        ]

        # Step 2: Load each .npz landmark array and clamp duration to [min_frames..max_frames]
        raw_entries: list[dict[str, Any]] = []
        for npz_path, csv_sentence in records:
            with np.load(npz_path, allow_pickle=False) as data:
                features = data["features"].astype(np.float32)
                clip_id = str(data["clip_id"])

            if len(features) < self.min_frames:
                features = resample_sequence_lerp(features, self.min_frames)
            elif len(features) > self.max_frames:
                features = resample_sequence_lerp(features, self.max_frames)

            words = clean_english_sentence(csv_sentence)
            raw_entries.append({
                "features": features,
                "words": words,
                "sentence": " ".join(words),
                "clip_id": clip_id,
            })

        # Step 3: Build or reuse the shared phrase-to-class-ID lookup table
        if phrase_to_id is None:
            unique_phrases = sorted({entry["sentence"] for entry in raw_entries})
            self.phrase_to_id = {p: idx for idx, p in enumerate(unique_phrases)}
        else:
            self.phrase_to_id = dict(phrase_to_id)
        self.id_to_phrase = [p for p, _ in sorted(self.phrase_to_id.items(), key=lambda x: x[1])]

        # Step 4: Encode token IDs, multi-hot Bag-of-Words target vectors, and phrase class IDs
        # (Class balancing is handled dynamically per epoch via WeightedRandomSampler instead of static copies)
        self.samples: list[dict[str, Any]] = []
        for entry in raw_entries:
            words = entry["words"]
            sentence = entry["sentence"]
            token_ids = self.vocab.encode(sentence)[: self.max_target_tokens]
            if token_ids[-1] != self.vocab.eos_id:
                token_ids[-1] = self.vocab.eos_id

            bow_target = torch.zeros(len(self.vocab), dtype=torch.float32)
            for w in words:
                tid = self.vocab.token_to_id.get(w, -1)
                if tid >= 4:
                    bow_target[tid] = 1.0

            self.samples.append({
                "features": entry["features"],
                "token_ids": torch.tensor(token_ids, dtype=torch.long),
                "bow_target": bow_target,
                "phrase_id": int(self.phrase_to_id.get(sentence, -1)),
                "sentence": sentence,
                "clip_id": entry["clip_id"],
            })

    def __len__(self) -> int:
        return len(self.samples)

    def __getitem__(self, idx: int) -> dict[str, Any]:
        sample = self.samples[idx]
        features = augment_landmarks_3d(sample["features"]) if self.augment else sample["features"]
        return {
            "features": torch.from_numpy(features),
            "token_ids": sample["token_ids"],
            "bow_target": sample["bow_target"],
            "phrase_id": torch.tensor(sample["phrase_id"], dtype=torch.long),
            "sentence": sample["sentence"],
            "clip_id": sample["clip_id"],
        }


def build_balanced_train_loader(
    train_dataset: How2SignLandmarkDataset,
    batch_size: int = 32,
    pad_id: int = 0,
    seed: int = 42,
) -> DataLoader:
    """Build a training DataLoader with smooth inverse-sqrt WeightedRandomSampler (fresh augs every epoch)."""
    # Count clips per phrase and assign 1 / sqrt(count) sampling weight to avoid memorizing static duplicates
    counts: dict[str, int] = {}
    for item in train_dataset.samples:
        counts[item["sentence"]] = counts.get(item["sentence"], 0) + 1
    weights = torch.tensor(
        [1.0 / math.sqrt(counts[item["sentence"]]) for item in train_dataset.samples],
        dtype=torch.double,
    )
    gen = torch.Generator().manual_seed(int(seed))
    sampler = WeightedRandomSampler(weights=weights, num_samples=len(train_dataset), replacement=True, generator=gen)
    return DataLoader(
        train_dataset,
        batch_size=batch_size,
        sampler=sampler,
        collate_fn=lambda batch: collate_landmark_batch(batch, pad_id=pad_id),
    )


def collate_landmark_batch(batch: list[dict[str, Any]], pad_id: int = 0) -> dict[str, Any]:
    """Pad variable-length keypoint sequences `[T_i, 240]` and target token sequences into a batch."""
    batch_size = len(batch)
    max_t = max(item["features"].shape[0] for item in batch)
    max_l = max(item["token_ids"].shape[0] for item in batch)

    # Allocate padded batch tensors (src_pad_mask=True indicates padded frame positions)
    src_features = torch.zeros((batch_size, max_t, FEATURE_DIM), dtype=torch.float32)
    src_pad_mask = torch.ones((batch_size, max_t), dtype=torch.bool)
    tgt_tokens = torch.full((batch_size, max_l), fill_value=pad_id, dtype=torch.long)

    for i, item in enumerate(batch):
        t_len = item["features"].shape[0]
        l_len = item["token_ids"].shape[0]
        src_features[i, :t_len] = item["features"]
        src_pad_mask[i, :t_len] = False
        tgt_tokens[i, :l_len] = item["token_ids"]

    return {
        "src_features": src_features,
        "src_pad_mask": src_pad_mask,
        "tgt_tokens": tgt_tokens,
        "bow_targets": torch.stack([b["bow_target"] for b in batch], dim=0),
        "phrase_ids": torch.stack([b["phrase_id"] for b in batch], dim=0),
        "sentences": [b["sentence"] for b in batch],
        "clip_ids": [b["clip_id"] for b in batch],
    }
