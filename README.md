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
- **Passport & ID Photo Studio (`PassportEngine.kt`, `PassportStudioScreen.kt`)** — Country/document presets, mm/cm/in/px dimensions, head-position guides, background removal/replacement, lighting balance, automated compliance check hints (guidance only; does not guarantee official acceptance), multi-copy print sheets, and target-KB compression.
- **Advanced Collage Studio (`CollageEngine.kt`, `CollageStudioScreen.kt`)** — Dynamic grid templates, independent cell pan/zoom/rotation/swapping, adjustable spacing/margins/corners/shadows, caption typography, and full-resolution JPG/PNG export.
- **Photo Printing & Frame Studio (`PrintEngine.kt`, `PrintStudioScreen.kt`)** — Standard photo/paper/poster sizes, effective PPI warnings, fit/fill/borderless/stretch modes, matting/bleed/cut marks, paper utilization %, tiled poster pages, true-size PDF generation (`PdfDocument`), and native Android `PrintManager` integration.
- **Universal Video & Audio Player (`UnifiedPlaybackController.kt`, `VideoPlayerScreen.kt`, `AudioPlayerScreen.kt`)** — Coordinated single-engine Media3 ExoPlayer (local + HTTP/HLS/DASH streams depending on device decoders), gesture controls (brightness/volume/seek), double-tap seek, speed/pitch, A–B repeat, PiP, screen lock, SRT subtitles, bookmarks, Play-as-Audio switching, queue/favorites, 5-band hardware Equalizer + BassBoost, synced `.lrc` lyrics, and sleep timer.
- **Video-to-Audio Extractor (`AudioExtractionEngine.kt`, `AudioExtractorScreen.kt`)** — Lossless M4A stream-copy and PCM WAV extraction with gain/fade/normalization, size estimates, progress reporting, direct playback, and sharing.
- **Persistence & Safety** — Room DB with autosave, crash recovery prompt, custom LUT presets, export history logs, and lossless JSON project backup sharing. Zero broad storage permissions (uses Android Photo Picker and SAF).

