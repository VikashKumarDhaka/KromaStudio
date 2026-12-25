# Consolidated Android acceptance — KromaStudio Review

**Install only a verified final review artifact** after the PR gates and device-regression gate are green. Review builds use a separate application ID, so they do not overwrite production. Never uninstall production to bypass signing or installation issues. Back up projects before deleting any review instance.

| Test area | Acceptance outcome |
|---|---|
| Initial launch | No crash, clear Studio / Media / Projects / Settings navigation, existing projects intact. |
| Portrait / landscape | Automatic/forced orientation correct; title, media, timeline and controls never overlap; keyboard, gesture nav, large display/font sizes and system bars supported. |
| Open with / Share | From Files, Gallery, messaging, choose KromaStudio for supported photo/video/audio; cold and warm open; multiple-file and external edit; clear recovery after URI permission denial/revocation. |
| Library | All/partial/denied access, folders with subfolders, recent, search, sort, favorites, same-name files, inaccessible/deleted/regranted storage, queues continue in correct order. |
| Player seeking | Use local H.264/AAC MP4, HEVC device-supported MP4, MKV/WebM where supported, VFR/long-GOP, 3+ minute clip, corrupt and unseekable files. Repeatedly seek +10 sec, back, drag rapidly, seek zero, end, switch files, resume and restart. Never silently restart at zero after a failed seek; provide recovery/error. |
| Player controls | Tracks, subtitles, speed, rotation, fit/zoom, PiP, play as audio, queue, repeat/shuffle, bookmarks, sleep timer, equalizer where supported, headset/system controls and screen-off/background playback. |
| Photos | Pinch/zoom/pan/double tap, retouch, curves, crop/rotation/EXIF, transparency and export, undo/redo, overlays, open large image without OOM, compare preview to output. |
| ID photo | Preset/custom mm/in/px, aspect/crop/background, export size/PPI and multi-copy print grid. Check dimensions externally; no guarantee of authority acceptance. |
| Print/frame | Frame/physical dimensions, mat, fit/fill/stretch, gesture transform vs sheet zoom, oversize prevention, tile pages all match and printer actual-size settings; measure with ruler. |
| Collage | Multiple photos, layouts, spacing, corner/background, individual pan/zoom/rotate, replace/reorder, exported dimensions and crop; no source overwrite. |
| Video editor | Multiple clips, split/trim/reorder/duplicate, speed, mute, freeze, title/captions, color, audio trim/start/fade/EQ. Verify real decoded preview and re-open encoded result, not just controls or metadata. |
| Export | AAC/audio-only and video; progress/cancel/retry, selected settings and actual container/codec, insufficient storage, unsupported encoders, preview/output consistency, verify no silent fallback or partial gallery file. |
| Diagnostics | Reproduce seek errors; log contains meaningful cause and timestamp; no exposed URI, email, token or filename in copied/shared test report; clearing only diagnostics. |
| Accessibility / stability | TalkBack focus/labels, large text, 48dp targets, repeated gestures, low-memory/rotation/background, app reopen, concurrent work prevention and no data loss. |

## Evidence and limits
Record device model, Android version, review commit and CI run, media MIME/container/codecs, reproduction steps, expected vs actual, and redacted diagnostics. CI verifies only the tested configurations; Android device codecs, HDR, streams, document providers and printer support vary. Unimplemented advanced effects (including reverse, overlap transitions other than the non-overlapping dip-to-black, PIP/keyframe compositing, stabilization, chroma key, motion/background blur, noise reduction, auto ducking and live video scopes) must remain explicitly tracked, not represented as verified controls.
