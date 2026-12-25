# KromaStudio development progress — 25 December 2026

Active isolated review branch: `codex/stage-1-playback-reliability`, PR #2. Main and production signing are not modified. See [baseline](DEVELOPMENT_BASELINE.md) for requirements and starting evidence.

| Stage | State |
|---|---|
| 0 | Review pipeline and lint gate passed (run 51630685549). |
| 1 | Playback seek/queue regressions and review build passed (run 51632550262); physical playback not yet verified. |
| 2 | Increment 2A passed all automated gates (run 51637492489). Increment 2B passed automated gates (run 51638197242); physical playback verification pending. |
| 3 | Stage 3A passed all automated gates (run 51639838990); visual/device evidence pending. Workspace-by-workspace refinement remains. |
| 4 | Stage 4A passed all automated gates (run 51641222632). Stage 4B passed automated gates (run 51642066955); physical-device validation pending. |
| 5 | Stage 5A passed automated gates (run 51642725764). Stage 5B passed automated gates (run 51643388580). Stage 5C composition/export passed automated gates (run 51699783110). Stage 5D real-time preview, timeline and equalizer passed automated gates (run 51701449006, attempt 2; recovered from compile/lint issues and transient Robolectric dependency download failure). Stage 5E print and transition output passed all automated gates (run 51702610300; corrected ID studio native-print integration after run 51702231027). Remaining advanced effects pending. |
| 6 | Stage 6A adaptive workspaces, accessible controls, diagnostics privacy and resource lifecycle passed all automated gates (run 51703428469). |
| 7 | Stage 7A candidate — instrumentation APK compiled and unit/APK gates passed in run 51704134854; emulator startup failed because SDK tools were not in PATH. Corrected explicit SDK paths and pinned official fallback; revalidation pending. No final APK designation. |

## Stage 2A — discovery, library integrity and external files
- Remove folder scan depth/item caps using iterative traversal with visited document IDs, cancellation between rows, serialized scans. Retain previous folder results after provider failure. Avoid decoder probing on every file.
- Persist stable source identity per item (migrate folder tree URIs from prior JSON), preserve favorites/positions/bookmarks, use atomic file writes on IO. Folder removal affects only the index and does not revoke access used by other projects.
- Opt-in MediaStore photos/video/audio via Android version-appropriate permissions; partial visual access and reselection via user action; refresh on library resume. Keep metadata for inaccessible device sources separately from visible index.
- Recent/favorites/search/sort, selected folder back navigation, homogeneous video/audio queues, access controls and visible status. No claim that all media providers, codecs or undocumented formats are supported.
- Resolve URI-specific MIME types, stream and ClipData shares, reject unsupported schemes, de-duplicate shared URIs, validate read access off main, use granted persistable permissions where possible. Mixed and multiple-photo shares open the Recent library rather than dropping files.
- New tests: deep cyclic traversal, nonrecursive traversal, source isolation and user metadata preservation, homogeneous queue, ClipData and mixed URI routing.

