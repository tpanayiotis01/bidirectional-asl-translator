# AI Implementation & Experiment Log (Master's Thesis)

**Project:** Augmented Reality–Based Bidirectional Sign Language Translation System  
**Scope:** AI side only (dataset scoping, MediaPipe landmark extraction, feature normalization, augmentations, model architecture, training/ablations, evaluation metrics, ONNX export, and reverse-direction sign lexicon).  
**Purpose:** Maintain a dated, chronological engineering record—covering what we started with, what problems appeared, what failed or was rejected, what fixed them, and the exact quantitative outcomes—for the thesis Implementation and Evaluation chapters.

> **Important Note on Evaluation Regimes (Apples-to-Apples Rule):**  
> Metrics across the timeline below belong to **three distinct dataset/evaluation regimes** and must not be mixed directly in thesis tables:
> - **Regime A (`2026-11-01` – `2026-11-06`):** Open-sentence How2Sign subset (`2,505` clips, `2–12` words, `95%` single-occurrence sentences, `404`-token vocab).
> - **Regime B (`2026-11-10` – `2026-11-15`):** Recurring-phrase How2Sign subset (`705` clips, `31` phrases, `454`-token vocab) — later audited and found to have `41` overlapping `VIDEO_ID` sessions between train and test, plus unadjusted `sacrebleu` 4-gram denominators.
> - **Regime C (`2026-11-18` – present — Current Thesis Baseline):** Clean, strictly **`VIDEO_ID`-disjoint** recurring-phrase How2Sign subset (`541` clips, `24` phrases, `0` session overlap), lightweight `d_model=128` models, monotonic length-complete BLEU, and fair **3-seed (`42, 123, 999`)** comparison.

---

## Executive Progression Summary

| Date | Regime / Iteration | Model & Setup | Unseen Test Result | Verdict / Key Outcome |
| :--- | :--- | :--- | :--- | :--- |
| `2026-11-01` | **Regime A — Run 1** | Pure PyTorch Transformer `3+3L, d=256` (`4.22M`), 30 ep | `BLEU-4: 3.62`, `ROUGE-L: 14.04`, `WER: 105.34%` | Mode collapse from Pre-LN $16\times$ embedding scaling bug; overfit after Ep 9 (`val_loss` `5.43 → 5.93`). |
| `2026-11-02` | **Regime A — Run 2** | + Pre-LN fix + Velocity/Conv1d + Visual BoW (`+0.30`), 25 ep | `BLEU-4: 2.65` (vs `2.14` w/o BoW), `ROUGE-L: 15.55`, `Val BoW Top-1: 35.4%` | `val_loss` dropped 32% (`5.43 → 3.69`); more diverse outputs, but live webcam exposed **biometric signer shortcut**. |
| `2026-11-02` | **Regime A — Run 3** | + Signer-invariant canonicalization + heavy webcam augs | `BLEU-4: 1.78`, `ROUGE-L: 14.03`, `WER: 115.26%`, `Fallback Top-1: 29.8%` | Eliminated face/pose shortcut, but **regressed** due to over-aggressive augs & 2D palm scaling; `95%` unique sentences capped learning. |
| `2026-11-10` | **Regime B — v1** | Recurring phrases (`31`, `705` clips), noise cleaning, 3D augs, `20 FPS`, `4.43M`, 30 ep | `BLEU-4: 24.70`, `ROUGE-L: 21.97`, `WER: 89.68%`, `EM: 19.23%` | Major leap via recurring utterances; live spatial bias **hurt** test (`BLEU-4 → 21.46`) so kept test pure neural. |
| `2026-11-14` | **Regime B — GRU Baselines** | (1) `2L GRU d=256` aug+canon vs (2) `1L GRU d=128` raw | (1) `BLEU-4: 28.29, EM: 25.64%` / (2) `BLEU-4: 22.91, EM: 10.26%` | `2L` GRU beat Transformer v1; downgraded to raw `1L` GRU (later flagged by supervisor as unfair comparison). |
| `2026-11-15` | **Regime B — v2** | Full 80-pt mirror fix + `cap=36`, `target=28`, 35 ep | `BLEU-4: 23.49`, `ROUGE-L: 16.67`, `WER: 92.06%`, `EM: 16.67%` | **Regressed** — aggressive capping discarded >50% of `"okay"` (`0/12`) and caused overfitting (`val_loss=1.94`). |
| `2026-11-15` | **Regime B — v3** | No majority cap, gentle `<=2×` oversampling, `0.55` BoW, 25 ep (best Ep 7) | `BLEU-4: 29.54`, `ROUGE-L: 25.75`, `WER: 81.75%`, `EM: 24.36%` | Highest Regime B score (`hi 5/8, okay 8/12`), but `"thank you"`/`"hello"` stayed `0%` (wrist-local erased hand height). |
| `2026-11-15` | **Regime B — v4** | `75/25` local/global blend, `cap=45`, `ep>=12`, 30 ep (best Ep 17) | `BLEU-4: 23.71`, `ROUGE-L: 17.95`, `WER: 97.62%`, `EM: 17.95%` | **Regressed**; overfit (`train 0.76` vs `val 1.84`); triggered full supervisor audit. |
| `2026-11-18` | **Regime C — Oversampling Test** | `d=128, 2+2L` (`901K`), `VIDEO_ID`-disjoint, `30/class` (`720` samples) | `val_loss: 2.2555`, `EM: 14.71%`, `Top-5: 44.12%` | **Failed** — `6×` duplicating small classes caused heavy overfitting and 3× slower CPU training → reverted. |
| `2026-11-18` | **Regime C — Final Best (3 Seeds)** | **`d=128, 2+2L` (`901K`) + BoW, `VIDEO_ID`-disjoint (`541` clips, `24` phrases), gentle `<=2×` balance** | **`EM: 20.10 ± 1.83%`, `Top-5: 51.47 ± 2.08%`, `WER: 93.97%`, `ROUGE-L: 22.62` (best seed `22.06%`)** | **Best rigorous result so far:** zero session leakage, flat `val_loss` plateau (`1.4912 → 1.5039`), beats all 4 baselines/ablations on EM & Top-5, `3.49 MB` ONNX (`100%` parity). |
| `2026-11-28` | **Regime C — Over-Regularized 5-Seed Run** | `d=128`, `454`-tok vocab, `40` ep, `lr=3e-4`, `drop=0.35`, `wd=3e-2`, `+15%` frame drop, `5` seeds | `Proposed EM: 15.59 ± 3.56%`, `val_loss: 1.7457`, `Round-Trip: 33.33%` | **Regressed (Underfit):** Kept `Val <= Train` all 40 ep and fixed true Majority baseline (`16.18%`), but 6 stacked regularizers + `lr=3e-4` starved learning (`-0.59 pp` below Majority). |
| `2026-11-28` | **Regime C — Final Thesis Model (`35`-Tok, 5 Seeds)** | **`d=128, 2+2L` (`739K`) + BoW (`0.25`), clean `35`-tok vocab, `40` ep, `lr=6e-4, drop=0.28, wd=1.5e-2`, `WeightedRandomSampler`, `5` seeds** | **`Top-1: 19.12 ± 2.63%`, `Top-5: 49.71 ± 4.87%`, `Macro-F1: 7.18 ± 1.68%`, `WER: 91.38%`, `ROUGE-L: 21.50` (`best val_loss=1.3183`, `seed=789`: `20.59%` EM); Reverse Round-Trip: `62.50%` (`15/24`)** | **FINAL FROZEN THESIS MODEL:** Eliminated 419 dead ghost tokens (`901K → 739K`, `2.87 MB` ONNX, `100%` parity); Proposed beats Majority (`+2.94 pp`), GRU (`+2.65 pp`), `w/o BoW` (`+2.35 pp`), and Classifier (`+0.88 pp`) on Top-1 & Top-5; Classifier wins Macro-F1 (`9.57%`) & latency (`3.2 ms`); Lexicon round-trip more than doubled (`29.17% → 62.50%`). |

