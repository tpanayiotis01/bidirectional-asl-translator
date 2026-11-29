# Persistent Project Instructions (AGENTS.md)

This file is the single source of truth for persistent agent instructions across all sessions for the **Augmented Reality–Based Bidirectional Sign Language Translation System** Master's thesis project.

## Core Project & Engineering Rules

1. **Master's Thesis Scope:** This is a master's thesis research prototype, NOT a production-ready commercial product.
2. **Core Priorities:** Prioritise simplicity, functionality, clarity, and demonstrable results.
3. **No Overengineering:** Do not overengineer solutions.
4. **Minimal Boilerplate:** Avoid unnecessary defensive programming, excessive abstractions, needless error-handling layers, speculative features, and boilerplate.
5. **No Unjustified Complexity:** Do not introduce complex design patterns, dependency injection frameworks (e.g., Hilt/Dagger/Koin), or multiple Gradle modules without explicit justification and approval.
6. **Readable Code:** Use straightforward Kotlin and Python code that a master's student can understand, explain in a thesis defense, and maintain.
7. **Modern Stable Libraries:** Use modern, supported, stable libraries verified against official documentation.
8. **Milestone-Driven Execution:** Implement one approved milestone at a time, then stop and report for review.
9. **Approval Gate for Major Decisions:** Ask for explicit approval before making major architectural decisions, substantial scope changes, or introducing new external services.
10. **Pragmatic Autonomy:** Do not repeatedly ask questions already answered or make small implementation decisions unnecessarily difficult.
11. **Honest Implementation Status:** Do not claim features are implemented until they actually work; clearly label demonstration or placeholder UI states.
12. **Focused Verification:** Verify relevant changes with focused builds or checks without creating an excessive test infrastructure.
13. **Concise Documentation:** Keep documentation concise, accurate, and aligned with actual implementation progress.
14. **Direct Communication:** Communicate directly, without unnecessary explanations, long reports, or repetitive status messages.
15. **Strict Secret Hygiene:** Never expose API keys, Personal Access Tokens, credentials, or private information in Git or documentation.
16. **Essential Quality & Accessibility:** Preserve essential correctness, accessibility (high contrast, legible typography, clear feedback for deaf/hard-of-hearing and hearing users), runtime permissions, and responsible data handling without introducing production-level complexity.
17. **2026 Coding Standards & File Organisation:** Follow modern 2026 coding and file-organisation standards across Kotlin and Python—specifically a feature-first Android package structure (`core/designsystem`, `core/model`, `feature/<name>`, `data/`), stateless vs. stateful Jetpack Compose composables (`Route` + `Screen`), `@Immutable` UI state with Unidirectional Data Flow (`StateFlow` + sealed `UiEvent`s), edge-to-edge window insets (`enableEdgeToEdge()`), centralized Gradle version catalogs (`gradle/libs.versions.toml`), and `pyproject.toml` for Python AI tooling.
18. **Proactive Agent Instruction Updates with Approval:** Whenever the user gives a general project-wide instruction, workflow rule, or coding standard during conversation, proactively propose adding or updating a concise rule in `AGENTS.md`, and **always ask for explicit user approval before modifying `AGENTS.md`**.
19. **Authentic UI & Minimal Core Scope:** Keep the frontend strictly aligned with the authentic core translation requirements. Avoid simulated animations, fake playback timelines, or hardcoded mock lexicons unless explicitly requested. Text input must use the device's native on-screen keyboard. Any future features or settings must be explicitly requested before implementation.
20. **User-Executed Notebooks & Training:** Never execute Jupyter notebooks or run model training/export scripts yourself unless the user explicitly tells you to do so. Update the code/notebooks and let the user run them.
21. **AI-Only Experiment Log (`ai/AI_EXPERIMENT_LOG.md`):** Whenever any AI-side component (dataset scoping, preprocessing, augmentations, model architecture, hyperparameters, evaluation, ONNX export, sign lexicon, or on-device AI benchmark/testing) is modified or evaluated, append a dated entry to `ai/AI_EXPERIMENT_LOG.md` recording the evaluation regime, what changed, what problem it addressed, what failed/worked, and exact quantitative metrics (including side-by-side laptop vs. real-device metrics when available).
