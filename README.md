# Augmented Reality–Based Bidirectional Sign Language Translation System

Master's thesis research prototype targeting bidirectional communication between deaf/hard-of-hearing and hearing individuals in American Sign Language (ASL) using a standard smartphone RGB camera and an Augmented Reality (AR) heads-up display (HUD) interface on the Samsung Galaxy S26 Ultra.

> **Scope Note:** This is a fixed-vocabulary research prototype (currently 20 conversational ASL signs across Greeting, Medical, Navigation, and Core domains), not an unrestricted natural-language ASL translator.

## Current Project Status

**Milestone:** Phase 2 — Native Android UI Implementation from Google Stitch (Completed)

- **Implemented:**
  - **Phase 1 (Foundation):** Monorepo structure (`android/`, `ai/`), private GitHub repository, persistent agent instructions (`AGENTS.md`), and single-module Android Studio setup (`:app`) using 2026 feature-first package organisation (`core/`, `feature/`, `data/`).
  - **Phase 2 (Stitch `Liquid AR Neu-Glass` UI in Native Jetpack Compose):**
    - `core/designsystem`: Obsidian Dark & Ceramic Light colour schemes, typography scale, and reusable `LiquidGlassCard`, `GlassIconButton`, `StatusPill`, `DirectionSegmentedSwitcher`, and `TelemetryBadge` components.
    - `ArViewportCanvas`: Full-screen simulated camera viewport with 21-joint MediaPipe hand landmark skeleton overlay (`Sign → Text`), upper-body + dual-hand holographic signing rig (`Text → Sign`), optical targeting reticle, torch radial illumination, front-camera horizontal mirroring, and Camera Privacy Shutter standby screen.
    - `TopMinimalChrome`: Live status/telemetry pill + quick-action glass controls (Torch, Camera Flip, Theme Toggle, Privacy Shutter, Vocabulary Lexicon, Bilingual Session Log, and Engine/Optics Settings).
    - `SignToTextHudContent`: Confidence match badge, recognized gloss token chips (`[HELLO]`, `[NEED]`, `[ASSISTANCE]`, `[CLINIC]`), translated sentence readout, demo scenario switcher, turn logging, and TTS Speak trigger.
    - `TextToSignHudContent`: Deterministic English-to-ASL gloss tokenizer (`FixedVocabularyRepository`) over the 20-sign lexicon, transparent **Out-of-Vocabulary (OOV)** detection and warning banner, Sign Token Flow Timeline, playback bar (`Play/Pause`, `Next`, `Replay`, `0.75x / 1.0x / 1.5x` speed), conversational quick phrases, and `WindowInsets.ime` keyboard-docked frosted input well.
    - Modal Bottom Sheets: `VocabularyBottomSheet` (with category filters and one-tap sign preview), `HistoryBottomSheet` (Bilingual Session Log), and `SettingsBottomSheet` (Optics, Privacy Shutter, High-Contrast Accessibility Borders, and Confidence Threshold calibration).
- **In Progress:**
  - Preparation for Phase 3 (Python AI environment verification, dataset preprocessing, and spatio-temporal sequence model training in `ai/`).
- **Planned (Not Yet Implemented):**
  - **Phase 3:** ASL dataset selection, MediaPipe 21-joint hand landmark preprocessing, and spatio-temporal deep learning model training/evaluation in Python (`ai/`).
  - **Phase 4:** Live CameraX + MediaPipe Hand Landmarker + on-device LiteRT model inference (`ASL → Text`) and Android Text-to-Speech (TTS) audio synthesis.
  - **Phase 5:** Reverse translation (`Text / Speech → ASL`) with Android `SpeechRecognizer` and real reference-landmark trajectory animation over the live camera/AR view.
  - **Phase 6:** Assessment of optional post-processing / backend requirements.
  - **Phase 7:** Systematic experimental evaluation (accuracy, macro-F1, FPS, latency, lighting/signer variability) on the Samsung Galaxy S26 Ultra.

## Technology Stack Currently in Use

- **Android Application (`android/`):**
  - Language: Kotlin `2.2.10`
  - UI Toolkit: Jetpack Compose (BOM `2025.02.00`) & Material 3 (`enableEdgeToEdge()`)
  - Architecture: Single-module (`:app`), 2026 feature-first package organisation, Unidirectional Data Flow (`TranslatorViewModel` + `@Immutable` `TranslatorUiState` + sealed `TranslatorUiEvent`)
  - Build System: Gradle `9.6.0` with AGP `9.4.1` (Kotlin DSL + `gradle/libs.versions.toml`)
  - SDK Levels: `minSdk = 31`, `targetSdk = 37`, `compileSdk = 37`
- **AI / Python (`ai/`):**
  - Scheduled for Phase 3 (MediaPipe landmark extraction & spatio-temporal sequence modeling inside `ai/.venv`).

## Repository Structure

```text
bidirectional-asl-translator/
├── android/          # Native Android Studio project (Kotlin + Jetpack Compose)
├── ai/               # Python AI research & model training workspace (Phase 3)
├── AGENTS.md         # Persistent project & engineering instructions
├── README.md         # Project status and setup documentation
└── .gitignore        # Excludes build artifacts, .venv, datasets, and secrets
```

## Setup and Run Instructions

1. Open **Android Studio** (2025/2026 or newer).
2. Select **Open** and choose the `android/` directory of this repository.
3. Allow Gradle sync to complete.
4. Run the `app` configuration on the `Samsung_galaxy_s26_ultra` AVD (`API 31+`) or a physical **Samsung Galaxy S26 Ultra**.
5. To build from the command line:
   ```powershell
   .\android\gradlew.bat -p android assembleDebug
   ```
