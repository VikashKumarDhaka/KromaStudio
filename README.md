# Kroma Studio — Native Android Photo & Video Editor

Offline-first, watermark-free, non-destructive photo and video mastering suite built with **Kotlin**, **Jetpack Compose**, **Material 3**, **Room**, **DataStore**, and **AndroidX Media3**.

## Automatic GitHub Releases APK Pipeline
This repository includes `.github/workflows/android-release.yml`. Every push to `main` or `master` (or any `v*` tag):
1. Runs unit & Robolectric tests (`./gradlew :app:testDebugUnitTest`).
2. Generates a temporary debug keystore automatically if `debug.keystore` is not committed.
3. Builds an installable APK (or a **Signed Release APK** if you add `KEYSTORE_BASE64`, `STORE_PASSWORD`, and `KEY_PASSWORD` in **Settings → Secrets and variables → Actions**).
4. Automatically publishes a new **GitHub Release** with the downloadable `.apk` file attached in the **Releases** tab.

## Core Architecture
- **Photo Studio (`PhotoRenderEngine.kt`)** — Non-destructive pixel pipeline: Exposure, Contrast, Highlights, Shadows, Whites, Blacks, Temp/Tint, Vibrance, Saturation, Clarity, Sharpen, Edge-Aware Denoise, Film Grain, Fade, Vignette, 5-point Catmull-Rom RGB & Luma Tone Curves, 8-channel selective HSL, 3-way Color Wheels, Crop/Aspect/Rotate/Flip/Perspective Keystone/Lens Correction, Multi-layer stack with Blend Modes, Corner-Sampled Background Removal + Replacement, Portrait Smoothing, Deblur, 2× Export Upscale, Spot Healing, Freehand Drawing, Typography overlays, Frames, Live Before/After split compare, and RGB Histogram.
- **Video Studio (`VideoEditorScreen.kt`, `MediaExportManager.kt`)** — Multi-track timeline (Video, PIP/Overlay, Audio/Voiceover with beat markers, SRT Subtitles), frame-accurate timecode transport, Split, Freeze Frame, Reverse, Speed Ramps, Transitions, Chroma Key, Keyframes, 5-Band Audio EQ, real Voiceover recording (`RECORD_AUDIO` requested only on tap), offline Text-to-Speech caption audition, lossless SRT import/export, Animated GIF89a export, MediaExtractor `.m4a` audio extraction, Frame PNG extraction, Live Histogram/Waveform/Vectorscope scopes, and Media3 Transformer export with hardware codec capability detection & graceful fallback.
- **Persistence & Safety** — Room DB with autosave, crash recovery prompt, custom LUT presets, export history logs, and lossless JSON project backup sharing. Zero broad storage permissions (uses Android Photo Picker).
