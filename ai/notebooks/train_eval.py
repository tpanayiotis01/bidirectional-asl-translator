"""Training loops, primary/secondary metrics (Top-1, Top-5, Macro-F1, WER, BLEU, ROUGE-L), curves, and 5-seed benchmark."""

from __future__ import annotations

import copy
import math
from pathlib import Path
import random
import time
from typing import Any

import jiwer
import matplotlib.pyplot as plt
import numpy as np
import pandas as pd
from rouge_score import rouge_scorer
from sacrebleu.metrics import BLEU as SacreBLEU
import torch
import torch.nn as nn
import torch.nn.functional as F
from torch.utils.data import DataLoader
from tqdm.auto import tqdm

from dataset import How2SignLandmarkDataset, build_balanced_train_loader
from helpers import Vocabulary
from models import (
    BOW_FUSION_WEIGHT,
    KeypointGRUSeq2Seq,
    KeypointPhraseClassifier,
    KeypointSeq2SeqTransformer,
)


# ===========================================================================
# 4. Primary & Secondary Metrics, Training Loop, Curves & Multi-Seed Benchmark
# ===========================================================================
def set_global_seed(seed: int) -> None:
    """Fix Python, NumPy, and PyTorch RNG seeds for reproducible multi-seed runs."""
    random.seed(seed)
    np.random.seed(seed)
    torch.manual_seed(seed)
    if torch.cuda.is_available():
        torch.cuda.manual_seed_all(seed)


def compute_translation_metrics(
    predictions: list[str],
    references: list[str],
    top5_acc: float | None = None,
) -> dict[str, float]:
    """Compute primary classification/WER metrics and secondary cumulative corpus sacreBLEU/ROUGE-L."""
    clean_preds = [p.strip() if p.strip() else "<empty>" for p in predictions]
    clean_refs = [r.strip() if r.strip() else "<empty>" for r in references]

    # 1. Exact sentence match (Top-1 accuracy) and Top-5 accuracy
    exact_match = float(np.mean([p == r for p, r in zip(clean_preds, clean_refs)])) * 100.0
    resolved_top5 = exact_match if top5_acc is None else float(top5_acc)

    # 2. Macro-averaged Precision, Recall, and F1 (treats every phrase equally so frequent phrases can't hide rare errors)
    gt_classes = sorted(set(clean_refs))
    precisions, recalls, f1s = [], [], []
    for cls in gt_classes:
        tp = sum(1 for p, r in zip(clean_preds, clean_refs) if p == cls and r == cls)
        fp = sum(1 for p, r in zip(clean_preds, clean_refs) if p == cls and r != cls)
        fn = sum(1 for p, r in zip(clean_preds, clean_refs) if p != cls and r == cls)
        prec = tp / (tp + fp) if (tp + fp) > 0 else 0.0
        rec = tp / (tp + fn) if (tp + fn) > 0 else 0.0
        f1 = (2.0 * prec * rec / (prec + rec)) if (prec + rec) > 0 else 0.0
        precisions.append(prec * 100.0)
        recalls.append(rec * 100.0)
        f1s.append(f1 * 100.0)

    # 3. Word Error Rate (WER % = word substitutions + insertions + deletions divided by reference words; lower is better)
    wer_score = float(jiwer.wer(clean_refs, clean_preds)) * 100.0

    # 4. Secondary metrics: length-complete corpus sacreBLEU (so short 1-3 word clips are not dropped from n-gram denominators) and ROUGE-L
    b_res = SacreBLEU(smooth_method="none", effective_order=False).corpus_score(clean_preds, [clean_refs])
    adj_totals = [sum(max(1, len(p.split()) - n + 1) for p in clean_preds) for n in (1, 2, 3, 4)]
    prec_n = [
        (float(b_res.counts[i]) / adj_totals[i]) * 100.0 if adj_totals[i] > 0 else 0.0
        for i in range(4)
    ]

    def _cum_bleu(k: int) -> float:
        if any(p <= 0.0 for p in prec_n[:k]):
            return 0.0
        return float(b_res.bp) * math.exp(sum(math.log(p) for p in prec_n[:k]) / k)

    bleu1 = _cum_bleu(1)
    bleu2 = _cum_bleu(2)
    bleu4 = _cum_bleu(4)

    scorer = rouge_scorer.RougeScorer(["rougeL"], use_stemmer=True)
    rouge_l = float(
        np.mean([scorer.score(r, p)["rougeL"].fmeasure for r, p in zip(clean_refs, clean_preds)])
    ) * 100.0

    return {
        "Exact Match (%)": round(exact_match, 2),
        "Top-5 Acc (%)": round(resolved_top5, 2),
        "Macro-P (%)": round(float(np.mean(precisions)) if precisions else 0.0, 2),
        "Macro-R (%)": round(float(np.mean(recalls)) if recalls else 0.0, 2),
        "Macro-F1 (%)": round(float(np.mean(f1s)) if f1s else 0.0, 2),
        "WER (%)": round(wer_score, 2),
        "BLEU-1": round(bleu1, 2),
        "BLEU-2": round(bleu2, 2),
        "BLEU-4": round(bleu4, 2),
        "ROUGE-L": round(rouge_l, 2),
    }


def _build_candidate_tensor(
    candidate_phrases: list[str],
    vocab: Vocabulary,
    max_tokens: int,
    device: torch.device,
) -> torch.Tensor:
    """Encode all recurring candidate phrases into a padded `[K, L]` token tensor for Top-5 scoring."""
    encoded = []
    for phrase in candidate_phrases:
        ids = vocab.encode(phrase)[:max_tokens]
        if ids[-1] != vocab.eos_id:
            ids[-1] = vocab.eos_id
        encoded.append(ids)
    max_len = max(len(x) for x in encoded)
    cand_tensor = torch.full((len(encoded), max_len), fill_value=vocab.pad_id, dtype=torch.long, device=device)
    for idx, ids in enumerate(encoded):
        cand_tensor[idx, : len(ids)] = torch.tensor(ids, dtype=torch.long, device=device)
    return cand_tensor


