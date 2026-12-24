# KromaStudio development instructions

## Product and constraints
KromaStudio is a native Kotlin / Jetpack Compose Android multimedia studio. The owner develops and tests entirely on an Android phone. GitHub is the source of truth; GitHub Actions supplies Android build/test feedback and downloadable APKs. Favor small, independently testable changes over large rewrites. Do not change application ID, signing configuration, persisted data schema or release pipeline casually. Never instruct the owner to uninstall an existing app to bypass a signing mismatch without explaining potential loss of local projects/settings and confirming backups.

## Code map
- `MainActivity.kt`: root navigation, activity lifecycle and incoming Android intents.
- `ui/StudioViewModel.kt`: shared state/orchestration; split responsibilities gradually.
- `ui/screens/`, `ui/components/`, `ui/theme/`: Compose screens, controls and design tokens.
- `engine/UnifiedPlaybackController.kt`: audio/video playback, seeking, queue, track state.
- `engine/MediaLibraryEngine.kt`, `IntentRouter.kt`: media discovery and external URIs.
- `engine/PhotoRenderEngine.kt`, `InteractiveCanvasViewport.kt`, `PrintEngine.kt`, collage/passport engines: image processing/geometry.
- `engine/MediaExportManager.kt`, `AudioExtractionEngine.kt`: real media outputs.
- `data/`, `model/`: persistence, settings and feature models.
- `DiagnosticLogger.kt` and Diagnostics screen: redacted local diagnostics.

## Build and verify
Use the repository's pinned Gradle wrapper and version catalog; CI uses JDK 21. At baseline: compile/target SDK 37, min SDK 24, Gradle 9.3.1. Do not lower or arbitrarily upgrade versions to make a build pass. In an Android-equipped environment run:
```sh
./gradlew :app:testDebugUnitTest --no-daemon
./gradlew :app:assembleDebug --no-daemon
./gradlew :app:lintDebug --no-daemon
```
The debug signing config requires root `debug.keystore` (generate a disposable key for tests only, matching existing CI). Never commit signing keys or secrets. Use GitHub Actions when the local environment lacks SDK/dependencies. Distinguish compilation, unit tests, lint, emulator/device tests, and owner device feedback; do not claim one proves another.

## Workflow
1. Read the current roadmap/baseline and relevant existing implementation. Establish a defect reproduction or explicit acceptance test.
2. Work on a separate branch from an identified base SHA. Never force-push or silently merge to main.
3. Research official Android/media documentation when needed; test actual behavior rather than assume API support.
4. Make the smallest coherent fix; add regression coverage, protect user projects and existing features.
5. Build and test; report exact commands, results and limitations. Attach screenshot/video/log evidence where relevant. Use generated fixture content or user-authorized media.
6. Open a focused PR; provide a phone-test checklist and build location. Merge only after review/approval and required validation.
7. Update the baseline/roadmap and defect status with evidence, not optimistic completion labels.

## Quality rules
- No fake processing, dummy controls or unsupported claims. Do not add a setting without an effective implementation.
- Maintain authoritative playback state, confirmed seek position and item identity; test rapid seeks, item changes, queue boundaries, nonseekable inputs and lifecycle.
- Keep photo/print viewport transformations separate from actual image/physical print coordinates; avoid main-thread rendering and stale render results.
- Use scoped storage, validated content URIs, appropriate permissions, redacted bounded logs, safe cancellation and resource lifecycle management.
- Aim for original content-first design, consistent type/spacing, accessible 48 dp touch targets, proper insets and responsive portrait/landscape layouts.
- Never hide a test failure, lower quality gates to get green builds or declare device-dependent functionality verified without device evidence.
