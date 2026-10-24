# Augmented Reality–Based Bidirectional Sign Language Translation System

Master's thesis research prototype targeting bidirectional communication between deaf/hard-of-hearing and hearing individuals in American Sign Language (ASL) using a standard smartphone RGB camera and an Augmented Reality (AR) heads-up display (HUD) interface on the Samsung Galaxy S26 Ultra.

> **Scope Note:** This is a fixed-vocabulary research prototype, not an unrestricted natural-language ASL translator.

## Current Project Status

**Milestone:** Phase 1 — Repository & Android Project Foundation (Completed)

- **Implemented:**
  - Monorepo structure (`android/`, `ai/`) and private GitHub repository setup.
  - Persistent agent instructions (`AGENTS.md`) and Git ignore rules (`.gitignore`).
  - Android Studio single-module project foundation (`:app`) using Kotlin, Jetpack Compose, Material 3, edge-to-edge window insets, and 2026 feature-first package organisation (`core/`, `feature/`, `data/`).
- **In Progress:**
  - Preparation for Phase 2 (Native Jetpack Compose implementation of the Google Stitch `Liquid AR Neu-Glass` UI).
- **Planned (Not Yet Implemented):**
  - **Phase 2:** Bidirectional AR Translator HUD UI (`Sign → Text` and `Text → Sign` modes, Vocabulary Browser, Session Log, Settings bottom sheets) with clearly labelled demonstration placeholders.
  - **Phase 3:** ASL dataset selection, fixed vocabulary definition, MediaPipe 21-joint hand landmark preprocessing, and spatio-temporal deep learning model training/evaluation in Python (`ai/`).
  - **Phase 4:** Live CameraX + MediaPipe Hand Landmarker + on-device model inference (`ASL → Text`) and optional Android Text-to-Speech (TTS) output.
  - **Phase 5:** Reverse translation (`Text / Speech → ASL`) vocabulary mapping, out-of-vocabulary handling, and AR sign visualisation.
  - **Phase 6:** Assessment of optional post-processing / backend requirements.
  - **Phase 7:** Systematic experimental evaluation (accuracy, F1-score, FPS, latency, lighting/signer variability) on the Samsung Galaxy S26 Ultra.

## Technology Stack Currently in Use

- **Android Application (`android/`):**
  - Language: Kotlin `2.2.10`
  - UI Toolkit: Jetpack Compose (BOM `2025.02.00`) & Material 3
  - Architecture: Single-module (`:app`), feature-first package organisation, Unidirectional Data Flow (`ViewModel` + `StateFlow`)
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

1. Open **Android Studio** (Ladybug / Meerkat 2025/2026 or newer with JDK 17+).
2. Select **Open** and choose the `android/` directory of this repository.
3. Allow Gradle sync to complete (`local.properties` will be generated automatically by Android Studio).
4. Run the `app` configuration on an Android 12+ (`API 31+`) emulator or a physical **Samsung Galaxy S26 Ultra**.
5. To build from the command line inside `android/`:
   ```powershell
   .\gradlew.bat assembleDebug
   ```
