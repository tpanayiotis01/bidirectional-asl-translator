"""Pure PyTorch 80-landmark Sign Language models: Transformer Encoder-Decoder, Encoder+Classifier, and GRU Seq2Seq."""

from __future__ import annotations

import math

import torch
import torch.nn as nn
import torch.nn.functional as F

from helpers import FEATURE_DIM

# Shared decoding weight blending Visual Bag-of-Words encoder logits with autoregressive decoder logits
# (kept identical across PyTorch, ONNX export, and Android OnnxSignTranslator.kt)
BOW_FUSION_WEIGHT = 0.25


# ===========================================================================
# 3. Pure PyTorch Encoder-Decoder Transformer & Shared-Encoder Classifier
# ===========================================================================
class SinusoidalPositionalEncoding(nn.Module):
    """Standard Transformer sinusoidal positional encoding across time steps."""

    def __init__(self, d_model: int, max_len: int = 512) -> None:
        super().__init__()
        pe = torch.zeros(max_len, d_model)
        position = torch.arange(0, max_len, dtype=torch.float32).unsqueeze(1)
        div_term = torch.exp(
            torch.arange(0, d_model, 2, dtype=torch.float32) * (-math.log(10000.0) / d_model)
        )
        pe[:, 0::2] = torch.sin(position * div_term)
        pe[:, 1::2] = torch.cos(position * div_term)
        self.register_buffer("pe", pe.unsqueeze(0))

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        return x + self.pe[:, : x.size(1)]


def canonicalize_landmarks_torch(src_features: torch.Tensor) -> torch.Tensor:
    """Blend wrist-local finger pose (75%) with shoulder-relative global position (25%) for signer invariance."""
    bsz = src_features.shape[0]
    pts = src_features.reshape(bsz, -1, 80, 3)

    # Normalize one 21-point hand: 75% wrist-centered/palm-scaled (same shape across hand sizes)
    # + 25% global position (keeps vertical height so forehead 'hello' differs from chin 'thank you')
    def _canon_hand(hand: torch.Tensor) -> torch.Tensor:
        valid = (hand.abs().sum(dim=-1, keepdim=True) > 1e-4).to(hand.dtype)
        wrist = hand[:, :, 0:1, :]
        palm_vec = hand[:, :, 9:10, :] - wrist
        palm_scale = (torch.sqrt((palm_vec * palm_vec).sum(dim=-1, keepdim=True) + 1e-6) / 0.33).clamp(0.70, 3.5)
        fingers_local = ((hand[:, :, 1:21, :] - wrist) / palm_scale).clamp(-2.5, 2.5)
        fingers_global = torch.tanh(hand[:, :, 1:21, :] * 0.75)
        fingers = (0.75 * fingers_local + 0.25 * fingers_global) * valid[:, :, 1:21, :]
        wrist_norm = torch.tanh(wrist * 0.75) * valid[:, :, 0:1, :]
        return torch.cat([wrist_norm, fingers], dim=2)

    # 1. Left Hand (0..20) and Right Hand (21..41)
    lh_out = _canon_hand(pts[:, :, 0:21, :])
    rh_out = _canon_hand(pts[:, :, 21:42, :])

    # 2. Upper Body Pose (42..52): softly downweighted so the model focuses on hands over actor body shape
    pose = pts[:, :, 42:53, :]
    pose_valid = (pose.abs().sum(dim=-1, keepdim=True) > 1e-4).to(pose.dtype)
    pose_out = torch.tanh(pose * 0.6) * 0.35 * pose_valid

    # 3. Facial Non-Manual Markers (53..79): nose-centered & eye-scaled expressions + gentle global head anchor
    face = pts[:, :, 53:80, :]
    face_valid = (face.abs().sum(dim=-1, keepdim=True) > 1e-4).to(face.dtype)
    nose = face[:, :, 24:25, :]
    eye_d = face[:, :, 10:11, :2] - face[:, :, 13:14, :2]
    eye_scale = (torch.sqrt((eye_d * eye_d).sum(dim=-1, keepdim=True) + 1e-6) / 0.28).clamp(0.70, 3.0)
    face_local = ((face - nose) / eye_scale).clamp(-2.0, 2.0) * 0.40
    face_global = torch.tanh(face * 0.75) * 0.25
    face_out = (face_local + face_global) * face_valid

    return torch.cat([lh_out, rh_out, pose_out, face_out], dim=2).reshape(bsz, -1, FEATURE_DIM)


