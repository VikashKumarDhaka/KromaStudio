# Development baseline and improvement roadmap — 24 December 2026

## Verified starting point
- Base branch: main; commit `ca3e7bdcd4bf7962bd169b6884ea7fce18fbb1bb` (external media intent handling).
- GitHub Actions run [51523783638](https://github.com/VikashKumarDhaka/KromaStudio/actions/runs/51523783638): success, including Run unit tests and Build Debug APK. No new local test run is implied.
- Published [v1.0.5-ca3e7bd](https://github.com/VikashKumarDhaka/KromaStudio/releases/tag/v1.0.5-ca3e7bd) is an installable debug APK.
- Current build: JDK 21 in CI, Gradle 9.3.1, AGP 9.1.1, Kotlin 2.4.21, Media3 1.11.2, Room 2.7.0; app ID `com.aistudio.kromastudio.xrkmpz`; minSdk 24, compile/targetSdk 37. Preserve pinned versions unless evidence warrants change.
- Current coding session has JDK 21 but no Android SDK/Gradle executable; direct Git clone failed certificate verification. GitHub API access is working. No device or emulator testing performed here.
- Main release workflow builds and publishes on main/master/tag pushes or manual dispatch. It regenerates a debug key when none exists; published debug builds may be signed differently across runs. Do not assume update compatibility. Preserve existing install/user data and plan a dedicated stable test-signing strategy separately. Never commit private keys.

## Stage 0 validation update
- Review workflow run [51629989256](https://github.com/VikashKumarDhaka/KromaStudio/actions/runs/51629989256) passed unit tests and built/uploaded the debug APK. Android lint identified one existing fatal error: unused BoxWithConstraints scope in PhotoEditorScreen.kt (125 warnings, 3 hints also reported).
- Replaced the unused constraint scope with the already imported Box; no constraints were consumed by its content. Re-run the unchanged CI quality gates to confirm. Warnings remain tracked for future cleanup; do not suppress lint.

- Stage 0 re-run [51630685549](https://github.com/VikashKumarDhaka/KromaStudio/actions/runs/51630685549), attempt 2: unit tests, debug APK and lint passed. Attempt 1 hit a Robolectric Maven download failure; no test was excluded.

## Stage 1 candidate — playback and phone review safety
- PLAY-01: separate saved/player-observed position and pending target; exact default; settle only current-item READY/ENDED samples, reject suspicious zero seeks, bounded exact retry and restoration, pause/report failed restore. Player-reported position is not proof that a specific decoded frame was displayed.
- PLAY-02: persist outgoing URI before selection; save zero and update in-memory queue, bind each load to a unique player media ID, handle active/non-active item removal.
- PLAY-03: application queue owns repeat-all and stable shuffle traversal; native repeat-one only, no silent wrap with repeat off.
- Audio and video sliders coalesce seeks; one ViewModel poller updates playback outside the full player and checks A–B looping. Sleep timer cancels intended resume. Background service remains a separate later task.
- Nine new plain JUnit regression tests for tracker and queue policies. CI results and physical device behavior pending. No claim of universal decoder coverage or frame-accurate seeking.
- PR APK uses optional `-PkromaReviewBuild=true` to create application ID `com.aistudio.kromastudio.xrkmpz.review` and launcher label KromaStudio Review. Normal application ID, default builds and release signing remain unchanged. CI verifies package and label. Review data is separate; disposable signing key may require uninstalling ONLY the previous review copy between review builds. Do not uninstall normal KromaStudio.

### Phone acceptance checklist
1. Install the isolated review APK, without uninstalling the normal app; grant only requested media access.
2. Try a local MP4, MKV and long video. Play for 20 s, repeatedly tap +10/-10, drag seek bar both ways, seek exactly to 0, pause during seek, repeat in audio-only mode. Expect no unexpected restart and correct position or a clear recovery/error.
3. Play A, B, A; verify each resumes its own position. Remove a queued item before the active item, then remove active item. Verify correct track/metadata and no stale UI.
4. Try folder queue, repeat off/all/one and shuffle; check boundaries, no premature repeat within shuffled order. Try long audio scrubbing; check only final seek is applied.
5. Switch to mini-player, return to full screen, rotate; test A–B loop and screen-off behavior (background service limitations remain).
6. Capture Diagnostics logs and media format if any failure. Do not use private media in public PR comments.

## Prioritized defect register (static source inspection, not device reproduction)

| ID | Priority | Finding / evidence | Acceptance test |
|---|---|---|---|
| PLAY-01 | Critical | UnifiedPlaybackController.kt seekTo around 581–620 writes lastValidPositionMs before confirmation; READY recovery also needs event/track validation. | Repeated +/- seek and scrubbing preserve last confirmed position; legitimate seek to zero works; failed/nonseekable seek does not silently restart. |
| PLAY-02 | Critical | jumpToQueueIndex, nextTrack, previousTrack change currentIndex before loadCurrentTrack persists position; persistence reads currentTrack. | A→B→A saves each track's own resume position, including zero, no wrong-file history. |
| PLAY-03 | High | App-managed queue alongside native repeat-all and time-based shuffle in UnifiedPlaybackController.kt. | Repeat off/one/all, next/previous, shuffle and folder autoplay behave consistently, including last item. |
| PLAY-04 | High | setAudioDelayMs only updates state in this method. Manifest has no foreground media playback service. | Delay control audibly changes synchronization or is disabled transparently; screen-off audio and system controls verified on device. |
| LIB-01 | High | MediaLibraryEngine.kt caps folder discovery at 250 items and a fixed directory depth. | Accessible deep folders and >250 files indexed without blocking; permissions/revocation handled. |
| INT-01 | High | Manifest already declares VIEW/EDIT/SEND/SEND_MULTIPLE; recent commit adds routing. Behavior remains unverified on physical device. | Open supported images/audio/video from a file manager, cold/warm start, multiple files and inaccessible URIs. |
| RENDER-01 | High | PrintStudioScreen.kt regenerates preview bitmap after state changes; inspect latency and coordinate mapping before fixing. | Pinch/pan/rotate are responsive; sheet zoom never changes output dimensions, photo transform affects only intended image. |
| UI-01 | High | MainActivity.kt labels Projects as Library and mixes import actions with navigation. HomeScreen/VideoPlayerScreen need hierarchy and component-placement review. | Studio/Media/Projects/Settings coherent; no clipping, overlapping, hidden transport controls or unnecessary navigation on phone and landscape. |
| QA-01 | High | Existing test suite includes math, intents, diagnostics and rendering tests; historical unit build passed but there is no evidence of broad playback/device/export verification. | Expanded automated regressions and repeatable owner phone test with actual representative media, screenshots and logs. |

## Delivery sequence
0. Establish safe development branch, agent instructions, baseline and review-only CI. No runtime code change.
1. Playback state/seek and queue correctness: targeted regressions before feature expansion.
2. Media library + external files + lifecycle/background playback.
3. Original app-wide design system, navigation and professional player UI.
4. Smooth photo and print/collage gestures, live rendering and precision output.
5. Feature-by-feature editing/export correctness; identify unavailable functionality honestly.
6. Performance, accessibility and reliability across real devices; repeat owner feedback loop.

## Phone-only review flow
1. Review PR changes/CI on GitHub. Download a test artifact only after its unit tests/build succeed.
2. Extract the ZIP if downloading an Actions artifact. Check signing compatibility before attempting upgrade; do not uninstall without a backup.
3. Install or test a compatible build, reproduce the checklist, export redacted diagnostics and share screenshots or recordings.
4. Resolve reported defects on the branch; review before merging. Main release automation stays unchanged.
