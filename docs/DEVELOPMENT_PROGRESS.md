# KromaStudio development progress — 24 December 2026

Active isolated review branch: `codex/stage-1-playback-reliability`, PR #2. Main and production signing are not modified. See [baseline](DEVELOPMENT_BASELINE.md) for requirements and starting evidence.

| Stage | State |
|---|---|
| 0 | Review pipeline and lint gate passed (run 51630685549). |
| 1 | Playback seek/queue regressions and review build passed (run 51632550262); physical playback not yet verified. |
| 2 | Increment 2A passed all automated gates (run 51637492489). Increment 2B implemented below; CI and physical verification pending. |
| 3 | Pending: original app-wide interaction hierarchy, navigation and full playback interface. |
| 4 | Pending: responsive photo, print, frame and collage transforms, accurate preview/output. |
| 5 | Pending: auditing and fixing photo/video/audio editing and exports against real output. |
| 6 | Pending: performance, accessibility, diagnostics, compatibility and resource ownership. |
| 7 | Pending: integrated regression and device acceptance checklist, single isolated review APK. |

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

## Remaining checks
- CI must pass unchanged unit test, APK build and lint gates. Verify foreground service behavior on the physical phone; then tackle Stage 3.
- On Android 24–32, 33, 34+ and physical target phone test all/partial/denied access, revoke/regrant, large/deep folders, same-name folders, deleted/inaccessible files, cold/warm external opens and mixed shares. A provider can still revoke temporary external access; durable project imports and any reauthorization UI require further review. Folder duration metadata may be unknown until playback; MediaStore supplies duration where available.
- Android references: [Selected Photos Access](https://developer.android.com/about/versions/14/changes/partial-photo-video-access), [shared media](https://developer.android.com/training/data-storage/shared/media), [storage access framework](https://developer.android.com/training/data-storage/shared/documents-files).

- Service acceptance: screen-off playback, app background and recent-task swipe, headset play/pause, seek via system controls, resume UI without duplicate players, sleep timer, queue transition, audio focus and explicit system stop. Private service does not advertise a browsable external media catalog.