@torch.no_grad()
def _score_seq2seq_candidates(
    model: nn.Module,
    src: torch.Tensor,
    src_mask: torch.Tensor,
    cand_tokens: torch.Tensor,
    pad_id: int,
) -> torch.Tensor:
    """Score `[B, K]` length-normalized sequence log-likelihoods over recurring phrases.

    Greedy decoding only outputs 1 string, so to measure Top-5 accuracy fairly alongside the classifier,
    we teacher-force all K candidate phrases in parallel and rank them by mean log-probability per token.
    """
    bsz = src.size(0)
    num_cand, cand_len = cand_tokens.shape
    tgt_in = cand_tokens[:, :-1]
    tgt_out = cand_tokens[:, 1:]
    valid_mask = (tgt_out != pad_id).float()
    lengths = valid_mask.sum(dim=1).clamp(min=1.0)

    tgt_in_rep = tgt_in.unsqueeze(0).expand(bsz, num_cand, -1).reshape(bsz * num_cand, cand_len - 1)
    tgt_out_rep = tgt_out.unsqueeze(0).expand(bsz, num_cand, -1).reshape(bsz * num_cand, cand_len - 1)

    # Batched teacher-forced evaluation of all K candidate phrases against each clip's visual memory
    if hasattr(model, "encoder"):
        memory = model.encoder(src, src_mask)
        bow_logits = model.pool_encoder_bow_logits(memory, src_mask) if model.use_bow else None
        mem_rep = memory.repeat_interleave(num_cand, dim=0)
        mask_rep = src_mask.repeat_interleave(num_cand, dim=0)
        causal_mask = nn.Transformer.generate_square_subsequent_mask(cand_len - 1, device=src.device).bool()
        tgt_emb = model.target_norm(model.pos_encoding(model.target_embedding(tgt_in_rep)))
        dec_out = model.decoder(
            tgt=tgt_emb,
            memory=mem_rep,
            tgt_mask=causal_mask,
            tgt_key_padding_mask=(tgt_in_rep == pad_id),
            memory_key_padding_mask=mask_rep,
        )
        logits = model.output_projection(dec_out)
        if bow_logits is not None:
            logits = logits + BOW_FUSION_WEIGHT * bow_logits.repeat_interleave(num_cand, dim=0).unsqueeze(1)
    else:
        hidden = model._encode(src, src_mask)
        hidden_rep = hidden.repeat_interleave(num_cand, dim=1)
        tgt_emb = model.target_embedding(tgt_in_rep)
        dec_out, _ = model.decoder_gru(tgt_emb, hidden_rep)
        logits = model.output_projection(dec_out)

    log_probs = F.log_softmax(logits, dim=-1)
    tok_lp = log_probs.gather(-1, tgt_out_rep.unsqueeze(-1)).squeeze(-1).reshape(bsz, num_cand, cand_len - 1)
    return (tok_lp * valid_mask.unsqueeze(0)).sum(dim=-1) / lengths.unsqueeze(0)


def evaluate_seq2seq_model(
    model: nn.Module,
    loader: DataLoader,
    vocab: Vocabulary,
    device: torch.device,
    criterion: nn.Module,
    candidate_phrases: list[str] | None = None,
) -> tuple[float, dict[str, float], pd.DataFrame]:
    """Evaluate loss, Top-1/Top-5 accuracy, Macro-P/R/F1, WER, BLEU, ROUGE-L, and predictions."""
    model.eval()
    total_loss, total_batches = 0.0, 0
    all_preds, all_refs, all_clips = [], [], []

    phrases = candidate_phrases if candidate_phrases is not None else getattr(loader.dataset, "id_to_phrase", None)
    cand_tensor = _build_candidate_tensor(phrases, vocab, max_tokens=14, device=device) if phrases else None
    phrase_idx_map = {p: i for i, p in enumerate(phrases)} if phrases else {}
    top5_hits: list[float] = []

    with torch.no_grad():
        for batch in loader:
            src = batch["src_features"].to(device)
            src_mask = batch["src_pad_mask"].to(device)
            tgt = batch["tgt_tokens"].to(device)

            # Compute teacher-forced cross-entropy validation/test loss
            logits = model(src, src_mask, tgt[:, :-1])
            loss = criterion(logits.reshape(-1, model.vocab_size), tgt[:, 1:].reshape(-1))
            total_loss += float(loss.item())
            total_batches += 1

            # Decode predictions autoregressively without ground-truth tokens
            pred_id_lists = model.greedy_decode(src, src_mask, max_len=tgt.size(1) + 2)
            decoded_preds = [vocab.decode(pred_ids) for pred_ids in pred_id_lists]

            # Rank candidate phrases for Top-5 accuracy
            if cand_tensor is not None:
                cand_scores = _score_seq2seq_candidates(model, src, src_mask, cand_tensor, vocab.pad_id)
                k = min(5, cand_tensor.size(0))
                top5_indices = cand_scores.topk(k, dim=-1).indices.cpu().tolist()
            else:
                top5_indices = []

            for i, (clip_id, ref_str, pred_str) in enumerate(zip(batch["clip_ids"], batch["sentences"], decoded_preds)):
                all_clips.append(clip_id)
                all_refs.append(ref_str)
                all_preds.append(pred_str)
                if cand_tensor is not None:
                    ref_idx = phrase_idx_map.get(ref_str, -1)
                    top5_hits.append(1.0 if (ref_idx in top5_indices[i] or pred_str == ref_str) else 0.0)

    avg_loss = total_loss / max(1, total_batches)
    top5_acc = float(np.mean(top5_hits)) * 100.0 if top5_hits else None
    metrics = compute_translation_metrics(all_preds, all_refs, top5_acc=top5_acc)
    samples_df = pd.DataFrame({"clip_id": all_clips, "ground_truth": all_refs, "predicted": all_preds})
    return avg_loss, metrics, samples_df