class KeypointTransformerEncoder(nn.Module):
    """Shared motion-aware spatial-temporal encoder backbone."""

    def __init__(
        self,
        input_dim: int = FEATURE_DIM,
        d_model: int = 128,
        nhead: int = 4,
        num_layers: int = 2,
        dim_feedforward: int = 256,
        dropout: float = 0.28,
    ) -> None:
        super().__init__()
        self.d_model = d_model

        # Project 480-D motion features (240 position + 240 frame velocity) into d_model (128)
        self.input_projection = nn.Sequential(
            nn.Linear(input_dim * 2, d_model),
            nn.LayerNorm(d_model),
            nn.GELU(),
            nn.Dropout(dropout),
        )
        # Depthwise temporal convolution captures local 3-frame motion transitions
        self.temporal_conv = nn.Conv1d(d_model, d_model, kernel_size=3, padding=1, groups=d_model)
        self.temporal_norm = nn.LayerNorm(d_model)
        self.pos_encoding = SinusoidalPositionalEncoding(d_model, max_len=512)

        # Stack of pre-norm Transformer encoder layers
        encoder_layer = nn.TransformerEncoderLayer(
            d_model=d_model,
            nhead=nhead,
            dim_feedforward=dim_feedforward,
            dropout=dropout,
            activation="gelu",
            batch_first=True,
            norm_first=True,
        )
        self.transformer_encoder = nn.TransformerEncoder(
            encoder_layer,
            num_layers=num_layers,
            norm=nn.LayerNorm(d_model),
            enable_nested_tensor=False,
        )

    def forward(self, src_features: torch.Tensor, src_pad_mask: torch.Tensor) -> torch.Tensor:
        """Encode `[B, T, 240]` keypoints + motion velocity into `[B, T, d_model]` contextual states."""
        # Append frame-to-frame velocity (frame[t] - frame[t-1]) so the encoder sees motion direction, not just static pose
        canon_features = canonicalize_landmarks_torch(src_features)
        pad_zero = torch.zeros_like(canon_features[:, :1, :])
        velocity = torch.cat([pad_zero, canon_features[:, 1:, :] - canon_features[:, :-1, :]], dim=1)
        motion_input = torch.cat([canon_features, velocity], dim=-1)

        # Linear projection -> 3-frame depthwise Conv1d (local gesture smoothing) -> positional encoding -> self-attention
        x = self.input_projection(motion_input)
        conv_out = F.gelu(self.temporal_conv(x.transpose(1, 2)).transpose(1, 2))
        x = self.temporal_norm(x + conv_out)
        x = self.pos_encoding(x)
        return self.transformer_encoder(x, src_key_padding_mask=src_pad_mask)


