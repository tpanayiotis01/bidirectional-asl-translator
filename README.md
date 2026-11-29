# Augmented Reality–Based Bidirectional Sign Language Translation System

Master's thesis research prototype targeting bidirectional communication between deaf/hard-of-hearing and hearing individuals in American Sign Language (ASL) using a standard smartphone RGB camera and an Augmented Reality (AR) heads-up display (HUD) interface on the Samsung Galaxy S26 Ultra.

## Current Project Status

**Milestone:** Phase 5 — On-Device Bidirectional Integration (`Sign → Text` & `Text/Speech → Sign`) (Completed)

- **Implemented:**
  - **Phase 1 (Foundation):** Monorepo structure (`android/`, `ai/`), private GitHub repository, persistent agent instructions (`AGENTS.md`), and single-module Android Studio setup (`:app`) using 2026 feature-first package organisation (`core/`, `data/`, `feature/`).
  - **Phase 2 (Clean Native Jetpack Compose UI):**
    - `core/designsystem`: Obsidian Dark & Ceramic Light colour schemes, typography scale, and reusable `LiquidGlassCard`, `GlassIconButton`, `StatusPill`, `SlidingSegmentedControl`, and `DirectionSegmentedSwitcher`.
    - `TopMinimalChrome`: Top row containing live telemetry pill, Flash / Torch toggle, Camera Flip (Front/Rear), and Settings modal sheet launcher.
    - `SignToTextHudContent`: High-legibility translation output text card with dynamic text scaling (`Normal`, `Large`, `Extra Large`), confidence/detected key signs, Text-to-Speech (TTS) controls, and Clear action.
    - `TextToSignHudContent`: Clean text input field (`OutlinedTextField`) with native on-screen keyboard, Android `SpeechRecognizer` live voice input, and AR hologram playback controls.
    - `feature/settings/SettingsBottomSheet`: Minimal modal settings sheet for Dark/Light appearance, translation text size, and sign animation speed (`0.75x`, `1.0x`, `1.25x`).
  - **Phase 3 (AI Pipeline & Fair 5-Seed Evaluation in `ai/` — see [ai/AI_EXPERIMENT_LOG.md](ai/AI_EXPERIMENT_LOG.md)):**
    - Strictly `VIDEO_ID`-disjoint How2Sign scoping (`408` train / `65` val / `68` test = `541/541` clips across `24` recurring phrases, `0` session overlap, clean `35`-token scoped vocab) and 80-landmark MediaPipe Holistic extraction (`ai/notebooks/01_dataset_scoping_and_mediapipe_extraction.ipynb`).
    - Lightweight Keypoint Seq2Seq Transformer + Visual BoW (`d_model=128`, `2+2` layers, `739,527` params) evaluated across **5 seeds** (`42, 123, 456, 789, 999`, `40` epochs, identical conditions): **`19.12 ± 2.63%` Top-1** and **`49.71 ± 4.87%` Top-5** on unseen sessions, outperforming Majority-class (`16.18%`), GRU Seq2Seq (`16.47%`), Transformer w/o BoW (`16.77%`), and Transformer Encoder + Classifier (`18.24%`, which leads Macro-F1 at `9.57%` and latency at `3.2 ms`) (`02_transformer_training_and_evaluation.ipynb`).
    - ONNX export (`asl_encoder.onnx` `1.30 MB`, `asl_decoder_step.onnx` `1.57 MB` = `2.87 MB` total, `vocab.json`) with `100.0%` PyTorch parity, `26.37 ms` laptop CPU clip decode (`7–36 ms`, `18.8 ms` avg native C++ on Galaxy S26 Ultra at `15–16.5 FPS`), and model-guided 29-entry `sign_lexicon_80.bin` (`0.64 MB`, `100%` phrase coverage, `62.50%` ONNX round-trip exact match) (`03_onnx_export_and_sign_lexicon.ipynb`).
  - **Phase 4 (Android On-Device `Sign → Text` Pipeline):**
    - Bundled `holistic_landmarker.task`, `asl_encoder.onnx`, `asl_decoder_step.onnx`, and `vocab.json` into `android/app/src/main/assets/`.
    - Integrated CameraX (`Preview` + `ImageAnalysis`), minimal live hand-tracking HUD in `ArViewportCanvas.kt`, MediaPipe Holistic landmark extraction (`HolisticLandmarkerEngine.kt`), tap-to-record capture in `TranslatorViewModel.kt`, offline ONNX Seq2Seq inference (`OnnxSignTranslator.kt`), and Android `TextToSpeech` synthesis.
  - **Phase 5 (Android On-Device `Text / Speech → Sign` Pipeline):**
    - Bundled `sign_lexicon_80.bin` and `sign_lexicon_index.json` into `android/app/src/main/assets/`.
    - Integrated `SignLexiconEngine.kt` (spoken-digit expansion, greedy longest-match gloss mapping, and 6-frame linear transitions), Android `SpeechRecognizer` live partial voice input, and a frosted 2.5D AR hologram signing figure in `ArViewportCanvas.kt` (Stage + live AR camera modes).