def evaluate_phrase_classifier(
    model: KeypointPhraseClassifier,
    loader: DataLoader,
    id_to_phrase: list[str],
    device: torch.device,
    criterion: nn.Module,
) -> tuple[float, dict[str, float], pd.DataFrame]:
    """Evaluate the Encoder-Only Phrase Classifier using the exact same primary/secondary metrics."""
    model.eval()
    total_loss, total_batches = 0.0, 0
    all_preds, all_refs, all_clips, top5_hits, confidences = [], [], [], [], []
    phrase_to_idx = {p: i for i, p in enumerate(id_to_phrase)}

    with torch.no_grad():
        for batch in loader:
            src = batch["src_features"].to(device)
            src_mask = batch["src_pad_mask"].to(device)
            targets = batch["phrase_ids"].to(device)

            logits = model(src, src_mask)
            loss = criterion(logits, targets)
            total_loss += float(loss.item())
            total_batches += 1

            # Extract Top-1 predicted phrase, Top-1 softmax confidence, and Top-5 class indices
            probs = torch.softmax(logits, dim=-1)
            k = min(5, logits.size(-1))
            top1_vals, top1_idx = probs.max(dim=-1)
            top5_idx = probs.topk(k, dim=-1).indices.cpu().tolist()

            for clip_id, ref_str, p_idx, conf, t5 in zip(
                batch["clip_ids"],
                batch["sentences"],
                top1_idx.cpu().tolist(),
                (top1_vals * 100.0).cpu().tolist(),
                top5_idx,
            ):
                all_clips.append(clip_id)
                all_refs.append(ref_str)
                all_preds.append(id_to_phrase[p_idx])
                confidences.append(round(float(conf), 1))
                top5_hits.append(1.0 if phrase_to_idx.get(ref_str, -1) in t5 else 0.0)

    avg_loss = total_loss / max(1, total_batches)
    top5_acc = float(np.mean(top5_hits)) * 100.0 if top5_hits else 0.0
    metrics = compute_translation_metrics(all_preds, all_refs, top5_acc=top5_acc)
    samples_df = pd.DataFrame({
        "clip_id": all_clips,
        "ground_truth": all_refs,
        "predicted": all_preds,
        "confidence (%)": confidences,
    })
    return avg_loss, metrics, samples_df


def _build_optimizer_and_scheduler(
    model: nn.Module,
    num_epochs: int,
    lr: float = 6e-4,
    weight_decay: float = 1.5e-2,
    warmup_epochs: int = 4,
) -> tuple[torch.optim.Optimizer, torch.optim.lr_scheduler.LRScheduler]:
    """Configure AdamW with linear warmup (stabilizes early attention) + cosine decay (settles smoothly)."""
    # AdamW decouples weight decay from gradient scaling, preventing large weights from memorizing small datasets
    optimizer = torch.optim.AdamW(model.parameters(), lr=lr, weight_decay=weight_decay)
    warmup = max(1, min(warmup_epochs, num_epochs - 1))
    sched_warm = torch.optim.lr_scheduler.LinearLR(optimizer, start_factor=0.1, total_iters=warmup)
    sched_cos = torch.optim.lr_scheduler.CosineAnnealingLR(optimizer, T_max=max(1, num_epochs - warmup), eta_min=1e-5)
    scheduler = torch.optim.lr_scheduler.SequentialLR(optimizer, schedulers=[sched_warm, sched_cos], milestones=[warmup])
    return optimizer, scheduler


def _compute_train_batch_loss(
    model: nn.Module,
    batch: dict[str, Any],
    vocab: Vocabulary,
    criterion: nn.Module,
    bow_criterion: nn.Module,
    device: torch.device,
    is_classifier: bool,
) -> tuple[torch.Tensor, float]:
    """Compute `(total_loss_for_backprop, main_ce_loss_float)` for Classifier, GRU, or Transformer Seq2Seq."""
    src = batch["src_features"].to(device)
    src_mask = batch["src_pad_mask"].to(device)

    if is_classifier:
        logits = model(src, src_mask)
        loss = criterion(logits, batch["phrase_ids"].to(device))
        return loss, float(loss.item())

    tgt = batch["tgt_tokens"].to(device)
    tgt_in = tgt[:, :-1].clone()
    tgt_out = tgt[:, 1:]

    # Randomly replace 12% of multi-word target inputs with <unk> so the decoder relies on video instead of text shortcuts
    if tgt_in.size(1) > 2:
        drop_mask = (torch.rand_like(tgt_in, dtype=torch.float32) < 0.12) & (tgt_in >= 4)
        tgt_in = tgt_in.masked_fill(drop_mask, vocab.unk_id)

    if hasattr(model, "forward_with_bow"):
        logits, bow_logits = model.forward_with_bow(src, src_mask, tgt_in)
        ce_loss = criterion(logits.reshape(-1, len(vocab)), tgt_out.reshape(-1))
        # Visual Bag-of-Words loss trains the encoder to predict which words occur anywhere in the clip
        loss = ce_loss + (0.35 * bow_criterion(bow_logits, batch["bow_targets"].to(device)) if bow_logits is not None else 0.0)
        return loss, float(ce_loss.item())

    logits = model(src, src_mask, tgt_in)
    ce_loss = criterion(logits.reshape(-1, len(vocab)), tgt_out.reshape(-1))
    return ce_loss, float(ce_loss.item())


