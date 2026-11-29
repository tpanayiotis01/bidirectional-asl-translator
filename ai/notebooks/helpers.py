"""Helper functions for How2Sign Scoping, Noise Removal, and MediaPipe 80-Landmark Extraction."""

from __future__ import annotations

from collections import Counter
import csv
import json
import os
from pathlib import Path
import re
import urllib.request
import zipfile

import cv2
import mediapipe as mp
from mediapipe.tasks.python import BaseOptions, vision
import numpy as np
import pandas as pd
from tqdm.auto import tqdm

# ===========================================================================
# 1. 80-Landmark Filtered MediaPipe Holistic Schema (80 * 3 = 240 floats)
# ===========================================================================
NUM_HAND_LANDMARKS = 21
NUM_UPPER_BODY_LANDMARKS = 11
NUM_FACE_LANDMARKS = 27
NUM_HOLISTIC_LANDMARKS = 80  # 21 Left Hand + 21 Right Hand + 11 Upper Body + 27 Face
FEATURE_DIM = NUM_HOLISTIC_LANDMARKS * 3  # 240

# 9 MediaPipe Pose joints + 2 derived neck/chest anchors = 11 upper-body points
UPPER_BODY_POSE_INDICES = (0, 11, 12, 13, 14, 15, 16, 23, 24)

# 27 MediaPipe Face Mesh points for ASL Non-Manual Markers (eyebrows, eyes, lips, nose/chin)
FACIAL_NMM_INDICES = (
    70, 63, 105, 66, 107,              # Left Eyebrow (5)
    336, 296, 334, 293, 300,           # Right Eyebrow (5)
    33, 159, 133,                      # Left Eye (3)
    362, 386, 263,                     # Right Eye (3)
    61, 291, 0, 17, 78, 308, 13, 14,   # Lips / Mouth (8)
    1, 4, 152,                         # Nose Tip, Nose Bridge, Chin (3)
)

# Shoulder indices inside our 80-landmark array
IDX_LEFT_SHOULDER = 43
IDX_RIGHT_SHOULDER = 44

# Skeleton bone connections for plotting and Android AR rendering
_HAND_EDGES = (
    (0, 1), (1, 2), (2, 3), (3, 4),
    (0, 5), (5, 6), (6, 7), (7, 8),
    (0, 9), (9, 10), (10, 11), (11, 12),
    (0, 13), (13, 14), (14, 15), (15, 16),
    (0, 17), (17, 18), (18, 19), (19, 20),
    (5, 9), (9, 13), (13, 17),
)
HOLISTIC_80_CONNECTIONS = (
    _HAND_EDGES
    + tuple((u + 21, v + 21) for u, v in _HAND_EDGES)
    + ((43, 44), (43, 45), (45, 47), (44, 46), (46, 48), (43, 49), (44, 50), (49, 50), (51, 42), (51, 52))
    + (
        (53, 54), (54, 55), (55, 56), (56, 57),
        (58, 59), (59, 60), (60, 61), (61, 62),
        (63, 64), (64, 65), (66, 67), (67, 68),
        (69, 71), (71, 70), (70, 72), (72, 69),
        (73, 75), (75, 74), (74, 76), (76, 73),
        (78, 77), (77, 79),
    )
)


# ===========================================================================
# 2. Noise Removal, Missing-Hand Interpolation & Spatial Normalization
# ===========================================================================
def _interpolate_short_gaps(pts: np.ndarray, max_gap: int = 5) -> np.ndarray:
    """Fill short (0,0,0) tracking dropouts up to `max_gap` frames using linear interpolation."""
    out = pts.copy()
    num_frames, num_joints, _ = out.shape
    if num_frames < 3:
        return out

    # Scan each landmark trajectory independently and bridge short missing-frame gaps
    for j in range(num_joints):
        valid_idx = np.where(np.linalg.norm(out[:, j, :], axis=-1) > 1e-6)[0]
        if len(valid_idx) < 2:
            continue
        for k in range(len(valid_idx) - 1):
            start_f, end_f = int(valid_idx[k]), int(valid_idx[k + 1])
            gap = end_f - start_f - 1
            if 0 < gap <= max_gap:
                for f in range(start_f + 1, end_f):
                    alpha = (f - start_f) / (end_f - start_f)
                    out[f, j, :] = (1.0 - alpha) * out[start_f, j, :] + alpha * out[end_f, j, :]
    return out