---

## Detailed Chronological Log

### 2026-10-24 to 2026-10-25 — Initial Specification & Scope Constraints
- **Started with:** Master's thesis specification targeting an offline, standard RGB-camera bidirectional ASL research prototype on the **Samsung Galaxy S26 Ultra** (`>= 15 FPS`, MediaPipe landmarks, spatio-temporal deep learning, fixed vocabulary, no premature cloud/LLM).
- **Early draft decisions (later revised):** Initial planning considered WLASL / ASL Citizen (~15–30 isolated signs), 21-point hand landmarks, and Google AI Edge LiteRT (`.tflite`).
- **Scope discipline (`2026-10-25`):** Removed a premature hardcoded 20-sign demo vocabulary from Android so the prototype relies strictly on real trained AI outputs.

---

### 2026-11-01 — Supervisor Alignment, 80-Landmark Holistic Schema & Regime A Extraction
- **Supervisor feedback incorporated:**
  - Confirmed **MediaPipe + Transformer Encoder–Decoder** on **How2Sign** for sentence-level ASL translation.
  - Recommended **MediaPipe Holistic** (hands + body + face) over Hands-only to capture **non-manual markers (NMMs)**.
  - Required **re-extracting MediaPipe landmarks from raw How2Sign RGB clips** (How2Sign provides OpenPose keypoints, creating a train/inference mismatch).
  - Required **scoping How2Sign** (full dataset is ~80h / ~16k open words) with documented criteria, defining BLEU alongside WER, keeping any LLM post-processor optional (risk of fluent hallucinations), and planning a concrete reverse `Text/Speech → Sign` pipeline.