def _build_best_checkpoint_payload(
    model: nn.Module,
    epoch: int,
    val_loss: float,
    val_metrics: dict[str, float] | None,
    id_to_phrase: list[str],
    seed: int = 42,
) -> dict[str, Any]:
    """Package weights and model metadata saved to `best_model.pt` / `best_classifier.pt`."""
    payload: dict[str, Any] = {
        "epoch": int(epoch),
        "seed": int(seed),
        "val_loss": round(float(val_loss), 4),
        "model_state": model.state_dict(),
        "val_metrics": val_metrics or {},
        "d_model": model.d_model,
    }
    if isinstance(model, KeypointPhraseClassifier):
        payload["id_to_phrase"] = id_to_phrase
    else:
        payload.update({
            "nhead": model.nhead,
            "num_encoder_layers": model.num_encoder_layers,
            "num_decoder_layers": model.num_decoder_layers,
            "dim_feedforward": model.dim_feedforward,
            "use_bow": model.use_bow,
            "vocab_size": model.vocab_size,
        })
    return payload


def train_model(
    model: nn.Module,
    train_loader: DataLoader,
    val_loader: DataLoader,
    vocab: Vocabulary,
    checkpoint_dir: Path,
    device: torch.device,
    num_epochs: int = 40,
    lr: float = 6e-4,
    best_name: str = "best_model.pt",
    desc: str = "Training Model",
) -> pd.DataFrame:
    """Unified trainer for Encoder-Decoder or Encoder+Classifier saving only the lowest-val-loss weights."""
    checkpoint_dir.mkdir(parents=True, exist_ok=True)
    best_model_path = checkpoint_dir / best_name
    is_classifier = isinstance(model, KeypointPhraseClassifier)
    id_to_phrase = list(val_loader.dataset.id_to_phrase)

    optimizer, scheduler = _build_optimizer_and_scheduler(model, num_epochs=num_epochs, lr=lr)
    # label_smoothing=0.05 prevents overconfident logits that cause memorization on small datasets
    criterion = (
        nn.CrossEntropyLoss(label_smoothing=0.05)
        if is_classifier
        else nn.CrossEntropyLoss(ignore_index=vocab.pad_id, label_smoothing=0.05)
    )
    # pos_weight=5 offsets word sparsity across the scoped vocabulary (typically 1-4 active words per clip)
    bow_criterion = nn.BCEWithLogitsLoss(pos_weight=torch.full((len(vocab),), 5.0, device=device))

    best_val_loss, best_epoch = float("inf"), 0
    history: list[dict[str, Any]] = []

    epoch_bar = tqdm(range(1, num_epochs + 1), desc=desc, unit="epoch")
    for epoch in epoch_bar:
        model.train()
        train_loss_sum, num_batches = 0.0, 0
        for batch in train_loader:
            optimizer.zero_grad()
            loss, main_ce = _compute_train_batch_loss(model, batch, vocab, criterion, bow_criterion, device, is_classifier)
            loss.backward()
            torch.nn.utils.clip_grad_norm_(model.parameters(), max_norm=1.0)
            optimizer.step()
            train_loss_sum += main_ce
            num_batches += 1

        scheduler.step()
        train_loss = train_loss_sum / max(1, num_batches)
        if is_classifier:
            val_loss, val_metrics, _ = evaluate_phrase_classifier(model, val_loader, id_to_phrase, device, criterion)
        else:
            val_loss, val_metrics, _ = evaluate_seq2seq_model(model, val_loader, vocab, device, criterion)

        history.append({"epoch": epoch, "train_loss": round(train_loss, 4), "val_loss": round(val_loss, 4), **val_metrics})

        # Save best weights strictly when validation loss hits a new minimum (single early-stopping criterion)
        if val_loss < best_val_loss:
            best_val_loss, best_epoch = val_loss, epoch
            torch.save(_build_best_checkpoint_payload(model, epoch, val_loss, val_metrics, id_to_phrase, seed=42), best_model_path)

        epoch_bar.set_postfix(
            train_loss=f"{train_loss:.3f}",
            val_loss=f"{val_loss:.3f}",
            best_ep=best_epoch,
            acc=f"{val_metrics['Exact Match (%)']:.1f}%",
            top5=f"{val_metrics['Top-5 Acc (%)']:.1f}%",
        )

    return pd.DataFrame(history)


def _summarize_fit_verdict(name: str, history_df: pd.DataFrame) -> int:
    """Print an honest convergence/overfitting verdict and return the lowest-val-loss epoch."""
    min_val_idx = int(history_df["val_loss"].idxmin())
    best_ep = int(history_df.loc[min_val_idx, "epoch"])
    min_val = float(history_df.loc[min_val_idx, "val_loss"])
    final_ep = int(history_df["epoch"].iloc[-1])
    final_val = float(history_df["val_loss"].iloc[-1])
    final_tr = float(history_df["train_loss"].iloc[-1])
    val_rise = final_val - min_val

    if final_tr > 3.0 and final_val > 3.0:
        verdict = "UNDERFITTING (both training and validation losses remain high)"
    elif val_rise > 0.15 or (best_ep < final_ep and val_rise > 0.05 and final_tr < min_val - 0.30):
        verdict = f"OVERFITTING AFTER EPOCH {best_ep} (val rose +{val_rise:.3f} while train fell to {final_tr:.3f}; best ckpt @ Ep {best_ep})"
    else:
        verdict = f"STABLE CONVERGENCE (best @ Ep {best_ep}/{final_ep}, val divergence +{val_rise:.3f}, final Val {final_val:.4f} vs Train {final_tr:.4f})"

    print(f"[{name}] {verdict}")
    return best_ep