def _smooth_landmarks_temporal(pts: np.ndarray) -> np.ndarray:
    """Apply a 3-frame moving average filter to remove MediaPipe frame-to-frame jitter."""
    if len(pts) < 3:
        return pts
    out = pts.copy()
    valid = np.linalg.norm(pts, axis=-1) > 1e-6

    # Smooth interior frames where prev, current, and next landmarks are all visible
    for t in range(1, len(pts) - 1):
        both_neighbors = valid[t - 1] & valid[t] & valid[t + 1]
        out[t, both_neighbors] = (
            0.25 * pts[t - 1, both_neighbors]
            + 0.50 * pts[t, both_neighbors]
            + 0.25 * pts[t + 1, both_neighbors]
        )
    return out


def trim_idle_frames_80x3(pts: np.ndarray, min_frames: int = 8) -> np.ndarray:
    """Trim dead start and end frames where hands are missing or completely still."""
    if len(pts) <= min_frames:
        return pts

    # Detect frames where at least one hand is visible in the frame
    hands = pts[:, :42, :]
    hand_present = np.linalg.norm(hands.reshape(len(pts), -1), axis=-1) > 1e-4
    active_idx = np.where(hand_present)[0]
    if len(active_idx) < 4:
        return pts

    # Slice from 1 frame before first hand appearance to 1 frame after last hand appearance
    start_f = max(0, int(active_idx[0]) - 1)
    end_f = min(len(pts), int(active_idx[-1]) + 2)
    trimmed = pts[start_f:end_f]
    return trimmed if len(trimmed) >= min_frames else pts


def normalize_holistic_landmarks(landmarks_t80x3: np.ndarray, clean_noise: bool = True) -> np.ndarray:
    """Interpolate short gaps, center on shoulder midpoint, scale by shoulder width, and smooth jitter."""
    pts = np.asarray(landmarks_t80x3, dtype=np.float32)

    # Step 1: Bridge short tracking dropouts before computing body-centric coordinates
    if clean_noise and len(pts) >= 3:
        pts = _interpolate_short_gaps(pts, max_gap=5)

    out = np.zeros_like(pts, dtype=np.float32)
    valid = np.linalg.norm(pts, axis=-1) > 1e-6

    # Step 2: Extract left and right shoulder trajectories for torso-centered normalization
    left_sh = pts[:, IDX_LEFT_SHOULDER, :].copy()
    right_sh = pts[:, IDX_RIGHT_SHOULDER, :].copy()
    sh_dist = np.linalg.norm(left_sh - right_sh, axis=-1)

    # Step 3: Stabilize shoulder width if hand occlusion briefly pulls shoulders together
    good_sh = sh_dist > 0.15
    if np.any(good_sh) and not np.all(good_sh):
        left_sh[~good_sh] = np.median(left_sh[good_sh], axis=0)
        right_sh[~good_sh] = np.median(right_sh[good_sh], axis=0)

    # Step 4: Translate origin to shoulder midpoint and divide by shoulder width
    center = 0.5 * (left_sh + right_sh)
    scale = np.maximum(np.linalg.norm(left_sh - right_sh, axis=-1, keepdims=True), 0.15)
    centered = (pts - center[:, np.newaxis, :]) / scale[:, np.newaxis, :]
    out[valid] = np.clip(centered[valid], -3.5, 3.5)

    # Step 5: Apply temporal smoothing to reduce high-frequency MediaPipe jitter
    if clean_noise and len(out) >= 3:
        out = _smooth_landmarks_temporal(out)
    return out


# ===========================================================================
# 3. Closed-Vocabulary Builder & Data-Driven How2Sign Scoping
# ===========================================================================
SPECIAL_TOKENS = ("<pad>", "<bos>", "<eos>", "<unk>")

# Standard English contractions and spelling normalizations
_CONTRACTIONS = {
    "don't": "do not", "doesn't": "does not", "didn't": "did not",
    "can't": "cannot", "won't": "will not", "isn't": "is not",
    "aren't": "are not", "wasn't": "was not", "weren't": "were not",
    "i'm": "i am", "you're": "you are", "we're": "we are",
    "they're": "they are", "it's": "it is", "that's": "that is",
    "what's": "what is", "let's": "let us", "i've": "i have",
    "you've": "you have", "i'll": "i will", "you'll": "you will",
    "all right": "alright", "o k": "okay", "ok": "okay",
}