class KeypointSeq2SeqTransformer(nn.Module):
    """Lightweight Encoder-Decoder Transformer (`d_model=128`, 2+2 layers) with optional Visual BoW head."""

    def __init__(
        self,
        vocab_size: int,
        input_dim: int = FEATURE_DIM,
        d_model: int = 128,
        nhead: int = 4,
        num_encoder_layers: int = 2,
        num_decoder_layers: int = 2,
        dim_feedforward: int = 256,
        dropout: float = 0.28,
        pad_id: int = 0,
        bos_id: int = 1,
        eos_id: int = 2,
        use_bow: bool = True,
    ) -> None:
        super().__init__()
        self.vocab_size = vocab_size
        self.d_model = d_model
        self.nhead = nhead
        self.num_encoder_layers = num_encoder_layers
        self.num_decoder_layers = num_decoder_layers
        self.dim_feedforward = dim_feedforward
        self.pad_id = pad_id
        self.bos_id = bos_id
        self.eos_id = eos_id
        self.use_bow = bool(use_bow)

        # Shared spatial-temporal visual encoder
        self.encoder = KeypointTransformerEncoder(
            input_dim=input_dim,
            d_model=d_model,
            nhead=nhead,
            num_layers=num_encoder_layers,
            dim_feedforward=dim_feedforward,
            dropout=dropout,
        )

        # Target word token embedding and positional encoding
        self.target_embedding = nn.Embedding(vocab_size, d_model, padding_idx=pad_id)
        nn.init.normal_(self.target_embedding.weight, mean=0.0, std=0.02)
        with torch.no_grad():
            self.target_embedding.weight[pad_id].zero_()

        self.pos_encoding = SinusoidalPositionalEncoding(d_model, max_len=128)
        self.target_norm = nn.LayerNorm(d_model)
        self.dropout = nn.Dropout(dropout)

        # Autoregressive Transformer decoder stack
        decoder_layer = nn.TransformerDecoderLayer(
            d_model=d_model,
            nhead=nhead,
            dim_feedforward=dim_feedforward,
            dropout=dropout,
            activation="gelu",
            batch_first=True,
            norm_first=True,
        )
        self.decoder = nn.TransformerDecoder(
            decoder_layer,
            num_layers=num_decoder_layers,
            norm=nn.LayerNorm(d_model),
        )
        self.output_projection = nn.Linear(d_model, vocab_size)

        # Optional Visual Bag-of-Words auxiliary head on encoder states (for ablation & vocabulary grounding)
        self.bow_attn = nn.Linear(d_model, 1)
        self.bow_projection = nn.Linear(d_model, vocab_size)

    def pool_encoder_bow_logits(self, memory: torch.Tensor, src_pad_mask: torch.Tensor) -> torch.Tensor:
        """Attention-pool encoder frame states `[B, T, d_model]` into clip-level word logits `[B, vocab_size]`."""
        scores = self.bow_attn(memory).squeeze(-1).masked_fill(src_pad_mask, -1e9)
        weights = torch.softmax(scores, dim=-1).unsqueeze(-1)
        pooled = (memory * weights).sum(dim=1)
        return self.bow_projection(pooled)

    def forward_with_bow(
        self,
        src_features: torch.Tensor,
        src_pad_mask: torch.Tensor,
        tgt_input_ids: torch.Tensor,
    ) -> tuple[torch.Tensor, torch.Tensor | None]:
        """Run teacher-forced encoder-decoder pass and return `(seq_logits, bow_logits_or_None)`."""
        memory = self.encoder(src_features, src_pad_mask)
        bow_logits = self.pool_encoder_bow_logits(memory, src_pad_mask) if self.use_bow else None

        tgt_len = tgt_input_ids.size(1)
        causal_mask = nn.Transformer.generate_square_subsequent_mask(tgt_len, device=tgt_input_ids.device).bool()
        tgt_pad_mask = tgt_input_ids == self.pad_id

        tgt_emb = self.dropout(self.target_norm(self.pos_encoding(self.target_embedding(tgt_input_ids))))
        dec_out = self.decoder(
            tgt=tgt_emb,
            memory=memory,
            tgt_mask=causal_mask,
            tgt_key_padding_mask=tgt_pad_mask,
            memory_key_padding_mask=src_pad_mask,
        )
        return self.output_projection(dec_out), bow_logits

    def forward(
        self,
        src_features: torch.Tensor,
        src_pad_mask: torch.Tensor,
        tgt_input_ids: torch.Tensor,
    ) -> torch.Tensor:
        """Teacher-forced forward pass returning vocabulary logits `[B, L, vocab_size]`."""
        return self.forward_with_bow(src_features, src_pad_mask, tgt_input_ids)[0]

    @torch.no_grad()
    def greedy_decode(
        self,
        src_features: torch.Tensor,
        src_pad_mask: torch.Tensor,
        max_len: int = 12,
    ) -> list[list[int]]:
        """Autoregressively decode English word IDs guided by visual encoder memory."""
        self.eval()
        batch_size = src_features.size(0)
        device = src_features.device

        # Encode visual sequence once before autoregressive token loop
        memory = self.encoder(src_features, src_pad_mask)
        visual_bow_logits = self.pool_encoder_bow_logits(memory, src_pad_mask) if self.use_bow else None

        generated = torch.full((batch_size, 1), fill_value=self.bos_id, dtype=torch.long, device=device)
        finished = torch.zeros(batch_size, dtype=torch.bool, device=device)

        # Generate one word token per step until <eos> or max_len
        for _ in range(max_len - 1):
            tgt_len = generated.size(1)
            causal_mask = nn.Transformer.generate_square_subsequent_mask(tgt_len, device=device).bool()
            tgt_emb = self.target_norm(self.pos_encoding(self.target_embedding(generated)))
            dec_out = self.decoder(
                tgt=tgt_emb,
                memory=memory,
                tgt_mask=causal_mask,
                memory_key_padding_mask=src_pad_mask,
            )
            next_logits = self.output_projection(dec_out[:, -1, :])
            if visual_bow_logits is not None:
                next_logits = next_logits + BOW_FUSION_WEIGHT * visual_bow_logits

            # Mask special tokens (<pad>, <bos>, <unk>) and penalize immediate token repetition
            next_logits[:, self.pad_id] = -1e9
            next_logits[:, self.bos_id] = -1e9
            next_logits[:, 3] = -1e9
            for b_idx in range(batch_size):
                for tok in generated[b_idx, 1:]:
                    tok_id = int(tok.item())
                    if tok_id >= 4:
                        next_logits[b_idx, tok_id] -= 5.0

            next_token = next_logits.argmax(dim=-1, keepdim=True)
            generated = torch.cat([generated, next_token], dim=1)
            finished |= next_token.squeeze(1) == self.eos_id
            if bool(finished.all()):
                break

        return generated.cpu().tolist()


