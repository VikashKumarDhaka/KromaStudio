package com.example.model

/** Bundled JPEG images form a real, silent sample timeline. No missing audio or fabricated codec metadata. */
internal fun starterVideoProject(): VideoProjectState = VideoProjectState(
    clips = listOf(
        VideoClipItem(
            id = "clip_1", name = "Coastal study", sourceUri = "",
            sampleDrawableName = "img_sample_editorial", sourceDurationMs = 6000L
        ),
        VideoClipItem(
            id = "clip_2", name = "Portrait study", sourceUri = "",
            sampleDrawableName = "img_sample_portrait", sourceDurationMs = 5000L,
            transitionIn = TransitionType.DIP_TO_BLACK
        )
    ),
    subtitles = listOf(
        SubtitleCue("sub_1", 1, 500L, 3200L, "Coastal study"),
        SubtitleCue("sub_2", 2, 6200L, 9400L, "Portrait study")
    ),
    aspectRatio = AspectRatioOption.R_16_9
)