def clean_english_sentence(text: str) -> list[str]:
    """Lowercase text, strip punctuation, normalize standard contractions/spellings, and split into words."""
    # Remove punctuation first so 'O.K.' / 'ok!' normalize cleanly via _CONTRACTIONS
    s = re.sub(r"[^a-z0-9'\s]", " ", str(text).strip().lower())
    s = " ".join(s.split())
    for k, v in _CONTRACTIONS.items():
        s = re.sub(rf"\b{re.escape(k)}\b", v, s)
    s = re.sub(r"[^a-z0-9\s]", " ", s)
    return s.split()


class Vocabulary:
    """Fixed word-level vocabulary shared across training, ONNX export, and Android inference."""

    def __init__(self, words: list[str]) -> None:
        # Reserve IDs 0..3 for special tokens (<pad>, <bos>, <eos>, <unk>) followed by vocabulary words
        self.id_to_token = list(SPECIAL_TOKENS) + [w for w in words if w not in SPECIAL_TOKENS]
        self.token_to_id = {w: i for i, w in enumerate(self.id_to_token)}
        self.pad_id = 0
        self.bos_id = 1
        self.eos_id = 2
        self.unk_id = 3

    def __len__(self) -> int:
        return len(self.id_to_token)

    def coverage(self, tokens: list[str]) -> float:
        """Return the fraction of tokens in a sentence that exist in the closed vocabulary."""
        if not tokens:
            return 0.0
        known = sum(1 for t in tokens if t in self.token_to_id and t not in SPECIAL_TOKENS)
        return known / len(tokens)

    def encode(self, sentence: str) -> list[int]:
        """Convert an English sentence string into `[<bos>, word_1, ..., word_n, <eos>]` token IDs."""
        ids = [self.token_to_id.get(w, self.unk_id) for w in clean_english_sentence(sentence)]
        return [self.bos_id] + ids + [self.eos_id]

    def decode(self, ids: list[int]) -> str:
        """Convert generated token IDs back into an English string, stopping at `<eos>`."""
        words = []
        for idx in ids:
            if idx == self.eos_id:
                break
            if len(SPECIAL_TOKENS) <= idx < len(self.id_to_token):
                words.append(self.id_to_token[idx])
        return " ".join(words)

    def save(self, path: Path) -> None:
        """Save the vocabulary mapping to `vocab.json`."""
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(
            json.dumps({"vocab_size": len(self.id_to_token), "id_to_token": self.id_to_token}, indent=2),
            encoding="utf-8",
        )

    @classmethod
    def load(cls, path: Path) -> "Vocabulary":
        """Load a saved `vocab.json` file from disk."""
        data = json.loads(path.read_text(encoding="utf-8"))
        return cls(data["id_to_token"][len(SPECIAL_TOKENS):])