def _plot_loss_axis(ax: Any, df: pd.DataFrame, best_ep: int, title: str) -> None:
    """Plot Train vs. Val Loss with a vertical dashed marker at the lowest validation-loss epoch."""
    ax.plot(df["epoch"], df["train_loss"], label="Train Loss", color="#00E5FF", lw=2)
    ax.plot(df["epoch"], df["val_loss"], label="Val Loss", color="#FFAB00", lw=2)
    ax.axvline(best_ep, color="#EF4444", ls="--", lw=1.5, label=f"Best Val Loss (Ep {best_ep})")
    ax.set_xlabel("Epoch")
    ax.set_ylabel("Cross-Entropy Loss")
    ax.set_title(title)
    ax.legend()
    ax.grid(True, alpha=0.25)


def diagnose_fit_and_plot_curves(history_df: pd.DataFrame, title_prefix: str = "Proposed Encoder-Decoder") -> None:
    """Plot Train vs. Val Loss alongside Validation Top-1, Top-5, and Macro-F1 progression."""
    best_ep = _summarize_fit_verdict(title_prefix, history_df)
    fig, (ax1, ax2) = plt.subplots(1, 2, figsize=(13, 4.5))
    _plot_loss_axis(ax1, history_df, best_ep, f"{title_prefix} — Train vs. Val Loss")

    ax2.plot(history_df["epoch"], history_df["Exact Match (%)"], label="Val Top-1 Acc (%)", color="#10B981", lw=2)
    ax2.plot(history_df["epoch"], history_df["Macro-F1 (%)"], label="Val Macro-F1 (%)", color="#A855F7", lw=2)
    if "Top-5 Acc (%)" in history_df.columns:
        ax2.plot(history_df["epoch"], history_df["Top-5 Acc (%)"], label="Val Top-5 Acc (%)", color="#3B82F6", lw=1.8, ls="--")
    ax2.axvline(best_ep, color="#EF4444", ls="--", lw=1.2)
    ax2.set_xlabel("Epoch")
    ax2.set_ylabel("Score (%)")
    ax2.set_title(f"{title_prefix} — Val Top-1, Top-5 & Macro-F1")
    ax2.legend()
    ax2.grid(True, alpha=0.25)
    plt.tight_layout()
    plt.show()


def plot_variant_loss_comparison(seq2seq_df: pd.DataFrame, clf_df: pd.DataFrame) -> None:
    """Plot side-by-side Train vs. Val Loss curves for Encoder-Decoder and Encoder+Classifier."""
    best_s2s_ep = _summarize_fit_verdict("Encoder-Decoder", seq2seq_df)
    best_clf_ep = _summarize_fit_verdict("Encoder + Classifier", clf_df)
    fig, (ax1, ax2) = plt.subplots(1, 2, figsize=(13, 4.5))
    _plot_loss_axis(ax1, seq2seq_df, best_s2s_ep, "Proposed: Transformer Encoder-Decoder")
    _plot_loss_axis(ax2, clf_df, best_clf_ep, "Comparison: Transformer Encoder + Classifier")
    plt.tight_layout()
    plt.show()


@torch.no_grad()
def _compute_val_loss_only(
    model: nn.Module,
    val_loader: DataLoader,
    vocab: Vocabulary,
    device: torch.device,
    criterion: nn.Module,
    is_classifier: bool,
) -> float:
    """Fast teacher-forced validation loss inside benchmark epochs (skips slow per-epoch decoding)."""
    model.eval()
    total_loss, total_batches = 0.0, 0
    for batch in val_loader:
        src = batch["src_features"].to(device)
        src_mask = batch["src_pad_mask"].to(device)
        if is_classifier:
            loss = criterion(model(src, src_mask), batch["phrase_ids"].to(device))
        else:
            tgt = batch["tgt_tokens"].to(device)
            logits = model(src, src_mask, tgt[:, :-1])
            loss = criterion(logits.reshape(-1, len(vocab)), tgt[:, 1:].reshape(-1))
        total_loss += float(loss.item())
        total_batches += 1
    return total_loss / max(1, total_batches)


@torch.no_grad()
def _measure_single_clip_latency_ms(
    model: nn.Module,
    test_loader: DataLoader,
    device: torch.device,
    is_classifier: bool,
    max_clips: int = 30,
) -> float:
    """Measure average single-clip (`batch_size=1`) PyTorch CPU inference latency in milliseconds."""
    model.eval()
    dataset = test_loader.dataset
    n_clips = min(max_clips, len(dataset))
    if n_clips == 0:
        return 0.0

    # Run 2 warm-up clips before timing so one-time setup does not inflate latency
    for idx in range(min(2, n_clips)):
        src = dataset[idx]["features"].unsqueeze(0).to(device)
        mask = torch.zeros((1, src.size(1)), dtype=torch.bool, device=device)
        _ = model(src, mask) if is_classifier else model.greedy_decode(src, mask, max_len=12)

    times_ms: list[float] = []
    for idx in range(n_clips):
        src = dataset[idx]["features"].unsqueeze(0).to(device)
        mask = torch.zeros((1, src.size(1)), dtype=torch.bool, device=device)
        t0 = time.perf_counter()
        _ = model(src, mask) if is_classifier else model.greedy_decode(src, mask, max_len=12)
        times_ms.append((time.perf_counter() - t0) * 1000.0)
    return round(float(np.mean(times_ms)), 2)