class KeypointPhraseClassifier(nn.Module):
    """Encoder-only Transformer with blended attention/mean pooling and classification head over scoped phrases."""

    def __init__(
        self,
        num_phrases: int,
        input_dim: int = FEATURE_DIM,
        d_model: int = 128,
        nhead: int = 4,
        num_layers: int = 2,
        dim_feedforward: int = 256,
        dropout: float = 0.28,
    ) -> None:
        super().__init__()
        self.num_phrases = num_phrases
        self.d_model = d_model

        # Reuse the exact same 2-layer spatial-temporal Transformer encoder backbone
        self.encoder = KeypointTransformerEncoder(
            input_dim=input_dim,
            d_model=d_model,
            nhead=nhead,
            num_layers=num_layers,
            dim_feedforward=dim_feedforward,
            dropout=dropout,
        )
        # Attention pooling combined with masked mean pooling aggregates the full sign cleanly
        self.attn_pool = nn.Linear(d_model, 1)
        self.classifier = nn.Sequential(
            nn.LayerNorm(d_model),
            nn.Dropout(dropout),
            nn.Linear(d_model, num_phrases),
        )

    def forward(self, src_features: torch.Tensor, src_pad_mask: torch.Tensor) -> torch.Tensor:
        """Return phrase classification logits `[B, num_phrases]`."""
        memory = self.encoder(src_features, src_pad_mask)
        # Attention pooling focuses on peak signing frames; masked mean pooling prevents single-frame collapse
        scores = self.attn_pool(memory).squeeze(-1).masked_fill(src_pad_mask, -1e9)
        weights = torch.softmax(scores, dim=-1).unsqueeze(-1)
        attn_pooled = (memory * weights).sum(dim=1)

        valid_mask = (~src_pad_mask).float().unsqueeze(-1)
        mean_pooled = (memory * valid_mask).sum(dim=1) / valid_mask.sum(dim=1).clamp(min=1.0)
        return self.classifier(0.5 * attn_pooled + 0.5 * mean_pooled)