def load_and_scope_how2sign(
    raw_dir: Path,
    max_vocab_words: int = 450,
    min_words: int = 1,
    max_words: int = 4,
    min_duration_sec: float = 0.20,
    max_duration_sec: float = 8.0,
    min_vocab_coverage: float = 0.90,
    min_sentence_repeats: int = 6,
    min_unique_videos: int = 3,
    raw_video_dir: Path | None = None,
) -> tuple[Vocabulary, dict[str, pd.DataFrame], pd.DataFrame]:
    """Filter How2Sign clips against .zip archives, build closed vocabulary, and create a VIDEO_ID-disjoint 80/10/10 split."""
    if raw_video_dir is None:
        raw_video_dir = raw_dir / "videos"

    # Step 1: Index all available .mp4 clip IDs inside the raw .zip archives so missing clips are excluded upfront
    zip_clip_ids: dict[str, set[str]] = {}
    for split in ("train", "val", "test"):
        z_path = raw_video_dir / split / f"{split}_rgb_front_clips.zip"
        if z_path.exists():
            with zipfile.ZipFile(z_path, "r") as zf:
                zip_clip_ids[split] = {
                    Path(name).stem for name in zf.namelist() if name.lower().endswith(".mp4")
                }

    # Step 2: Load the official How2Sign realigned CSVs for train, val, and test
    raw_splits: dict[str, pd.DataFrame] = {}
    zip_valid_counts: dict[str, int] = {}
    for split in ("train", "val", "test"):
        csv_path = raw_dir / f"how2sign_realigned_{split}.csv"
        df_split = pd.read_csv(csv_path, sep="\t", quoting=csv.QUOTE_NONE, encoding="utf-8")
        df_split["orig_split"] = split
        raw_splits[split] = df_split
        zip_valid_counts[split] = (
            int(df_split["SENTENCE_NAME"].astype(str).isin(zip_clip_ids[split]).sum())
            if split in zip_clip_ids
            else len(df_split)
        )

    full_df = pd.concat(list(raw_splits.values()), ignore_index=True)

    # Step 3: Filter clips by .zip presence, word length (1..max_words), and duration (0.20..8.0s)
    candidates = []
    for _, row in tqdm(full_df.iterrows(), total=len(full_df), desc="Scoping How2Sign clips", unit="row"):
        orig_split = str(row["orig_split"])
        clip_id = str(row["SENTENCE_NAME"])
        if orig_split in zip_clip_ids and clip_id not in zip_clip_ids[orig_split]:
            continue

        tokens = clean_english_sentence(str(row["SENTENCE"]))
        n_words = len(tokens)
        duration = float(row["END_REALIGNED"]) - float(row["START_REALIGNED"])

        if min_words <= n_words <= max_words and min_duration_sec <= duration <= max_duration_sec:
            candidates.append({
                "clip_id": clip_id,
                "video_id": str(row["VIDEO_ID"]),
                "sentence": str(row["SENTENCE"]),
                "clean_sentence": " ".join(tokens),
                "duration_sec": round(duration, 2),
                "num_words": n_words,
                "orig_split": orig_split,
            })

    cand_df = pd.DataFrame(candidates)

    # Step 4: Select recurring phrases with >= min_sentence_repeats clips across >= min_unique_videos sessions
    phrase_stats = cand_df.groupby("clean_sentence").agg(
        clip_count=("clip_id", "count"),
        video_count=("video_id", "nunique"),
    )
    valid_sents = set(
        phrase_stats[
            (phrase_stats["clip_count"] >= min_sentence_repeats)
            & (phrase_stats["video_count"] >= min_unique_videos)
        ].index
    )
    balanced_df = cand_df[cand_df["clean_sentence"].isin(valid_sents)].copy()

    # Step 5: Build closed vocabulary strictly from the scoped recurring phrases (zero unused ghost tokens)
    vocab_words = sorted({w for phrase in valid_sents for w in phrase.split()})
    vocab = Vocabulary(vocab_words[:max_vocab_words])

    # Record vocabulary coverage for every selected clip
    balanced_df["vocab_coverage"] = [
        round(vocab.coverage(s.split()), 3) for s in balanced_df["clean_sentence"]
    ]
    balanced_df = balanced_df[balanced_df["vocab_coverage"] >= min_vocab_coverage].copy()

    # Step 6: Recording-session / signer-independent (VIDEO_ID-disjoint) 80/10/10 split
    rng = np.random.default_rng(42)
    video_groups: list[tuple[str, list[dict]]] = [
        (vid, grp.to_dict("records")) for vid, grp in balanced_df.groupby("video_id", sort=True)
    ]
    rng.shuffle(video_groups)
    video_groups.sort(key=lambda item: (-len(item[1]), item[0]))

    split_names = ("train", "val", "test")
    target_ratios = {"train": 0.80, "val": 0.10, "test": 0.10}
    total_clips = len(balanced_df)
    target_clips = {s: max(1.0, target_ratios[s] * total_clips) for s in split_names}
    total_phrase_counts = balanced_df["clean_sentence"].value_counts().to_dict()

    split_rows: dict[str, list[dict]] = {s: [] for s in split_names}
    split_clip_counts = {s: 0 for s in split_names}
    split_phrase_counts: dict[str, Counter[str]] = {s: Counter() for s in split_names}

    # Assign each entire VIDEO_ID session to train, val, or test so sessions never overlap
    for _, records in video_groups:
        phrases = [r["clean_sentence"] for r in records]
        best_split = "train"
        best_score = -1e18

        for s in split_names:
            size_deficit = (target_clips[s] - split_clip_counts[s]) / target_clips[s]
            score = 3.0 * size_deficit

            for p in phrases:
                cnt_s = split_phrase_counts[s][p]
                if s == "train" and cnt_s == 0:
                    score += 50.0
                elif s == "test" and cnt_s == 0 and split_phrase_counts["train"][p] >= 1:
                    score += 8.0
                elif s == "val" and cnt_s == 0 and split_phrase_counts["train"][p] >= 1:
                    score += 6.0

                p_target = target_ratios[s] * total_phrase_counts[p]
                score += 2.0 * (p_target - cnt_s) / max(1.0, p_target)

            if score > best_score:
                best_score = score
                best_split = s

        for r in records:
            r_copy = dict(r)
            r_copy["split"] = best_split
            split_rows[best_split].append(r_copy)
            split_phrase_counts[best_split][r["clean_sentence"]] += 1
        split_clip_counts[best_split] += len(records)

    scoped_splits = {s: pd.DataFrame(split_rows[s]) for s in split_names}

    # Verify zero VIDEO_ID overlap across train, val, and test splits
    train_vids = set(scoped_splits["train"]["video_id"])
    val_vids = set(scoped_splits["val"]["video_id"])
    test_vids = set(scoped_splits["test"]["video_id"])
    assert len(train_vids & val_vids) == 0, "VIDEO_ID overlap detected between train and val!"
    assert len(train_vids & test_vids) == 0, "VIDEO_ID overlap detected between train and test!"
    assert len(val_vids & test_vids) == 0, "VIDEO_ID overlap detected between val and test!"

    # Step 7: Build summary statistics table across train, val, and test
    summary_rows = []
    for split in split_names:
        raw_df = raw_splits[split]
        sc_df = scoped_splits[split]
        raw_dur = (raw_df["END_REALIGNED"].astype(float) - raw_df["START_REALIGNED"].astype(float)).clip(lower=0.1)
        summary_rows.append({
            "split": split,
            "raw_clips": len(raw_df),
            "zip_valid_clips": zip_valid_counts[split],
            "scoped_clips": len(sc_df),
            "unique_phrases": int(sc_df["clean_sentence"].nunique()),
            "unique_videos": int(sc_df["video_id"].nunique()),
            "aligned_hours": round(float(raw_dur.sum()) / 3600.0, 2),
            "scoped_hours": round(float(sc_df["duration_sec"].sum()) / 3600.0, 2),
            "avg_words": round(float(sc_df["num_words"].mean()), 2),
            "vocab_size": len(vocab),
        })

    return vocab, scoped_splits, pd.DataFrame(summary_rows)