def _instantiate_benchmark_model(model_kind: str, vocab_size: int, num_phrases: int, device: torch.device) -> nn.Module:
    """Create one of the compared `d_model=128` neural architectures with identical regularization."""
    if model_kind == "gru":
        return KeypointGRUSeq2Seq(vocab_size=vocab_size, d_model=128, num_layers=2, dropout=0.28).to(device)
    if model_kind == "encoder_clf":
        return KeypointPhraseClassifier(num_phrases=num_phrases, d_model=128, nhead=4, num_layers=2, dim_feedforward=256, dropout=0.28).to(device)
    if model_kind == "transformer_nobow":
        return KeypointSeq2SeqTransformer(vocab_size=vocab_size, d_model=128, dropout=0.28, use_bow=False).to(device)
    if model_kind == "transformer_bow":
        return KeypointSeq2SeqTransformer(vocab_size=vocab_size, d_model=128, dropout=0.28, use_bow=True).to(device)
    raise ValueError(f"Unknown model_kind: {model_kind}")


def _evaluate_and_package(
    model: nn.Module,
    model_kind: str,
    test_loader: DataLoader,
    vocab: Vocabulary,
    id_to_phrase: list[str],
    device: torch.device,
    best_epoch: int,
    best_val_loss: float,
) -> dict[str, Any]:
    """Evaluate a trained model once on the unseen test split and measure its single-clip latency."""
    is_clf = model_kind == "encoder_clf"
    criterion = nn.CrossEntropyLoss(label_smoothing=0.05) if is_clf else nn.CrossEntropyLoss(ignore_index=vocab.pad_id, label_smoothing=0.05)
    if is_clf:
        _, test_metrics, preds_df = evaluate_phrase_classifier(model, test_loader, id_to_phrase, device, criterion)
    else:
        _, test_metrics, preds_df = evaluate_seq2seq_model(model, test_loader, vocab, device, criterion, candidate_phrases=id_to_phrase)

    return {
        "params": sum(p.numel() for p in model.parameters() if p.requires_grad),
        "latency_ms": _measure_single_clip_latency_ms(model, test_loader, device, is_clf),
        "best_epoch": int(best_epoch),
        "best_val_loss": round(float(best_val_loss), 4),
        "metrics": test_metrics,
        "preds": preds_df.to_dict("records"),
    }


def _train_single_model_for_seed(
    model_kind: str,
    seed: int,
    train_dataset: How2SignLandmarkDataset,
    val_loader: DataLoader,
    test_loader: DataLoader,
    vocab: Vocabulary,
    device: torch.device,
    batch_size: int = 32,
    num_epochs: int = 40,
    lr: float = 6e-4,
    run_bar: Any | None = None,
) -> tuple[dict[str, Any], nn.Module | None]:
    """Train one model architecture for one random seed under uniform settings and lowest-val-loss selection."""
    set_global_seed(seed)
    id_to_phrase = list(train_dataset.id_to_phrase)

    # 1. Majority-Class Baseline: always outputs the single most common phrase in training
    if model_kind == "majority":
        counts: dict[str, int] = {}
        for item in train_dataset.samples:
            counts[item["sentence"]] = counts.get(item["sentence"], 0) + 1
        majority_phrase = max(counts.items(), key=lambda x: x[1])[0]
        all_clips, all_refs, all_preds = [], [], []
        for batch in test_loader:
            all_clips.extend(batch["clip_ids"])
            all_refs.extend(batch["sentences"])
            all_preds.extend([majority_phrase] * len(batch["clip_ids"]))
        metrics = compute_translation_metrics(all_preds, all_refs, top5_acc=None)
        preds_df = pd.DataFrame({"clip_id": all_clips, "ground_truth": all_refs, "predicted": all_preds})
        return {"params": 0, "latency_ms": 0.0, "best_epoch": 0, "best_val_loss": 0.0, "metrics": metrics, "preds": preds_df.to_dict("records")}, None

    # 2. Create seed-specific balanced DataLoader, model, optimizer/scheduler, and losses
    is_clf = model_kind == "encoder_clf"
    train_loader = build_balanced_train_loader(train_dataset, batch_size=batch_size, pad_id=vocab.pad_id, seed=seed)
    model = _instantiate_benchmark_model(model_kind, len(vocab), len(id_to_phrase), device)
    optimizer, scheduler = _build_optimizer_and_scheduler(model, num_epochs=num_epochs, lr=lr)
    criterion = nn.CrossEntropyLoss(label_smoothing=0.05) if is_clf else nn.CrossEntropyLoss(ignore_index=vocab.pad_id, label_smoothing=0.05)
    # pos_weight=5 offsets word sparsity across the scoped vocabulary (typically 1-4 active words per clip)
    bow_criterion = nn.BCEWithLogitsLoss(pos_weight=torch.full((len(vocab),), 5.0, device=device))

    best_val_loss, best_epoch = float("inf"), 0
    best_state = copy.deepcopy(model.state_dict())

    # 3. Train for num_epochs and snapshot weights strictly at lowest validation loss
    for epoch in range(1, num_epochs + 1):
        if run_bar is not None:
            run_bar.set_description(f"Benchmark [{model_kind} | seed={seed} | ep {epoch}/{num_epochs}]")
        model.train()
        for batch in train_loader:
            optimizer.zero_grad()
            loss, _ = _compute_train_batch_loss(model, batch, vocab, criterion, bow_criterion, device, is_clf)
            loss.backward()
            torch.nn.utils.clip_grad_norm_(model.parameters(), max_norm=1.0)
            optimizer.step()

        scheduler.step()
        val_loss = _compute_val_loss_only(model, val_loader, vocab, device, criterion, is_clf)
        if val_loss < best_val_loss:
            best_val_loss, best_epoch = val_loss, epoch
            best_state = copy.deepcopy(model.state_dict())

    # 4. Restore lowest-val-loss weights and run full evaluation on the unseen signer-independent test split
    model.load_state_dict(best_state)
    return _evaluate_and_package(model, model_kind, test_loader, vocab, id_to_phrase, device, best_epoch, best_val_loss), model