class KeypointGRUSeq2Seq(nn.Module):
    """Standard GRU Encoder-Decoder Seq2Seq baseline model (`d_model=128`, 2 layers) on the same subset."""

    def __init__(
        self,
        vocab_size: int,
        input_dim: int = FEATURE_DIM,
        d_model: int = 128,
        num_layers: int = 2,
        dropout: float = 0.28,
        pad_id: int = 0,
        bos_id: int = 1,
        eos_id: int = 2,
    ) -> None:
        super().__init__()
        self.vocab_size = vocab_size
        self.d_model = d_model
        self.num_layers = num_layers
        self.pad_id = pad_id
        self.bos_id = bos_id
        self.eos_id = eos_id

        # Project canonicalized 240-D landmarks into the GRU hidden dimension
        self.input_proj = nn.Sequential(
            nn.Linear(input_dim, d_model),
            nn.LayerNorm(d_model),
            nn.Dropout(dropout),
        )
        gru_drop = dropout if num_layers > 1 else 0.0
        self.encoder_gru = nn.GRU(d_model, d_model, num_layers=num_layers, batch_first=True, dropout=gru_drop)
        self.target_embedding = nn.Embedding(vocab_size, d_model, padding_idx=pad_id)
        self.dropout = nn.Dropout(dropout)
        self.decoder_gru = nn.GRU(d_model, d_model, num_layers=num_layers, batch_first=True, dropout=gru_drop)
        self.output_projection = nn.Linear(d_model, vocab_size)

    def _encode(self, src_features: torch.Tensor, src_pad_mask: torch.Tensor) -> torch.Tensor:
        """Encode canonicalized sequences into final GRU hidden state `[L, B, D]`, skipping trailing padding."""
        canon = canonicalize_landmarks_torch(src_features)
        x = self.input_proj(canon)
        # pack_padded_sequence stops the GRU at each clip's real frame length so trailing zeros don't corrupt h_n
        lengths = (~src_pad_mask).sum(dim=1).clamp(min=1).cpu()
        packed = nn.utils.rnn.pack_padded_sequence(x, lengths, batch_first=True, enforce_sorted=False)
        _, h_n = self.encoder_gru(packed)
        return h_n

    def forward(
        self,
        src_features: torch.Tensor,
        src_pad_mask: torch.Tensor,
        tgt_input_ids: torch.Tensor,
    ) -> torch.Tensor:
        """Teacher-forced GRU forward pass returning vocabulary logits `[B, L, vocab_size]`."""
        hidden = self._encode(src_features, src_pad_mask)
        tgt_emb = self.dropout(self.target_embedding(tgt_input_ids))
        dec_out, _ = self.decoder_gru(tgt_emb, hidden)
        return self.output_projection(dec_out)

    @torch.no_grad()
    def greedy_decode(
        self,
        src_features: torch.Tensor,
        src_pad_mask: torch.Tensor,
        max_len: int = 12,
    ) -> list[list[int]]:
        """Autoregressively decode English word IDs from the GRU hidden state."""
        self.eval()
        batch_size = src_features.size(0)
        device = src_features.device
        hidden = self._encode(src_features, src_pad_mask)

        generated = torch.full((batch_size, 1), fill_value=self.bos_id, dtype=torch.long, device=device)
        finished = torch.zeros(batch_size, dtype=torch.bool, device=device)
        step_input = generated

        for _ in range(max_len - 1):
            tgt_emb = self.target_embedding(step_input)
            dec_out, hidden = self.decoder_gru(tgt_emb, hidden)
            next_logits = self.output_projection(dec_out[:, -1, :])
            next_logits[:, self.pad_id] = -1e9
            next_logits[:, self.bos_id] = -1e9
            next_logits[:, 3] = -1e9

            for b_idx in range(batch_size):
                for tok in generated[b_idx, 1:]:
                    tok_id = int(tok.item())
                    if tok_id >= 4:
                        next_logits[b_idx, tok_id] -= 2.5

            next_token = next_logits.argmax(dim=-1, keepdim=True)
            generated = torch.cat([generated, next_token], dim=1)
            step_input = next_token
            finished |= next_token.squeeze(1) == self.eos_id
            if bool(finished.all()):
                break

        return generated.cpu().tolist()