# ===========================================================================
# 4. MediaPipe Holistic 80-Landmark Extraction from .zip Archives
# ===========================================================================
HOLISTIC_TASK_URL = (
    "https://storage.googleapis.com/mediapipe-models/"
    "holistic_landmarker/holistic_landmarker/float16/latest/holistic_landmarker.task"
)


def ensure_holistic_model(model_path: Path) -> Path:
    """Download Google's official `holistic_landmarker.task` bundle once if missing."""
    if not model_path.exists():
        model_path.parent.mkdir(parents=True, exist_ok=True)
        print(f"Downloading MediaPipe Holistic model to {model_path} ...")
        urllib.request.urlretrieve(HOLISTIC_TASK_URL, model_path)
    return model_path


def _extract_80_points(result: vision.HolisticLandmarkerResult) -> np.ndarray:
    """Extract the 80 landmarks [80, 3] from a single frame's HolisticLandmarkerResult."""
    pts = np.zeros((NUM_HOLISTIC_LANDMARKS, 3), dtype=np.float32)

    # 1. Left Hand (0..20) & Right Hand (21..41)
    for i, lm in enumerate(result.left_hand_landmarks[:21]):
        pts[i] = (lm.x, lm.y, lm.z)
    for i, lm in enumerate(result.right_hand_landmarks[:21]):
        pts[21 + i] = (lm.x, lm.y, lm.z)

    # 2. Upper-Body Pose (42..52)
    if result.pose_landmarks:
        for offset, mp_idx in enumerate(UPPER_BODY_POSE_INDICES):
            lm = result.pose_landmarks[mp_idx]
            pts[42 + offset] = (lm.x, lm.y, lm.z)
        sh_mid = 0.5 * (pts[43] + pts[44])
        hip_mid = 0.5 * (pts[49] + pts[50])
        pts[51] = sh_mid
        pts[52] = 0.7 * sh_mid + 0.3 * hip_mid

    # 3. Facial Non-Manual Markers (53..79)
    if result.face_landmarks:
        for offset, mp_idx in enumerate(FACIAL_NMM_INDICES):
            lm = result.face_landmarks[mp_idx]
            pts[53 + offset] = (lm.x, lm.y, lm.z)

    return pts