def run_multiseed_benchmark(
    train_dataset: How2SignLandmarkDataset,
    val_loader: DataLoader,
    test_loader: DataLoader,
    vocab: Vocabulary,
    checkpoint_dir: Path,
    device: torch.device,
    seeds: tuple[int, ...] = (42, 123, 456, 789, 999),
    batch_size: int = 32,
    num_epochs: int = 40,
    lr: float = 6e-4,
) -> tuple[pd.DataFrame, pd.DataFrame, pd.DataFrame, dict[str, pd.DataFrame]]:
    """Run all baselines and ablations across 5 random seeds under identical training and early-stopping rules."""
    checkpoint_dir.mkdir(parents=True, exist_ok=True)
    model_specs = [
        ("majority", "Majority-class baseline", True),
        ("gru", "GRU seq2seq (d=128, 2L)", True),
        ("encoder_clf", "Transformer encoder + classifier (d=128, 2L)", True),
        ("transformer_nobow", "Transformer encoder-decoder w/o BoW (Ablation)", False),
        ("transformer_bow", "Transformer encoder-decoder (Proposed)", True),
    ]
    step4_ckpts = {"transformer_bow": checkpoint_dir / "best_model.pt", "encoder_clf": checkpoint_dir / "best_classifier.pt"}

    run_bar = tqdm(total=len(model_specs) * len(seeds), desc="5-Seed Fair Benchmark", unit="run")
    raw_rows: list[dict[str, Any]] = []
    best_preds_by_model: dict[str, pd.DataFrame] = {}
    id_to_phrase = list(train_dataset.id_to_phrase)

    # Track the strictly lowest-val-loss Proposed Transformer across all 5 seeds for ONNX export (zero test leakage)
    best_export_val_loss = float("inf")
    best_export_info = ""
    if step4_ckpts["transformer_bow"].exists():
        s4 = torch.load(step4_ckpts["transformer_bow"], map_location="cpu", weights_only=False)
        best_export_val_loss = float(s4.get("val_loss", float("inf")))
        best_export_info = f"seed={s4.get('seed', 42)}, Ep {s4.get('epoch', 0)}, val_loss={best_export_val_loss:.4f}"

    # Execute each (model, seed) pair under identical splits, sampler, augmentations, and lowest-val-loss stopping
    for kind, display_name, _ in model_specs:
        best_val_for_model = float("inf")
        for seed in seeds:
            if int(seed) == 42 and kind in step4_ckpts and step4_ckpts[kind].exists():
                # Reuse the seed=42 weights already trained in Step 4 instead of retraining them
                ckpt = torch.load(step4_ckpts[kind], map_location=device, weights_only=False)
                trained_model = _instantiate_benchmark_model(kind, len(vocab), len(id_to_phrase), device)
                trained_model.load_state_dict(ckpt["model_state"])
                res = _evaluate_and_package(trained_model, kind, test_loader, vocab, id_to_phrase, device, ckpt.get("epoch", 0), ckpt.get("val_loss", 0.0))
            else:
                res, trained_model = _train_single_model_for_seed(
                    model_kind=kind, seed=int(seed), train_dataset=train_dataset, val_loader=val_loader,
                    test_loader=test_loader, vocab=vocab, device=device, batch_size=batch_size,
                    num_epochs=num_epochs, lr=lr, run_bar=run_bar,
                )

            # Promote the lowest-val-loss Proposed Transformer seed to best_model.pt for Notebook 03 ONNX export
            if kind == "transformer_bow" and trained_model is not None and res["best_val_loss"] < best_export_val_loss:
                best_export_val_loss = float(res["best_val_loss"])
                best_export_info = f"seed={seed}, Ep {res['best_epoch']}, val_loss={best_export_val_loss:.4f}"
                torch.save(
                    _build_best_checkpoint_payload(trained_model, res["best_epoch"], best_export_val_loss, res["metrics"], id_to_phrase, seed=int(seed)),
                    step4_ckpts["transformer_bow"],
                )

            raw_rows.append({
                "Model": display_name, "seed": int(seed), "Params": int(res["params"]),
                "Latency (ms)": float(res.get("latency_ms", 0.0)), "Best Epoch": int(res.get("best_epoch", 0)),
                "Best Val Loss": float(res.get("best_val_loss", 0.0)), **res["metrics"],
            })
            # Store test predictions from the lowest-val-loss seed for Step 6 error analysis (never selected by test score)
            val_l = float(res.get("best_val_loss", 0.0))
            if val_l <= best_val_for_model or display_name not in best_preds_by_model:
                best_val_for_model = val_l
                best_preds_by_model[display_name] = pd.DataFrame(res["preds"])
            run_bar.update(1)
            run_bar.set_postfix(model=kind, seed=seed, acc=f"{res['metrics']['Exact Match (%)']:.1f}%", ep=res.get("best_epoch", 0))

    run_bar.close()
    if best_export_info:
        print(f"Saved best_model.pt selected strictly by lowest validation loss ({best_export_info}).")
    raw_runs_df = pd.DataFrame(raw_rows)

    # Format Table 1 (Supervisor's exact 4-model comparison) and Table 2 (full metrics + BoW ablation)
    metric_cols = [
        "Exact Match (%)", "Top-5 Acc (%)", "Macro-P (%)", "Macro-R (%)", "Macro-F1 (%)",
        "WER (%)", "BLEU-1", "BLEU-2", "BLEU-4", "ROUGE-L",
    ]
    supervisor_rows, full_rows, mean_top1 = [], [], {}
    for kind, display_name, in_supervisor_table in model_specs:
        sub = raw_runs_df[raw_runs_df["Model"] == display_name]
        params_val = int(sub["Params"].iloc[0])
        lat_str = f"{sub['Latency (ms)'].astype(float).mean():.1f} ms" if params_val > 0 else "-"
        param_str = f"{params_val:,}" if params_val > 0 else "-"
        mean_top1[kind] = float(sub["Exact Match (%)"].astype(float).mean())

        formatted = {col: f"{sub[col].astype(float).mean():.2f} ± {sub[col].astype(float).std(ddof=0):.2f}" for col in metric_cols}
        full_rows.append({"Model": display_name, "Params": param_str, "Latency (ms)": lat_str, **formatted})
        if in_supervisor_table:
            supervisor_rows.append({
                "Model": display_name, "Top-1 Acc (%)": formatted["Exact Match (%)"],
                "Top-5 Acc (%)": formatted["Top-5 Acc (%)"], "Macro-F1 (%)": formatted["Macro-F1 (%)"],
                "Parameters": param_str, "Latency (ms)": lat_str,
            })

    # Print transparent absolute percentage-point gaps (no misleading relative percentages)
    prop = mean_top1["transformer_bow"]
    print(f"\nAbsolute Top-1 Accuracy Differences ({len(seeds)}-seed mean, {len(test_loader.dataset)} unseen test clips):")
    print(f"  Proposed vs. Majority-class baseline     : {prop - mean_top1['majority']:+.2f} percentage points")
    print(f"  Proposed vs. GRU seq2seq                 : {prop - mean_top1['gru']:+.2f} percentage points")
    print(f"  Proposed vs. Transformer encoder+clf     : {prop - mean_top1['encoder_clf']:+.2f} percentage points")
    print(f"  Proposed (+BoW) vs. Transformer w/o BoW  : {prop - mean_top1['transformer_nobow']:+.2f} percentage points")

    return pd.DataFrame(supervisor_rows), pd.DataFrame(full_rows), raw_runs_df, best_preds_by_model


