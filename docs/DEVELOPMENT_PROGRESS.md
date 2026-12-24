# KromaStudio development progress — 24 December 2026

Active isolated review branch: `codex/stage-1-playback-reliability`, PR #2. Main and production signing are not modified. See [baseline](DEVELOPMENT_BASELINE.md) for requirements and starting evidence.

| Stage | State |
|---|---|
| 0 | Review pipeline and lint gate passed (run 51630685549). |
| 1 | Playback seek/queue regressions and review build passed (run 51632550262); physical playback not yet verified. |
| 2 | Increment 2A implemented below; CI and device verification pending. Background media service still pending. |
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

## Remaining checks
- CI must pass unchanged unit test, APK build and lint gates. Then tackle stage 2B: foreground Media3 session service and ownership.
- On Android 24–32, 33, 34+ and physical target phone test all/partial/denied access, revoke/regrant, large/deep folders, same-name folders, deleted/inaccessible files, cold/warm external opens and mixed shares. A provider can still revoke temporary external access; durable project imports and any reauthorization UI require further review. Folder duration metadata may be unknown until playback; MediaStore supplies duration where available.
- Android references: [Selected Photos Access](https://developer.android.com/about/versions/14/changes/partial-photo-video-access), [shared media](https://developer.android.com/training/data-storage/shared/media), [storage access framework](https://developer.android.com/training/data-storage/shared/documents-files).