## Stage 2B — foreground playback ownership
- One process-local controller shared by UI and a private MediaSessionService, with separate lifetime owners. The UI no longer releases the service's player or owns the playback poller.
- Start service from user-initiated playback, declare mediaPlayback foreground service type and permissions, use Media3 notification lifecycle, include a return-to-app session activity.
- Route transport play/pause/seek/speed/volume through the same confirmed-position controller; restrict external playlist replacement and commands which would bypass application queue logic. System notification next/previous and resumption after force-stop are not promised by this increment.
- Move sleep timer and periodic resume checkpoints to the playback runtime; sleep deadline uses monotonic elapsed time. Add three pure owner lifecycle regression tests.
- Reference: [Background playback with MediaSessionService](https://developer.android.com/media/media3/session/background-playback).

## Stage 3A — navigation, home and playback UI
- Distinct Studio / Media / Projects / Settings destinations (actions live within screens, not navigation). Media is a root destination with mini-player; players return to the library. Remove redundant app-home technical claims, badges and crowded tile labels while retaining existing tools and sample access.
- Clearer create actions, recent projects ahead of secondary tools, consistent list rows, revised readable type and stronger light-mode primary contrast.
- Video controls: compact title/queue/menu header, explicit speed/aspect/orientation menus, subtitles and a single playback tools menu, direct library access, empty state and sensible transport spacing. Preserve advanced functionality including audio mode, bookmarks, frame snapshots, seek settings and PiP. PlayerView detaches on exit. Automatic orientation uses rendered aspect where known; forced 16:9/4:3 now use distinct bounded viewports and Original does not upscale small frames. Approximate frame steps and seek precision are described accurately.
- Audio player: responsive portrait vs landscape deck/panel and scrollable deck on short screens, direct Media access, actual play-as-audio mode; document picks retain read permissions where granted.
- Persist player favorites/bookmark metadata to the library; add three pure geometry tests.
- No screenshot/emulator or physical-device evidence yet. Verify narrow phones, landscape, large font, talkback, system bars, video SurfaceView transforms, aspect ratios and lock/PiP; validate every editing workspace in Stages 4–6.

## Stage 4A — real-time viewport and physical print geometry
- Photo gesture hit area stays untransformed for viewing zoom; retouch and split comparison operate in the bounds of the actual fitted image instead of the whole letterboxed viewport. Double-tap zoom and explicit Before/After avoid touch-to-compare fighting pinch gestures. Draw cancellation clears temporary strokes.
- Shared viewport uses direct layer transforms rather than starting four spring animations for every touch move. Slow rotation accumulates and only snaps on release.
- Photo preview serializes CPU work, discards unclaimed bitmaps and stale project results, cancels previous project loads and clears stale images; rendering failures are logged.
- Print screen uses a live native canvas and the same geometry/drawing path as exported output, rather than allocating and regenerating preview bitmaps with a delay on every move. Pinch/pan/rotate use physical photo-opening dimensions, not paper dimensions. Sheet zoom remains independent and resets on mode/source changes.
- Reject oversize frames instead of silently shrinking them. Improve PPI estimates for fit/fill/stretch based on actual embedded bitmap and print dimensions; borderless ignores mat. Preserve independent stretch axes under transforms. Preview-only alignment/safe guides no longer print; tiled poster framing controls explicitly disabled because that workflow currently uses source tiles.
- Add three pure print geometry regression tests plus a fitted-image pan bound test.
- Follow-up: optimize collage/ID preview rendering and cell editing, inspect print high-resolution re-decode and native page selection/cancellation, audit poster tiling output and image EXIF transforms.

## Stage 4B — live collage and passport studio
- Keep decoded collage sources cached; preview and export share the same Canvas renderer and cell transforms. Tap to select a cell; pan, pinch and rotate the selected cell directly. Provide replacement and reset actions. Prevent a smaller template or import from silently dropping selected photos.
- Passport photo uses live framing and cached color processing; defer sheet/quality-check work rather than repeatedly recompressing during touch input. Add explicit numeric size fields and units, exact requested output geometry within supported pixel limits, and fail clearly for an oversize sheet or invalid output.
- Build exports from current state rather than stale preview. Correct ID-photo print-sheet configuration, write JPEG resolution metadata, enforce the actual final JPEG size cap including metadata, and report failures. Preserve originals.
- Add collage scaling and passport physical dimension regression tests. Real device smoothness, biometric suitability and printer-driver results still require acceptance testing; no automatic passport compliance guarantee.

## Stage 5A — actual audio export correctness
- Use one extraction path for both direct M4A export and the editor's single trimmed AAC track; refuse unsupported mixed/altered timeline export rather than silently exporting only the first clip. Further timeline composition/export is required.
- Open audio and video documents by media MIME with durable grants where available, display provider names, preserve unknown durations, disable changes while a batch is running, and report completed count accurately.
- AAC packet stream copy only; reject unsupported compressed audio with a clear WAV alternative, skip pre-trim packets, rebase timestamps, guard partial/encrypted/empty streams and clean up failed/cancelled outputs.
- WAV decoding reads actual decoder PCM format, slices decoded buffers at frame boundaries, supports PCM16 and float-to-PCM16, rejects unsupported/changing formats, bounds RIFF size, checks cancellation and stalled decoders. Peak normalization now measures the actual trimmed signal; gain and sample-level fades run in a bounded-memory second pass, preserving channel alignment. Silence remains silence; gain above unity may clip.
- Four pure regression tests cover unknown duration, sub-buffer trim, normalization/clipping and fade endpoints. Real AAC/MP3/FLAC/Opus and multichannel fixtures on physical devices remain necessary; WAV is 16-bit and does not promise universal codec support.
- References: [MediaExtractor](https://developer.android.com/reference/android/media/MediaExtractor), [MediaCodec](https://developer.android.com/reference/android/media/MediaCodec).

## Stage 5B — photo output and export integrity
- Normalize all eight EXIF orientations (including mirrored cameras), disable density scaling on source decode, constrain decoded and final bitmap edges without unintended upscaling, and use explicit sRGB decoding where supported. Preserve transparency via PNG/WebP; JPEG flattens against white. Display P3 output was not implemented by the existing renderer and is now explicitly marked unavailable rather than silently ignored.
- Bound optional 2x filtered upscaling by requested maximum and refuse oversize upscale; validate encoder return and nonempty file, unique filenames, deterministic bitmap cleanup and honest actual dimensions/gallery result. On failed MediaStore writes, remove only the newly created incomplete row; keep original media untouched.
- Export uses an immutable snapshot of active project and configuration; dismissing the sheet no longer clears the in-flight flag (which previously allowed duplicate concurrent jobs). Preserve project recovery flags, record actual MIME rather than requested format, and log export failures without storing file paths.
- Three geometry regression tests cover exact max edge, appropriate sampling, all eight EXIF mappings. Pixel-level fixture tests, memory profiling and wide-gamut implementation still remain.
- References: [ExifInterface](https://developer.android.com/reference/androidx/exifinterface/media/ExifInterface), [BitmapFactory.Options](https://developer.android.com/reference/android/graphics/BitmapFactory.Options), [shared media](https://developer.android.com/training/data-storage/shared/media).

## Stage 5C — requirements-first timeline export
- Replace first-clip-only export with one Media3 Composition for ordered trims, constant speed, fitted aspect/resolution, mute/volume, true still/freeze segments and timed audio/voiceover sequences with sample-level gains/fades. AAC-only timeline output is transcoded from the same sequence, rather than copying a random first source.
- Burn time-based captions, title and vignette into output; SDR color LUT handles exposure, contrast, saturation, white balance and highlights/shadows. Request bitrate and maximum FPS; report actual encoded dimensions/codec; no fake VP9 MP4 or sample-GIF fallback. HDR with active grade rejected until a correct HDR pipeline exists. Encoder cancellation occurs on its application thread, progress is read from Transformer and final media publication is on IO.
- Reject unsupported edits explicitly (reverse, overlapping transitions, PIP, transform keyframes, chroma key, stabilization, equalizer, auto ducking, noise reduction, motion/background blur) instead of silently dropping them. These still require implementation and are not counted as completed features. GIF currently requires one unmodified clip.
- Remove fabricated video/voiceover durations; validate imports, make appended clips cuts by default, map playhead to trimmed source time, correct freeze and snapshot time, preserve grants. Correct voiceover starts and measured duration.
- Add five regression tests: clip boundary/source-time, freeze source time, orientation/dimensions, bounded audio mixing/fades and unsupported-edit validation. Need actual encoder/decoder fixture tests on Android and real-time CompositionPlayer preview in next increment.
- References: [Media3 composition](https://developer.android.com/media/media3/transformer/composition), [CompositionPlayer](https://developer.android.com/media/media3/transformer/compositionplayer), [EditedMediaItem](https://developer.android.com/reference/androidx/media3/transformer/EditedMediaItem.Builder), [Transformer](https://developer.android.com/reference/androidx/media3/transformer/Transformer).

## Stage 5D — actual timeline preview and sound editing
- Replace the timer and repeated source-frame decode with Media3 CompositionPlayer, using the same composition-building pipeline as export. Debounce edits, scrub by real decoder seek, release the decoder on background/export and dispose temporary assets. Preview errors remain visible with no simulated playback fallback. Multi-audio preview is subject to Media3/device capability; test overlapping tracks on hardware.
- Responsive video editor with real duration-proportional clip, audio and caption lanes, clip ordering, source trim/volume/mute, adjustable title and aspect, real audio-file insertion with source trim and timeline position, fade duration and removal. Replace fake waveform/scopes with honest timed lanes and explicit limits.
- Add five-band peaking biquad equalizer (per-channel PCM16/float, reset on seek/flush) to the timeline mix and two frequency-response/channel-isolation tests. Unsupported effects remain explicit rather than silently lost, including reverse, PIP, overlap transitions, keyframes, chroma, stabilization, denoise, auto-ducking and live scopes.
- These changes need automated validation and actual codec/preview/gesture verification. No final APK designation yet.

## Stage 5E — print output integrity and genuine transition rendering
- Decode print sources separately from the preview at a process-heap-bounded maximum, report the actual effective PPI of the export source, retain fitted physical dimensions and unique output filenames. PDF failure cleans only the newly created incomplete output, and native print runs document rendering on a worker, honors requested pages and cancellation, and rejects incompatible paper/orientation rather than silently resizing.
- Compute one aspect-preserving poster fit/fill transformation across all tiles, with explicit Stretch mode, consistent tile origins and selectable page previews. PPI is calculated using the same geometry; the actual printer may still scale/clip, so measure final output using actual-size settings.
- Render non-overlapping dip-to-black video transition in timeline preview/export (no clip-duration or audio changes), expose its duration, implement title fade and expose existing tint/highlight/shadow grade parameters. Block unsupported HDR text/dip effects rather than quietly alter HDR output.
- ID Studio now renders print and JPEG output from an independently decoded original, passes a worker-side bitmap loader to native print, and no longer forces small custom ID photos to a minimum 80 px sheet cell. Add three print geometry/page-range tests and one transition timing test. Other overlapping transitions, reverse, PIP, transform animations, chroma key, stabilization, denoise and live video scopes remain pending and are not claimed.
- References: [Custom print documents](https://developer.android.com/training/printing/custom-docs), [PrintDocumentAdapter](https://developer.android.com/reference/android/print/PrintDocumentAdapter).

## Stage 6A — responsive, accessible and reliable workspaces
- Use a shared adaptive layout for photo, print, ID and collage tools, keeping the canvas and reachable controls separate on landscape and constrained screens. Root navigation adapts to a rail. Provide minimum touch targets and accessible descriptions/actions for custom curve, color and reset controls; avoid restarting gesture handlers mid-drag. Remove fake waveform/vectorscope modes.
- Coalesce continuous adjustment history with a 350 ms keyed window; preserve distinct operations and skip identical states. This reduces undo-stack churn without hiding substantive edits.
- Bound diagnostic memory to 400 entries and the asynchronous disk queue to 128 tasks; rotate bounded log files and synchronously capture fatal entries. Sanitize URI, filesystem path, filename, token and email patterns, escape JSON correctly, exclude diagnostics from backup and handle clear/share explicitly. Redaction is best-effort, not a guarantee against arbitrary sensitive strings.
- Avoid competing media playback during editor preview or voice recording, stop editor resources on background/exit, release failed microphone setup, cap voice recording to available timeline duration and prevent export during recording.
- Add privacy/JSON/concurrency, adaptive layout, continuous history and custom ID sizing tests. Real TalkBack, landscape/small-screen visual review and memory/frame performance measurements remain necessary.
- References: [Android backup rules](https://developer.android.com/identity/data/autobackup), [Compose accessibility](https://developer.android.com/develop/ui/compose/accessibility).

## Stage 7A — real Android regression and starter integrity
- Correct seed data for newly created demo projects: use the two actual JPEG assets, supported cut/dip transition and captions; eliminate nonexistent audio, fake beat markers and misleading RAW/4K labels. Existing user projects and saved older demos are preserved and not rewritten.
- Make landscape editing control columns consume remaining height with a weighted scrollable body rather than allocating a fixed panel that can push the export/print footer out of its available space. Update poster tab wording; keep horizontal chip rows scrollable.
- Add instrumented regression tests that encode a real two-clip timeline with a synthetic silent WAV fixture, inspect actual tracks, duration and distinct decoded frames, verify audio-only output and direct trimmed WAV/M4A extraction, and seek forward/back on the real playback controller until both UI and decoder settle. Test real photo pixel changes, JPEG ID dimensions/size/PPI, collage output, and exact PDF page count/size. Add an orientation/navigation test with screenshots of key surfaces. Add a pure regression test for new sample viability.
- Add a separate Android 16 emulator CI job (KVM, explicit software graphics mode), compile instrumentation APK, run connected tests, capture reports/logs/screenshots. Existing unit, build, isolated-ID and lint gates unchanged. Emulator job is not yet verified; it cannot substitute for the physical-phone/driver checklist in [DEVICE_ACCEPTANCE.md](DEVICE_ACCEPTANCE.md).
- Reference: [emulator acceleration](https://developer.android.com/studio/run/emulator-acceleration), [Compose test APIs](https://developer.android.com/reference/kotlin/androidx/compose/ui/test/package-summary).
- First run 51704134854 built the Android instrumentation APK but failed before launching the emulator (`sdkmanager`/`adb` not found). Resolve SDK command-line tools from the installed SDK, add explicit paths across CI steps, and if unavailable use the version-pinned Google archive with a checked digest. No regression tests were executed on Android by that run.
- Release remains gated. Further professional effect implementations, visual audit and hardware-only compatibility require subsequent scoped work; no universal file/codec promise.

## Remaining checks
- CI must pass unchanged unit test, APK build and lint gates. Verify foreground service behavior on the physical phone, and check Stage 3A visual/device behavior in final review.
- On Android 24–32, 33, 34+ and physical target phone test all/partial/denied access, revoke/regrant, large/deep folders, same-name folders, deleted/inaccessible files, cold/warm external opens and mixed shares. A provider can still revoke temporary external access; durable project imports and any reauthorization UI require further review. Folder duration metadata may be unknown until playback; MediaStore supplies duration where available.
- Android references: [Selected Photos Access](https://developer.android.com/about/versions/14/changes/partial-photo-video-access), [shared media](https://developer.android.com/training/data-storage/shared/media), [storage access framework](https://developer.android.com/training/data-storage/shared/documents-files).

- Service acceptance: screen-off playback, app background and recent-task swipe, headset play/pause, seek via system controls, resume UI without duplicate players, sleep timer, queue transition, audio focus and explicit system stop. Private service does not advertise a browsable external media catalog.

- Stage 3A validation run 51639409235 caught one Kotlin Compose nested-scope error (`maxHeight` inside ColumnScope). Capture the constraint in BoxWithConstraints before invoking the inner column; re-run unchanged gates.

- Stage 4A validation run 51640688909 caught the new fitted-letterbox pan regression: vertical pan still used the old viewport-only bound. Correct both axes to use fitted content dimensions; retain the failing regression test and rerun unchanged gates.