- **Architectural & environment decisions:**
  1. **80-Landmark Filtered MediaPipe Holistic (`240` floats/frame):** `21` Left Hand (`0..20`) + `21` Right Hand (`21..41`) + `11` Upper-Body Pose (`42..52`: 9 pose joints + derived neck & chest anchors) + `27` Facial NMMs (`53..79`: eyebrows, eyes, lips, nose/chin). Chosen over 543-point full Holistic (where 468 cheek vertices add 86% noise/overfitting risk) and 42-point Hands-only. Normalized relative to shoulder midpoint and shoulder width.
  2. **Pure PyTorch instead of Hugging Face `Seq2SeqTrainer`:** `Seq2SeqTrainer` assumes text tokens and hides training mechanics; user requested transparent, defense-explainable PyTorch code in modular Jupyter notebooks (`01`–`03`) with atomic checkpointing and progress bars.
  3. **On-device ONNX Runtime (`onnxruntime-android`)** chosen over LiteRT for 100% offline deployment.
  4. **Python 3.15.1 constraints encountered:** User required Python 3.15.1 (`ai/.venv`), where `torch==2.15.0+cpu` installed (no CUDA wheel for RTX 2060), `onnxruntime` had no `cp315` wheel (used `onnx.reference.ReferenceEvaluator` on PC), and `mediapipe==1.2.0` removed legacy `mp.solutions.holistic` → migrated to **MediaPipe Tasks Vision (`HolisticLandmarker` + `holistic_landmarker.task`)**.
  5. **Removed synthetic fallback & simplified workspace:** User disliked synthetic sample generation and nested `ai/src/` boilerplate → deleted synthetic generators and consolidated code into flat helper files (`helpers.py`, `model_helpers.py`, `export_helpers.py`) alongside the notebooks.
  6. **30.76 GB disk constraint solved:** Implemented **direct `.zip` streaming** so `train_rgb_front_clips.zip` (`30.76 GB`) never had to be extracted on `C:\`.
- **Dataset Scoping v1 (Regime A):**
  - Top `400` frequent words (`404` vocab tokens), `2–12` words, `1.0–8.0s` duration, `>= 90%` vocab coverage → `2,505` scoped clips (`2,196` train / `130` val / `179` test; `1.86h`, avg `~8.2` words).
  - Extracted **`2,493 / 2,505` (`99.52%`)** real clips at `20 FPS` (`2,185` train / `130` val / `178` test) in ~1.5 hours.
- **CPU Speed Bottleneck & Optimization:**
  - Initial `4L/4L, d_model=256, dim_ff=1024, dropout=0.2, max_frames=160` took **`125.78s/epoch`** on CPU (profiling exposed a `7.4×` CPU `Dropout` FFN slowdown).
  - Preloaded all `2,493` `.npz` files into RAM (~75 MB), compacted to **`3L/3L, d_model=256, dim_ff=512, dropout=0.1`** (`4.22M` params), and added `frame_stride=2` (`max_frames=96`, later identified as a bug) → cut epoch time **3.5×** to **`36.38s/epoch`**.

---

### 2026-11-01 — Regime A Run 1: Baseline Transformer & Pre-LN Scaling Bug
- **Started with:** Pure PyTorch `KeypointSeq2SeqTransformer` (`3+3L, d_model=256, 4.22M` params), `30` epochs, `lr=5e-4`, `label_smoothing=0.1` (17m 34s CPU).
- **Results (`178` unseen test clips, best ckpt Ep 8):**
  - `BLEU-1=15.43` | `BLEU-2=4.36` | `BLEU-3=1.86` | **`BLEU-4=3.62`** | `ROUGE-L=14.04` | `WER=105.34%`.
  - Lowest `val_loss=5.4274` at Ep 9 → severe overfitting to `5.9302` by Ep 30 (`train_loss=2.2130`).
  - Shared-encoder fallback classifier (predicting first word) achieved only `10.8%` Val Top-1 / `43.8%` Top-5.
- **Problems diagnosed:**
  1. **Mode collapse:** Almost every test clip output generic templates (`"so we are going to take it"`).
  2. **Pre-LN $16\times$ embedding bug:** Multiplying target embeddings by $\sqrt{d_{\text{model}}}=16$ in a `norm_first=True` decoder with no final `LayerNorm` caused initial logit `std=9.8` and initial loss `29.9` (vs `~6.0`), drowning visual encoder features.
  3. **Poor fallback label:** Predicting the first word mostly trained on filler words (`"so"`, `"the"`).

---

### 2026-11-01 to 2026-11-02 — Regime A Run 2: Motion Velocity, Visual BoW & First ONNX Export
- **Changes made:**
  - Fixed Pre-LN normalization (added final `LayerNorm` on encoder/decoder, removed $\sqrt{d_{\text{model}}}$ scaling, added `target_norm`).
  - Added **frame-to-frame motion velocity** (`[pos, vel]` = `480-D`) + residual depthwise `Conv1d(k=3)` stem.
  - Added **Visual Bag-of-Words (BoW)** auxiliary encoder loss + decoding guidance (`+0.30 * bow_logits`) + repetition penalty (`-2.5`).
  - Changed fallback keyword to the rarest (highest-IDF) content word in the sentence.
- **Bugs caught & fixed:**
  - Composite `val_bleu4 + 0.2*val_bleu1` selected degenerate **Epoch 3** (`"and you are going to do the it a in"`) instead of **Epoch 25** → switched to `val_bleu4` and promoted Epoch 25.
  - Extra 10-epoch single-word fine-tuning overwrote and ruined the jointly-trained BoW head (`3.1%` Top-1) → removed extra loop so fallback reused the BoW head directly (**`35.4%` Val Top-1 / `71.5%` Top-5**).
- **Results (`25` epochs, Ep 25, `178` test clips):**
  - Val loss improved 32% (`5.4274 → 3.6882` at Ep 13; `3.8365` at Ep 25).
  - Test **with BoW:** `BLEU-1=16.30` | **`BLEU-4=2.65`** | `ROUGE-L=15.55` | `WER=110.95%` (vs **without BoW:** `BLEU-4=2.14`, `ROUGE-L=14.76`), generating noticeably more varied sentences.
- **First ONNX Export & Dynamic-Shape Fix (`2026-11-02`):**
  - Initial TorchScript ONNX export crashed on variable clip lengths (`ValueError: cannot reshape array of size 12800 into shape (48,4,64)`) because `nn.MultiheadAttention` baked the dummy length `48`.
  - **Fix:** Implemented dynamic `onnx_mha_forward` (`reshape(1, -1, ...)`) and `torch.cumsum` positional encoding & causal mask → `asl_encoder.onnx` (`6.93 MB`), `asl_decoder_step.onnx` (`9.87 MB`), **`100%` parity (`15/15`, max diff `<= 2.86e-6`)**, plus initial 399-word `sign_lexicon_80.bin` (`8.77 MB`).

---

### 2026-11-02 & 2026-11-06 — Live Webcam Testing, Biometric Shortcut Discovery & Run 3 Regression
- **Problems found on live PC webcam (`2026-11-02`):**
  1. Model kept translating while the user was completely still → added motion-gated signing detection.
  2. Common conversational signs (`"thank you"`, `"i love you"`) were absent from the top-400 How2Sign vocab (`"thank"` = 0 clips; How2Sign is instructional YouTube videos).
  3. **Failed even on `"one two three"`** → ran a **signer-swap ablation** keeping identical hands (`0..41`) from a `"one two three four"` clip while swapping in another actor's face/pose (`42..79`): prediction collapsed to `"and then we are going to do that"`. Proved the model relied on **actor biometrics** (compounded by close-up webcam scale `~1.05×` shoulder width vs studio `0.33×`, and one-handed left-hand signing vs two-handed right-dominant studio clips).
- **Attempted Fix — Regime A Run 3 (`2026-11-02`, Signer-Invariant Canonicalization + Heavy Augmentations):**
  - Added `canonicalize_landmarks_torch` inside encoder/ONNX (wrist-centered/palm-scaled fingers, nose-centered/eye-scaled face, downweighted pose), 29-word BoW stop-word filtering, and aggressive webcam augmentations (`45%` hand drop, `25%` mirror, `65%` `0.75–1.65×` scale / `±0.40` shift, `55%` pose+face drop).
  - **What worked:** Signer-swap test produced 100% identical outputs across different faces/poses.
  - **What DIDN'T work:**
    1. **Test regression (audited `2026-11-06`):** `BLEU-4` fell **`2.65 → 1.78`**, `ROUGE-L` `15.55 → 14.03`, `WER` `110.95% → 115.26%`, Fallback Top-1 `35.4% → 29.8%`, and short-phrase diagnostic dropped to `"one two three four"` `8/18`, `"one two three"` `0/7`. Root causes: over-aggressive augmentations + 2D palm-length (`min=0.08`) explosion under foreshortening.
    2. **Failed finger-counting heuristic (`2026-11-02`):** Boosting number logits by extended finger count caused ASL `"I love you"` (3 fingers) to output `"one two three"` → **deleted immediately**.
- **Webcam UX Fix (`2026-11-06`):** User found auto-recording confusing → rewrote webcam tester with explicit `MANUAL` (`SPACE` start/stop) + `AUTO` toggle and 4-state HUD (`READY` / `RECORDING` / `FINISHING` / `TRANSLATING`).

---

### 2026-11-07 & 2026-11-10 — Data Scarcity Audit, Rejected Kaggle Pivot & Regime B Redesign (v1)
- **Root-cause audit (`2026-11-07`):**
  - Confirmed overfitting after Ep 13 (`val_loss` `3.6882 → 3.8365`).
  - Found **`2,083 / 2,196` (`95%`)** of training sentences appeared only **once** (median word frequency = `1.0`).
  - **Rejected dead-end:** Agent proposed adding Kaggle Google ASL Signs (250 isolated signs) to hit 80%+ isolated accuracy → **user rejected** (project must remain sentence-level on How2Sign without Kaggle).
  - Scanned all `35,263` How2Sign clips → discovered the old `min_words=2` and `min_duration=1.0s` filters had **deleted 100% of short repeated conversational utterances** (`hi`, `hello`, `thank you`, `good`, `okay`, `there we go`, `one two three four`).
- **Major Redesign — Regime B v1 (`2026-11-10`):**
  - **5-Criterion Recurring-Utterance Scoping:** Guaranteed conversational words first in `454`-token vocab (caught & fixed a slice bug that initially dropped `"hello"` and `"thank"`), canonical phrase grouping (`canonicalize_sentence`), `1–10` words, `0.20–8.0s`, `>= 90%` coverage, `min_sentence_repeats = 5`, stratified `80/10/10` split → **`705` clips across `31` phrases** (`549` train / `78` val / `78` test; `688` valid `.npz` extracted).
  - **Noise cleaning & `20 FPS` fix:** Added 5-frame gap interpolation, shoulder-width median stabilization (`>0.15`), 3-frame `[0.25, 0.50, 0.25]` temporal smoothing, idle-frame trimming, and removed the `[::2]` frame-stride bug.
  - **3D Geometric Augmentations & Regularization:** Speed warp (`0.80–1.25×`), 2D rotation (`±15°`), 3D scale (`0.85–1.20×`) + shift (`±0.10`), L/R mirroring, hand drop; `dropout=0.20`, `weight_decay=1e-2`, `12%` target word dropout, balanced oversampling (`841` train samples), `4.43M` params (`d_model=256`, 3+3L), `30` epochs.
  - **Results (Regime B v1, Ep 23, `78` unseen test clips):**
    - **`BLEU-1=24.78`** | **`BLEU-2=28.57`** | `BLEU-3=25.00` | **`BLEU-4=24.70`** | **`ROUGE-L=21.97`** | **`WER=89.68%`** | **`Exact Match=19.23%`** (`val_loss` min `1.5973` at Ep 17).
    - 31-class shared-encoder classifier got `17.95%` Top-1 / `58.97%` Top-5 (`Macro F1=0.118`).
    - Exported ONNX (`7.00 MB` + `9.97 MB`, `100%` parity) + 430-word `sign_lexicon_80.bin` (`9.45 MB`); created `04_live_laptop_tester.ipynb`.
- **Failed Test-Time Spatial Bias Experiment (`2026-11-10`):**
  - Live webcam still mispredicted `"hello"` as `"good"` (despite `"hello"` appearing in Top-3 BoW) and over-triggered `"one two three four"`.
  - Testing face-hand spatial logit bias + prior debiasing on the 78 test clips **hurt every metric** (`BLEU-4: 24.70 → 21.46`, `Exact Match: 19.23% → 15.38%`, `WER: 89.68% → 95.24%`). Kept test evaluation 100% pure neural, while temporarily placing spatial biases in the live webcam/Android wrapper (which later caused major regressions on phone).

---

### 2026-11-14 — Supervisor Email 2, GRU Baselines & Phone Inference Debugging
- **Supervisor directives:** Clarified `80%` accuracy does not apply to sentence-level translation; requested a **same-subset GRU/LSTM baseline** (no direct comparison to full-dataset Tarrés et al.); removed the isolated classifier; required checking zero sample overlap.
- **Data leakage check:** Verified `0` `clip_id` overlap, **but raw output exposed `41` overlapping source `video_id`s** between train and test (fixed later on Nov 18).
- **GRU Baseline Surprise:**
  - **Attempt 1 (`2L GRU, d=256`, same canonicalization + augmentations, 20 ep):** **Outperformed Transformer v1** on unseen test (`78` clips) — **`BLEU-4=28.29`**, `ROUGE-L=26.50`, `WER=89.68%`, **`Exact Match=25.64%`** (vs Transformer `24.70` / `21.97` / `89.68%` / `19.23%`).
  - **Attempt 2 (Downgraded `1L Vanilla GRU, d=128`, raw landmarks, no augmentations, 15 ep):** `BLEU-1=13.86`, **`BLEU-4=22.91`**, `ROUGE-L=10.26`, `WER=100.00%`, **`Exact Match=10.26%`** (collapsed mostly to `"okay"` / `"there we go"`). *(Later flagged by supervisor on Nov 18 as an unfair comparison.)*
- **Physical Phone Testing (Galaxy S26 Ultra) — 4 Root Bugs Exposed:**
  - Live Android tracking ran at **`~16–21 FPS`** (`>= 15 FPS` target) with **`25–42 ms`** native C++ ONNX decode (`< 300 ms` target).
  - **Bug 1 — Portrait `3:4` vs. How2Sign `16:9` Aspect-Ratio Distortion (`~2.37×` Y compression):** Compressed chest-level hands up near the eyebrows, causing `"1–4"` to decode as `"hi"`/`"hello"`.
  - **Bug 2 — Heuristics Overwrote Correct Neural Predictions:** Logcat proved raw ONNX BoW already ranked `"good"`, `"there we go"`, and `"1–4"` #1 before spatial/finger rules overwrote them. Fixing `"thank you"` broke `"good"`, and finger-counting missed ASL `"3"` (thumb ignored). User explicitly rejected per-sign hacks.
  - **Bug 3 — Half-Mirroring Bug (Python training & Kotlin):** `mirrorHands` / `augment_landmarks_3d` swapped hands (`0..41`) without flipping `x` or swapping pose/face (`42..79`), detaching hands from arms. Fixed to full 80-landmark bilateral mirroring (`mirror_holistic_80`).
  - **Bug 4 — Squashing Long Clips to `16` Frames:** ONNX ablation proved resampling 59-frame `"one two three four"` clips to `16f` destroyed their logits (`max_raw=5.49` → `max_16=1.27`).

---

### 2026-11-15 — Regime B Retrains (v2, v3, v4) & Rule 20
- **Rejected Classifier Pivot:** Agent proposed switching to a 17-class phrase classifier; user rejected changing the thesis concept → stayed on Encoder–Decoder Seq2Seq, stripped all Kotlin sign-specific heuristics, and fixed full 80-landmark mirroring.
- **Run v2 (`cap=36`, `target=28`, `907` bal train, 35 ep):**
  - **Regressed:** `BLEU-1=20.91`, `BLEU-4=23.49`, `ROUGE-L=16.67`, `WER=92.06%`, `Exact Match=16.67%`; `val_loss` overfit to `1.940` (Ep 35). Capping majority classes at `36` discarded >50% of `"okay"` clips and crashed `"okay"` from `7/12 → 0/12`.
- **Run v3 (No cap, gentle `<=2×` oversampling, `661` bal train, `0.55` BoW, 25 ep, best Ep 7):**
  - **Strongest Regime B test score:** **`BLEU-1=29.90`**, **`BLEU-4=29.54`**, **`ROUGE-L=25.75`**, **`WER=81.75%`**, **`Exact Match=24.36%`** (`hi 5/8`, `okay 8/12`, `good 3/10`).
  - **Problem remaining:** `"thank you"` (`0/3`) and `"hello"` (`0/2`) still scored **`0%`** on both test and phone because pure wrist-local hand canonicalization erased vertical hand-to-face height (chin vs. forehead vs. chest) and early stopping at Ep 7 undertrained minority greetings.
  - **Workflow Rule 20 added (`AGENTS.md`):** User runs all notebooks/training scripts manually unless explicitly instructed otherwise.
- **Run v4 (User-run NB02/03, `75%` local + `25%` global blend, `cap=45`, `ep>=12`, 30 ep, best Ep 17):**
  - **Regressed:** `BLEU-1=18.64`, `BLEU-4=23.71`, `ROUGE-L=17.95`, `WER=97.62%`, `Exact Match=17.95%`; `train_loss=0.7594` vs `val_loss` min `1.6797` (Ep 14) rising to `1.8444` (Ep 30). `"thank you"` and `"hello"` stayed `0%`.
  - Also removed over-defensive Kotlin `calibrateBrowVerticalScale` & `computeHandCenterFallback` that distorted `"thank you"` geometry, and (`2026-11-17`) caught that Notebook 03's reported `144.0 FPS` / `450.6 FPS` only timed PC ONNX decoding over pre-extracted `.npz` clips, excluding MediaPipe.

---

### 2026-11-18 — Supervisor Rigor Audit & Clean Regime C Rebuild (Best Rigorous Results So Far)
- **Forensic audit triggered by supervisor review exposed 7 flaws in Regime B:**
  1. **Session/Signer Leakage:** Random stratification by `SENTENCE_NAME` leaked **`41` `VIDEO_ID`s** between train & test, **`40`** train & val, **`15`** val & test.
  2. **Ascending BLEU Bug:** `sacrebleu` excluded 1–3 word predictions from the 4-gram denominator; a single 4-word hit (`1/2 = 50%`) inflated `BLEU-4=23.71 > BLEU-1=18.64`.
  3. **Majority-Class Reality Check:** `"okay"` alone was `15.38%` (`12/78`) of test clips — Run v4 (`17.95%`) beat majority class by just 2 clips.
  4. **Overfitting & Oversized Model:** `4.43M` params on `549` clips clearly overfit (`train 0.76` vs `val 1.84`); saving Ep 17 over Ep 14 violated single-criterion early stopping.
  5. **Unfair GRU Comparison & Missing Ablations:** GRU had fewer epochs and no augmentations; needed Majority-Class, Encoder-Only Classifier, BoW Ablation, and multi-seed `mean ± std`.
  6. **Stale Lexicon & Hardcoded Rewrites:** `2,651` leftover `.npz` files in `landmarks/train/` produced an unaligned 430-word lexicon via invalid uniform sentence slicing; hardcoded `canonicalize_sentence` rewrites collapsed `"hello thank you"` → `["hello"]`.
  7. **Missing Clips & Speed Clarity:** `17` scoped clips were missing from `.zip`; PC ONNX FPS was conflated with live MediaPipe FPS.
- **Complete Clean AI Rebuild (Regime C):**
  - Wiped all stale checkpoints, `.npz` files, and exports; deleted **all** hardcoded word lists and `canonicalize_sentence` rewrites.
  - **Strict `VIDEO_ID`-Disjoint Scoping (Notebook 01):** Pre-filtered against `.zip` namelists (`0` missing), `1–4` words, `min_sentence_repeats=6`, `min_unique_videos=3`, strict **`VIDEO_ID`-disjoint 80/10/10 split** (`train&val=0`, `train&test=0`, `val&test=0`) → **`24` recurring phrases, `541 / 541` clips extracted** (`408` train / `65` val / `68` test; `260` / `30` / `24` unique videos; `454`-token vocab; `67.02h` raw realigned How2Sign total).
  - **Lightweight Architecture (`4.9×` smaller):** `d_model=128`, `nhead=4`, `2+2` layers, `dim_ff=256`, `dropout=0.25` (**`901,261` params**, `3.49 MB` ONNX vs `16.97 MB`), saving `best_model.pt` strictly on **lowest `val_loss`**.
  - **Bugs fixed & failed experiment during Nov 18 runs:**
    1. Fixed `importlib.reload` breaking `isinstance` in Step 5 and implemented length-complete corpus BLEU (`max(1, len(p.split()) - n + 1)`) so `BLEU-1 >= BLEU-2 >= BLEU-4` holds monotonically.
    2. **Failed Equal-Oversampling Experiment (`30/class = 720` samples, `bs=16, lr=1e-3, <eos>=0.25`):** `6×` duplication of 5-clip classes degraded `val_loss` from **`1.4912 → 2.2555`**, dropped Test Exact Match **`17.65% → 14.71%`** and Top-5 **`52.94% → 44.12%`**, and slowed CPU 3× → **reverted** to gentle `<= 2×` oversampling (`459` balanced train samples, `bs=32, lr=8e-4`, `25` epochs).
- **Final Verified Results (Regime C — Strictly Unseen `VIDEO_ID` Sessions, `68` Test Clips, 3 Seeds `[42, 123, 999]`):**
  - **Stable Convergence (`seed=42`):** `train_loss` `4.1697 → 1.3108`; `val_loss` dropped to **`1.4912` (Epoch 14)** and stayed flat at **`1.5039` (Epoch 25, `+0.013` delta)** — eliminating the Regime B overfitting gap.

| Model (Identical 25-Ep, 3-Seed Conditions) | Params | Exact Match (%) | Top-5 Acc (%) | Macro-P (%) | Macro-R (%) | Macro-F1 (%) | WER (%) $\downarrow$ | BLEU-1 | BLEU-2 | BLEU-4 | ROUGE-L |
| :--- | ---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| 1. Majority Class Baseline | `0` | `5.88 ± 0.00` | `5.88 ± 0.00` | `0.25 ± 0.00` | `4.17 ± 0.00` | `0.46 ± 0.00` | `96.55 ± 0.00` | `2.90 ± 0.00` | `0.00 ± 0.00` | `0.00 ± 0.00` | `5.88 ± 0.00` |
| 2. GRU Seq2Seq (`d=128, 2L`) | `544,070` | `10.29 ± 3.18` | `26.96 ± 1.39` | `3.41 ± 3.18` | `6.88 ± 4.54` | `3.83 ± 3.01` | `132.47 ± 27.64` | `18.47 ± 5.11` | `17.02 ± 4.70` | `13.37 ± 3.07` | `12.93 ± 2.60` |
| 3. Encoder-Only Classifier (`d=128, 2L`) | `331,289` | `15.20 ± 1.83` | `45.59 ± 4.33` | `11.49 ± 1.73` | `8.95 ± 0.62` | `8.71 ± 0.87` | `101.73 ± 4.87` | `15.15 ± 1.81` | `9.52 ± 0.89` | `4.89 ± 0.24` | `16.44 ± 2.42` |
| 4. Transformer w/o BoW (`d=128, 2+2L`) | `901,261`* | `18.14 ± 0.69` | `49.51 ± 0.69` | `10.28 ± 0.37` | `11.37 ± 0.56` | **`9.33 ± 0.48`** | **`91.09 ± 9.37`** | `26.50 ± 3.74` | `20.03 ± 3.19` | `0.00 ± 0.00` | **`24.51 ± 1.65`** |
| **5. Proposed Transformer + BoW (`d=128, 2+2L`)** | `901,261` | **`20.10 ± 1.83`** | **`51.47 ± 2.08`** | `8.47 ± 1.45` | `10.92 ± 0.72` | `8.23 ± 1.09` | `93.97 ± 4.87` | `21.18 ± 2.49` | `13.95 ± 3.77` | `5.57 ± 3.98` | `22.62 ± 2.73` |

*\*Model 4 has `842,566` active params (the `58,695`-param BoW head is bypassed when `use_bow=False`). Individual Proposed Transformer seeds: `42 → 17.65% EM / 52.94% Top-5`, `123 → 20.59% / 52.94%`, `999 → 22.06% / 48.53%`.*

- **ONNX Export, Separated 2-Stage Timing & Aligned Reverse Lexicon (Notebook 03):**
  - **ONNX Footprint & Parity:** `asl_encoder.onnx` (`1.51 MB`) + `asl_decoder_step.onnx` (`1.98 MB`) = **`3.49 MB` total**, **`100.0%` PyTorch parity** (max diff `<= 3.0e-6`).
  - **Separated Timing (Laptop CPU, 10 clips):**
    - Stage 1 MediaPipe Holistic (`IMAGE` mode on `1280×720` HD): **`89.25 ms/frame` → `11.2 FPS`** (vs phone `LIVE_STREAM` tracking **`16–21 FPS`**, meeting `>= 15 FPS`).
    - Stage 2 Post-signing ONNX decode (`ReferenceEvaluator`): **`97.24 ms` encoder + `2.5 × 14.42 ms` decoder = `133.36 ms/clip`** (`< 300 ms`; native C++ Android `onnxruntime` runs in `25–42 ms`).
  - **Aligned Reverse Lexicon (`sign_lexicon_80.bin`):** **`29` entries** (`14` isolated words + `10` whole phrases + `5` short 2-word splits, **`0.64 MB`**, zero long-sentence slicing). Objective 7 evaluation across all 24 phrases: **`100.0%` phrase coverage (24/24)**, **`100.0%` valid hand frames**, `1.20s` mean duration, **`29.17%` (7/24) ONNX round-trip exact match**.

---

### 2026-11-21 — Second Supervisor Review, AI Freeze & Open Sign-Lexicon Clip Quality Finding
- **Supervisor review of Regime C curves:** Questioned why `val_loss` was below `train_loss` in Epochs 1–14, whether training could converge later than Epoch 14, and whether Encoder-Only would reduce overfitting.
  - Explained textbook dropout/augmentation behavior (`val_loss` plateau `+0.013` confirms minimal overfitting) and verified Encoder–Decoder + BoW outperforms Encoder-Only across 3 seeds (`+4.9%` Top-1, `+5.9%` Top-5) while preserving sequence decoding.
- **Decision:** User froze the AI side (`2026-11-21`) to complete Android bidirectional integration (`SignLexiconEngine.kt`, `SpeechRecognizer`, UI polish).
- **Open AI Issue Discovered During Phone `Text → Sign` Testing:**
  - User noticed `"hello"`, `"hi"`, and `"no"` animations looked off on Android.
  - Forensic inspection of `sign_lexicon_80.bin` & `train_scoped.csv` revealed `build_sign_lexicon_80()` scored clips only by hand visibility without duration filtering or active-motion trimming, selecting extreme durations:
    - `"hello"` (`-fSI2e1pqkY_0-5-rgb_front`): **`7.84s`** long (8 seconds compressed into 24 frames dilutes the greeting).
    - `"hi"` (`-_6Fmz29bhU_0-1-rgb_front`): **`0.32s`** (~7 frames, cut off mid-raise).
    - `"no"` (`1F1WadkaAcI_14-5-rgb_front`): **`0.23s`** (~5 frames).
  - **Status:** Deferred per user's AI freeze. Fix requires only a `0.5s–2.5s` duration + active-motion filter in `export_helpers.py` and re-running Notebook 03 (~30s, zero model retraining).

---

### 2026-11-28 — Supervisor Point 4 Clarification, 40-Epoch Regularized Schedule & Model-Guided Sign Lexicon
- **Trigger / Problems Addressed:**
  1. **Supervisor Email (Point 4 clarification):** Requested reporting `Majority-class baseline`, `GRU seq2seq`, `Transformer encoder-decoder`, and `Transformer encoder + classifier` under 100% uniform training conditions across **3–5 random seeds (`mean ± std`)** with `Top-1 | Top-5 | Macro-F1 | Parameters | Latency` and **absolute percentage-point gaps** (keeping our better-performing `Encoder-Decoder` model for deployment).
  2. **Professor Curve Feedback (`Val Loss <= Train Loss` & later best epoch):** In the Nov 18 run (`25` epochs, `lr=8e-4`, static `2×` duplication), `Val Loss` stayed below `Train Loss` through Epoch `14`, then `Train Loss` dropped below `Val Loss` (`1.31` vs `1.50`) as the model memorized duplicated training clips.
  3. **GRU Fairness & Benchmark Speed:** `KeypointGRUSeq2Seq._encode` lacked `canonicalize_landmarks_torch` and `pack_padded_sequence` (reading trailing `<pad>` zeros), and `_train_single_model_for_seed` ran full autoregressive decoding on every validation epoch (~32 min for 3 seeds).
  4. **Sign Lexicon Tie-Breaking Bug (`export_helpers.py`):** Multiple training clips tied at `hand_visibility == 1.00`, causing `build_sign_lexicon_80()` to select the alphabetically first `.npz` file (e.g., `8`-frame `0.40s` `"one two three"`, `-fSI2e1pqkY` `"hello"`, motionless `"no"`), yielding only `29.17%` (`7/24`) ONNX round-trip accuracy.
- **Changes Made (`model_helpers.py`, `export_helpers.py`, Notebooks `02`–`03`):**
  1. **2026 Scratch-Transformer Schedule & Regularization:** Switched to **`40` epochs**, peak **`lr=3e-4`**, **`10%` (`4`-epoch) linear warmup + cosine decay**, **`weight_decay=3e-2`**, **`dropout=0.35`**, **`15%` training-only temporal frame masking**, and per-epoch **`WeightedRandomSampler`** (`1 / sqrt(class_count)`) replacing fixed duplicate lists in `How2SignLandmarkDataset`.
  2. **Shared-Encoder Classifier, Packed GRU & Code Deduplication:** Blended masked attentive + mean pooling (`0.5 * attn + 0.5 * mean`, zero extra params, `331,289` total) in `KeypointPhraseClassifier`, unified both Step 4 training loops into a single `train_with_checkpoints()` + side-by-side `plot_variant_loss_comparison()`, removed duplicated helper blocks across `model_helpers.py` and `export_helpers.py`, and updated `KeypointGRUSeq2Seq._encode()` to use `canonicalize_landmarks_torch` + `pack_padded_sequence`.
  3. **Fast 5-Seed Benchmark (`42, 123, 456, 789, 999`) + Latency:** Added `_compute_val_loss_only()` (~4× faster CPU benchmark) and `_measure_single_clip_latency_ms()` (`batch_size=1`), outputting the exact supervisor table (`supervisor_comparison_table.csv`) and absolute percentage-point differences.
  4. **Model-Guided Non-Hardcoded Sign Lexicon (`build_sign_lexicon_80`) & Zip-Free Safety:** Ranked candidate clips using trained-model sequence probability $\times$ hand visibility $\times$ length/motion factor (zero hardcoding, preserving all `29` entries), and made `benchmark_onnx_and_mediapipe()` work cleanly even if all raw `.zip` video archives are deleted (`ai/data/processed/landmarks/` holds all `541` extracted `.npz` clips).
- **Measured 5-Seed Results (`42, 123, 456, 789, 999`, `68` Unseen `VIDEO_ID`-Disjoint Test Clips):**
  - **Loss Curves (`seed=42`):** Proposed Encoder-Decoder kept `Val Loss <= Train Loss` through all 40 epochs (**best Ep 37/40, `val_loss=1.7457` vs `train_loss=1.8075`, `+0.002` plateau**); Encoder + Classifier peaked at **Ep 27/40** (`val_loss=2.3413` vs `train_loss=1.8427`).
  - **Honest Majority-Class Fix Discovered:** Removing static duplication from `train_dataset.samples` revealed the true most frequent training phrase (`"okay"`), fixing the Majority-Class Baseline from `5.88%` (Nov 18 oversampling artifact) to **`16.18%` (`11/68` test clips)**.

| Model (Identical 40-Ep, 5-Seed Conditions) | Params | Latency (CPU) | Top-1 Acc (%) | Top-5 Acc (%) | Macro-F1 (%) | WER (%) $\downarrow$ | BLEU-1 | BLEU-2 | BLEU-4 | ROUGE-L |
| :--- | ---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| Majority-class baseline | `-` | `-` | `16.18 ± 0.00` | `16.18 ± 0.00` | `1.16 ± 0.00` | `90.52 ± 0.00` | `7.99 ± 0.00` | `0.00 ± 0.00` | `0.00 ± 0.00` | `16.18 ± 0.00` |
| GRU seq2seq (`d=128, 2L`) | `544,070` | `5.3 ms` | `16.77 ± 1.18` | `30.59 ± 5.13` | `1.49 ± 0.66` | `90.17 ± 0.69` | `8.28 ± 0.58` | `0.00 ± 0.00` | `0.00 ± 0.00` | `16.77 ± 1.18` |
| Transformer encoder + classifier (`d=128, 2L`) | `331,289` | **`3.0 ms`** | `16.18 ± 2.63` | `46.18 ± 2.73` | **`7.48 ± 3.25`** | `93.45 ± 5.55` | `14.96 ± 4.67` | `9.59 ± 4.45` | `4.55 ± 3.04` | `16.68 ± 2.70` |
| Transformer encoder-decoder w/o BoW (Ablation) | `901,261`* | `8.7 ms` | **`17.06 ± 2.20`** | **`51.47 ± 2.94`** | `5.53 ± 1.44` | **`86.03 ± 2.96`** | `19.36 ± 3.85` | **`10.97 ± 3.21`** | `0.00 ± 0.00` | **`21.55 ± 2.30`** |
| Transformer encoder-decoder (Proposed + BoW) | `901,261` | `9.1 ms` | `15.59 ± 3.56` | `50.00 ± 2.08` | `4.68 ± 1.32` | `91.55 ± 3.67` | **`19.73 ± 3.30`** | `9.79 ± 1.82` | `0.00 ± 0.00` | `20.89 ± 3.49` |

- **Diagnosis — Why Accuracy Regressed (Over-Regularization / Underfitting):**
  - Stacking `lr=3e-4` + `dropout=0.35` + `weight_decay=3e-2` + `15%` temporal frame masking + `12%` token dropout + `7` geometric augs + `0.05` label smoothing starved optimization (`val_loss` worsened `1.4912 → 1.7457`).
  - GRU hit `Best Epoch = 40` on all 5 seeds and collapsed to `"okay"` on 4/5 seeds (`Macro-F1 = 1.49%`); Proposed Encoder-Decoder dropped **`-4.51 pp`** (`20.10% → 15.59%`, `-0.59 pp` below Majority), and `seed=42` (`10.29%`) truncated `"one two three four"` → `"one two go"`.
  - Meanwhile, **Notebook 03 improved clearly:** ONNX parity stayed `100.0%` (`3.49 MB`, `24.43 ms` clip decode, `29.78 FPS` MediaPipe on laptop), and model-guided `sign_lexicon_80.bin` raised ONNX round-trip accuracy **`29.17% → 33.33%`** (`8/24`) while fixing `"hello"` (`7.84s → 0.68s`) and `"one two three"` (`0.40s → 1.04s`).
- **Next Action (Applied `2026-11-28`, Ready for User Manual Re-Run of Notebooks `02` & `03`):**
  1. **Eliminated 419 Dead Vocabulary Ghost Tokens (`454 → 35` tokens):** Audited `vocab.json` and found `419 / 454` (`92.3%`) tokens never appeared once in `train`/`val`/`test`, wasting `161K+` parameters and diluting `label_smoothing=0.05` and Visual BoW `BCEWithLogitsLoss`. Rebuilt `vocab.json` strictly from `train_scoped.csv` (`31` real words + `4` special tokens = `35` tokens, zero test leakage) and updated `load_and_scope_how2sign()` in `helpers.py`.
  2. **Sweet-Spot Hyperparameter Retune & Calibrated BoW Fusion:** Set `lr=6e-4`, `dropout=0.28`, `weight_decay=1.5e-2`, removed the `15%` temporal frame drop that truncated 4-word signs, calibrated `BOW_FUSION_WEIGHT=0.25` (`0.35 * bow_loss`, `pos_weight=5.0`) identically across Python/ONNX and Android `OnnxSignTranslator.kt`, and promoted the strictly lowest-`val_loss` Proposed seed across the 5 runs to `best_model.pt` (zero test leakage).
  3. **User-Approved Code Cleanup:** Removed ~408 lines of PC OpenCV webcam/player UI from `export_helpers.py` + deleted `04_live_laptop_tester.ipynb`, removed crash-resume checkpoint clutter (`last_checkpoint.pt`, `multiseed_benchmark_cache.pt`), and kept secondary `BLEU` & `ROUGE-L` metrics per supervisor guidance.

- **Final Verified 5-Seed Results — Clean `35`-Token Scoped Vocab & Sweet-Spot Schedule (`42, 123, 456, 789, 999`, `68` Unseen `VIDEO_ID`-Disjoint Test Clips):**
  - **Convergence (`seed=42`):** Proposed Encoder-Decoder achieved an all-time-low `val_loss = 1.3582` at **Epoch 26/40** (flat `+0.062` plateau to `1.4200` at Ep 40); across the 5 seeds, `seed=789` achieved the strictly lowest validation loss (**`val_loss = 1.3183`, Epoch 24**, `20.59%` Test Top-1, `8.94%` Macro-F1) and was automatically promoted to `best_model.pt` for ONNX export (zero test leakage).

| Model (Identical 40-Ep, 5-Seed, `35`-Tok Conditions) | Params | Latency (CPU) | Top-1 Acc (%) | Top-5 Acc (%) | Macro-F1 (%) | WER (%) $\downarrow$ | BLEU-1 | BLEU-2 | BLEU-4 | ROUGE-L |
| :--- | ---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| Majority-class baseline | `-` | `-` | `16.18 ± 0.00` | `16.18 ± 0.00` | `1.16 ± 0.00` | `90.52 ± 0.00` | `7.99 ± 0.00` | `0.00 ± 0.00` | `0.00 ± 0.00` | `16.18 ± 0.00` |
| GRU seq2seq (`d=128, 2L`) | `436,387` | `5.6 ms` | `16.47 ± 2.53` | `37.94 ± 2.17` | `5.64 ± 2.65` | `97.76 ± 3.60` | `14.60 ± 2.15` | `7.89 ± 2.14` | `0.00 ± 0.00` | `18.64 ± 1.84` |
| Transformer encoder + classifier (`d=128, 2L`) | `331,289` | **`3.2 ms`** | `18.24 ± 4.61` | `49.12 ± 4.97` | **`9.57 ± 3.62`** | `94.31 ± 10.12` | `18.68 ± 6.71` | **`12.70 ± 5.63`** | **`4.70 ± 4.69`** | `19.34 ± 5.02` |
| Transformer encoder-decoder w/o BoW (Ablation) | `739,527`* | `10.1 ms` | `16.77 ± 2.73` | `47.94 ± 3.43` | `6.58 ± 1.40` | `95.17 ± 3.11` | `19.20 ± 1.20` | `11.39 ± 1.23` | `0.00 ± 0.00` | `19.99 ± 2.23` |
| **Transformer encoder-decoder (Proposed + BoW)** | `739,527` | `10.3 ms` | **`19.12 ± 2.63`** | **`49.71 ± 4.87`** | `7.18 ± 1.68` | **`91.38 ± 7.17`** | **`19.35 ± 1.50`** | `11.26 ± 1.37` | `0.00 ± 0.00` | **`21.50 ± 2.38`** |

  - **Absolute Top-1 Accuracy Gaps (5-Seed Mean, `68` Unseen Test Clips):**
    - Proposed vs. Majority-class baseline: **`+2.94 pp`** Top-1 (`+33.53 pp` Top-5, `+6.02 pp` Macro-F1).
    - Proposed vs. GRU seq2seq: **`+2.65 pp`** Top-1 (`+11.77 pp` Top-5, `+1.54 pp` Macro-F1).
    - Proposed vs. Transformer encoder + classifier: **`+0.88 pp`** Top-1 (`+0.59 pp` Top-5, lower variance `±2.63` vs `±4.61`); Classifier wins **Macro-F1 (`+2.39 pp`)**, parameter count (`331K`), and CPU latency (`3.2 ms`).
    - Proposed (`+BoW`) vs. Transformer `w/o BoW`: **`+2.35 pp`** Top-1 (`+1.77 pp` Top-5, `+0.60 pp` Macro-F1, `-3.79 pp` WER, `+1.51` ROUGE-L) — confirming Visual BoW's benefit once ghost tokens are removed.
  - **Final ONNX Export & Reverse Sign Lexicon (Notebook `03`):**
    - **ONNX Footprint & Parity:** `asl_encoder.onnx` (`1.30 MB`) + `asl_decoder_step.onnx` (`1.57 MB`) = **`2.87 MB` total** (down from `3.49 MB`), **`100.0%` PyTorch parity** (max diff `<= 3e-6`), auto-synced to `android/app/src/main/assets/`.
    - **Laptop Reference Timing (`10` clips):** Stage 1 MediaPipe Holistic **`38.24 ms/frame` → `26.15 FPS`**; Stage 2 ONNX decode **`12.87 ms` encoder + `2.4 × 5.60 ms` decoder = `26.37 ms/clip`** (`< 300 ms`).
    - **Reverse Direction Evaluation (`sign_lexicon_80.bin`, `29` entries, `0.64 MB`):** **`100.0%` phrase coverage (`24/24`)**, **`99.83%` valid hand frames**, `1.20s` mean duration, **`62.50%` (`15/24`) ONNX round-trip exact match** (more than **2×** Nov 18's `29.17%`).

---

## Real-Device (Galaxy S26 Ultra) vs. Laptop AI Benchmark Tracker

Use this table to keep **PC CPU reference benchmarks** and **real smartphone on-device tests** strictly separated and comparable for Phase 6–7 of the thesis.

### A. Inference Latency & Frame Rate Comparison
| Date | Regime / Model | Environment | Stage 1: MediaPipe Holistic (`ms/frame` / `FPS`) | Stage 2: ONNX Translation (`ms/clip`) | Notes |
| :--- | :--- | :--- | :---: | :---: | :--- |
| `2026-11-18` | **Regime C (`d=128`, `3.49 MB` ONNX)** | Laptop CPU (`IMAGE` mode HD + Python `ReferenceEvaluator`) | `89.25 ms` / `11.2 FPS` | `133.36 ms` (`97.24` enc + `2.5 × 14.42` dec) | 10 unseen test clips; `IMAGE` mode re-detects from scratch on `1280×720` HD. |
| `2026-11-14` – `2026-11-15` | Regime B (`d=256`, `16.97 MB` ONNX) | Phone (`LIVE_STREAM` + C++ `onnxruntime-android`) | `~48–62 ms` / `16–21 FPS` | `25–42 ms` (range `14–69 ms`) | Measured from device `ASL_TRANSLATOR` logcats prior to Regime C rebuild. |
| `2026-11-28` | **Regime C Final (`d=128`, `35`-tok, `2.87 MB` ONNX)** | Laptop CPU (`IMAGE` mode + Python `ReferenceEvaluator`) | `38.24 ms` / `26.15 FPS` | `26.37 ms` (`12.87` enc + `2.4 × 5.60` dec) | `10` unseen test clips; `100.0%` PyTorch parity; `62.50%` reverse round-trip match (`15/24`). |
| *Pending (Phase 6)* | **Regime C Final (`d=128`, `35`-tok, `2.87 MB` ONNX)** | **Galaxy S26 Ultra** (`LIVE_STREAM` + C++ `onnxruntime-android`) | *TBD* | *TBD* | Log measured FPS & `ms` from `tag:ASL_TRANSLATOR` once Phase 6 phone testing starts. |

### B. Live Environmental & User Variability Evaluation Log (Phase 6–7)
| Date | Regime | Condition (Lighting / Background / Camera / Signer) | Phrases Tested | Live Exact Hits | Avg ONNX Latency (`ms`) | Live Tracking (`FPS`) | Key Failure Modes / Observations |
| :--- | :--- | :--- | :---: | :---: | :---: | :---: | :--- |
| *Pending* | Regime C | *e.g., Bright indoor / plain wall / front cam / Signer 1* | — | — | — | — | *Record Phase 6 evaluation sessions here.* |

---

## Open AI Backlog
1. **AI Frozen for Thesis Defense — Rebuild Android App & Start Phase 6 On-Device Testing:** Install the updated Android APK (now bundled with the `2.87 MB` `35`-token ONNX models, `0.25f` BoW sync, and `62.50%` round-trip `sign_lexicon_80.bin`) on the Galaxy S26 Ultra and log real-device FPS, ONNX latency (`ms`), and lighting/background/unseen-signer accuracy in the tracker table above.