def extract_scoped_clips_from_zips(
    scoped_splits: dict[str, pd.DataFrame],
    raw_video_dir: Path,
    landmarks_dir: Path,
    model_path: Path,
    target_fps: float = 20.0,
    max_frames: int = 160,
) -> dict[str, int]:
    """Extract 80-landmark `.npz` sequences from `.zip` archives with atomic resumable checkpoints."""
    ensure_holistic_model(model_path)
    options = vision.HolisticLandmarkerOptions(
        base_options=BaseOptions(model_asset_path=str(model_path)),
        running_mode=vision.RunningMode.IMAGE,
    )

    # Open available zip archives and index their .mp4 members
    zip_handles: dict[str, zipfile.ZipFile] = {}
    zip_members: dict[str, dict[str, str]] = {}
    for z_split in ("train", "val", "test"):
        z_path = raw_video_dir / z_split / f"{z_split}_rgb_front_clips.zip"
        if z_path.exists():
            zf = zipfile.ZipFile(z_path, "r")
            zip_handles[z_split] = zf
            zip_members[z_split] = {
                Path(name).stem: name for name in zf.namelist() if name.lower().endswith(".mp4")
            }

    stats = {"extracted": 0, "skipped_checkpoint": 0, "missing_or_failed": 0}

    try:
        with vision.HolisticLandmarker.create_from_options(options) as landmarker:
            for split, df in scoped_splits.items():
                split_out_dir = landmarks_dir / split
                split_out_dir.mkdir(parents=True, exist_ok=True)

                progress = tqdm(df.iterrows(), total=len(df), desc=f"Extracting '{split}' landmarks", unit="clip")
                for _, row in progress:
                    clip_id = str(row["clip_id"])
                    clean_sent = str(row["clean_sentence"])
                    orig_split = str(row.get("orig_split", split))
                    npz_path = split_out_dir / f"{clip_id}.npz"

                    # Skip clip immediately if already extracted on a previous run (resumable checkpoint)
                    if npz_path.exists() and npz_path.stat().st_size > 0:
                        stats["skipped_checkpoint"] += 1
                        progress.set_postfix(stats)
                        continue

                    zf = zip_handles.get(orig_split)
                    member_name = zip_members.get(orig_split, {}).get(clip_id)
                    if zf is None or member_name is None:
                        stats["missing_or_failed"] += 1
                        progress.set_postfix(stats)
                        continue

                    # Step 1: Unpack the .mp4 clip temporarily from the .zip archive
                    tmp_mp4 = split_out_dir / f"_tmp_{clip_id}.mp4"
                    try:
                        with zf.open(member_name) as src, tmp_mp4.open("wb") as dst:
                            dst.write(src.read())

                        # Step 2: Sample video frames at target_fps (20 FPS) and run MediaPipe Holistic
                        cap = cv2.VideoCapture(str(tmp_mp4))
                        src_fps = float(cap.get(cv2.CAP_PROP_FPS) or 25.0)
                        step = max(1.0, src_fps / target_fps)

                        frames_80x3 = []
                        frame_idx = 0
                        next_sample = 0.0
                        while len(frames_80x3) < max_frames:
                            ok, bgr = cap.read()
                            if not ok:
                                break
                            if frame_idx >= int(round(next_sample)):
                                rgb = np.ascontiguousarray(cv2.cvtColor(bgr, cv2.COLOR_BGR2RGB))
                                mp_img = mp.Image(image_format=mp.ImageFormat.SRGB, data=rgb)
                                frames_80x3.append(_extract_80_points(landmarker.detect(mp_img)))
                                next_sample += step
                            frame_idx += 1
                        cap.release()

                        if not frames_80x3:
                            stats["missing_or_failed"] += 1
                            continue

                        # Step 3: Trim idle boundaries, normalize by shoulder width, and flatten to [T, 240]
                        raw_seq = trim_idle_frames_80x3(np.stack(frames_80x3, axis=0))
                        norm_80x3 = normalize_holistic_landmarks(raw_seq, clean_noise=True)
                        features_240 = norm_80x3.reshape(len(norm_80x3), FEATURE_DIM)

                        # Step 4: Atomically write compressed .npz file so partial writes never corrupt cache
                        tmp_npz = npz_path.with_suffix(".tmp.npz")
                        np.savez_compressed(
                            tmp_npz,
                            features=features_240,
                            sentence=clean_sent,
                            clip_id=clip_id,
                            split=split,
                        )
                        os.replace(tmp_npz, npz_path)
                        stats["extracted"] += 1
                    finally:
                        if tmp_mp4.exists():
                            tmp_mp4.unlink()

                    progress.set_postfix(stats)
    finally:
        for zf in zip_handles.values():
            zf.close()

    return stats