- **Next Milestones (Phases 6–7):**
  - **Phase 6:** On-device latency/FPS verification on the Samsung Galaxy S26 Ultra and lightweight user/environmental evaluation (lighting, background, unseen signers).
  - **Phase 7:** Systematic thesis evaluation write-up (Section 2.2 & Evaluation chapter).

## Technology Stack Currently in Use

- **Android Application (`android/`):**
  - Language: Kotlin `2.2.10`
  - UI Toolkit: Jetpack Compose (BOM `2025.02.00`) & Material 3 (`enableEdgeToEdge()`)
  - Camera & On-Device AI: CameraX `1.4.1`, Google MediaPipe Tasks Vision `0.10.21` (`holistic_landmarker.task`), ONNX Runtime Mobile `1.20.0` (`asl_encoder.onnx`, `asl_decoder_step.onnx`), Android `TextToSpeech`
  - Architecture: Single-module (`:app`), 2026 feature-first package organisation (`core/`, `data/`, `feature/`), Unidirectional Data Flow (`TranslatorViewModel` + `@Immutable` `TranslatorUiState` + sealed `TranslatorUiEvent`)
  - Build System: Gradle `9.9.0` with AGP `9.4.1` (Kotlin DSL + `gradle/libs.versions.toml`)
  - SDK Levels: `minSdk = 31`, `targetSdk = 37`, `compileSdk = 37`
- **AI / Python (`ai/`):**
  - PyTorch Keypoint Seq2Seq Transformer, Shared-Encoder Classifier, & GRU Baseline (`helpers.py`, `dataset.py`, `models.py`, `train_eval.py`, `export_helpers.py`), MediaPipe Holistic 80-landmark extraction, ONNX export, and How2Sign lexicon packaging (`ai/notebooks/`).

## Repository Structure

```text
bidirectional-asl-translator/
├── android/          # Native Android Studio project (Kotlin + Jetpack Compose)
│   └── app/src/main/
│       ├── assets/                          # holistic_landmarker.task, asl_encoder.onnx, asl_decoder_step.onnx, vocab.json, sign_lexicon_80.bin/.json
│       └── java/com/thesis/asltranslator/
│           ├── MainActivity.kt              # Single entry Activity (edge-to-edge)
│           ├── core/
│           │   ├── designsystem/            # Theme, colors, and reusable Liquid Glass components
│           │   └── model/                   # Domain models (TranslationDirection.kt)
│           ├── data/
│           │   ├── sign2text/               # HolisticSchema, HolisticLandmarkerEngine, OnnxSignTranslator
│           │   └── text2sign/               # SignLexiconEngine
│           └── feature/
│               ├── translator/              # Main AR & Translation Screen (UDF architecture)
│               │   ├── TranslatorRoute.kt   # Stateful ViewModel connector + CAMERA/AUDIO permissions
│               │   ├── TranslatorScreen.kt  # Stateless UI screen
│               │   ├── TranslatorViewModel.kt
│               │   ├── TranslatorUiState.kt
│               │   └── component/           # CameraX + skeleton overlay, Top Chrome, HUD contents
│               └── settings/
│                   └── SettingsBottomSheet.kt
├── ai/               # Python AI notebooks, multi-seed evaluation, ONNX export & AI_EXPERIMENT_LOG.md
├── AGENTS.md         # Persistent project & engineering rules
├── README.md         # Project status and documentation
└── Launch_S26_Ultra_Emulator.bat # Desktop helper to launch emulator & deploy APK
```

## How to Open and Run

### In Android Studio
1. Open **Android Studio**.
2. Select **Open** and choose the `android/` directory (not the root directory).
3. Wait for Gradle sync to complete.
4. Select `Samsung_galaxy_s26_ultra` (or any API 31+ device) in the device dropdown.
5. Click the green **Run** button (`▶`).

### From the Command Line
```powershell
.\android\gradlew.bat -p android assembleDebug
```