def plot_test_confusion_matrix(
    predictions_df: pd.DataFrame,
    top_k: int = 12,
    title: str = "Unseen Signer-Independent Test Split — Phrase Confusion Matrix",
) -> pd.DataFrame:
    """Plot a Confusion Matrix heatmap and return per-phrase Precision/Recall/F1 on the unseen test split."""
    counts = predictions_df["ground_truth"].value_counts()
    recurring = counts.index[:top_k].tolist()

    # Group any phrases outside top_k into an '<other>' bucket so the matrix stays legible
    has_other = len(counts) > top_k or any(p not in recurring for p in predictions_df["predicted"])
    labels = recurring + (["<other>"] if has_other else [])
    label_to_idx = {lbl: idx for idx, lbl in enumerate(labels)}

    y_true = [s if s in label_to_idx else "<other>" for s in predictions_df["ground_truth"]]
    y_pred = [s if s in label_to_idx else "<other>" for s in predictions_df["predicted"]]

    n_lbl = len(labels)
    cm = np.zeros((n_lbl, n_lbl), dtype=np.int32)
    for gt, pr in zip(y_true, y_pred):
        cm[label_to_idx[gt], label_to_idx[pr]] += 1

    # Render confusion matrix heatmap with cell counts
    fig, ax = plt.subplots(figsize=(10.5, 8.0))
    im = ax.imshow(cm, cmap="Blues")
    plt.colorbar(im, ax=ax, fraction=0.046, pad=0.04)

    ax.set_xticks(range(n_lbl))
    ax.set_yticks(range(n_lbl))
    ax.set_xticklabels(labels, rotation=40, ha="right", fontsize=9)
    ax.set_yticklabels(labels, fontsize=9)
    ax.set_xlabel("Predicted Sentence")
    ax.set_ylabel("Ground-Truth Sentence")
    ax.set_title(title)

    thresh = cm.max() / 2.0 if cm.max() > 0 else 1.0
    for i in range(n_lbl):
        for j in range(n_lbl):
            ax.text(
                j, i, str(cm[i, j]),
                ha="center", va="center",
                color="white" if cm[i, j] > thresh else "#1E293B",
                fontsize=9, fontweight="bold" if i == j and cm[i, j] > 0 else "normal",
            )
    plt.tight_layout()
    plt.show()

    # Compute per-phrase Precision, Recall, and F1 table for error analysis
    rows: list[dict[str, Any]] = []
    for idx, phrase in enumerate(recurring):
        tp = int(cm[idx, idx])
        support = int(cm[idx, :].sum())
        pred_total = int(cm[:, idx].sum())
        precision = (tp / pred_total * 100.0) if pred_total > 0 else 0.0
        recall = (tp / support * 100.0) if support > 0 else 0.0
        f1 = (2 * precision * recall / (precision + recall)) if (precision + recall) > 0 else 0.0
        rows.append({
            "Target Phrase": phrase,
            "Test Clips": support,
            "Correct": tp,
            "Precision (%)": round(precision, 1),
            "Recall / Acc (%)": round(recall, 1),
            "F1-Score (%)": round(f1, 1),
        })
    return pd.DataFrame(rows)
