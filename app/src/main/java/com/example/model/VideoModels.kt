package com.example.model

enum class TransitionType(val label: String) {
    NONE("Cut"),
    CROSS_DISSOLVE("Dissolve"),
    DIP_TO_BLACK("Dip Black"),
    SLIDE_LEFT("Slide L"),
    ZOOM_IN("Zoom"),
    BLUR_FADE("Focus Fade")
}

enum class SpeedRampPreset(val label: String, val speedMultiplier: Float) {
    LINEAR_0_25("0.25×", 0.25f),
    LINEAR_0_5("0.5×", 0.5f),
    NORMAL("1.0×", 1.0f),
    FAST_1_5("1.5×", 1.5f),
    FAST_2("2.0×", 2.0f),
    FAST_4("4.0×", 4.0f),
    MONTAGE("Montage", 1.8f),
    HERO("Hero Ramp", 0.6f)
}

enum class VideoToolTab(val label: String, val proOnly: Boolean = false) {
    EDIT("Edit", false),
    SPEED("Speed", false),
    COLOR("Color", false),
    TRANSITION("Transitions", false),
    OVERLAY("PIP / FX", true),
    KEYFRAME("Keyframes", true),
    CAPTIONS("Captions", false),
    AUDIO("Audio & EQ", false),
    SCOPES("Scopes", true)
}

enum class ScopeMode(val label: String) {
    HISTOGRAM("Histogram"),
    WAVEFORM("Waveform"),
    VECTORSCOPE("Vectorscope")
}

data class KeyframePoint(
    val id: String,
    val timeMs: Long,
    val scale: Float = 1f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val rotationDeg: Float = 0f,
    val opacity: Float = 1f,
    val easing: String = "EaseInOut" // Linear, EaseIn, EaseOut, EaseInOut
)

data class VideoClipItem(
    val id: String,
    val name: String,
    val sourceUri: String,
    val sampleDrawableName: String? = null,
    val sourceDurationMs: Long,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = sourceDurationMs,
    val speed: Float = 1f,
    val speedRamp: SpeedRampPreset = SpeedRampPreset.NORMAL,
    val isReversed: Boolean = false,
    val isFreezeFrame: Boolean = false,
    val freezeAtMs: Long = 0L,
    val volume: Float = 1f,
    val isMuted: Boolean = false,
    val transitionIn: TransitionType = TransitionType.NONE,
    val transitionDurationMs: Long = 500L,
    val trackIndex: Int = 0, // 0 = Main Video, 1 = PIP/Overlay
    val chromaKeyEnabled: Boolean = false,
    val chromaKeyColorArgb: Long = 0xFF00C853,
    val chromaKeySimilarity: Float = 0.32f,
    val stabilizationEnabled: Boolean = false,
    val autoReframeAspect: AspectRatioOption = AspectRatioOption.ORIGINAL,
    val keyframes: List<KeyframePoint> = emptyList(),
    val opacity: Float = 1f
) {
    val effectiveDurationMs: Long
        get() = if (isFreezeFrame) 2000L
        else ((trimEndMs - trimStartMs).coerceAtLeast(100L) / speed.coerceIn(0.1f, 8f)).toLong()
}

data class AudioTrackItem(
    val id: String,
    val name: String,
    val sourceUri: String,
    val isVoiceover: Boolean = false,
    val startMs: Long = 0L,
    val durationMs: Long = 5000L,
    val volume: Float = 0.85f,
    val fadeInMs: Long = 200L,
    val fadeOutMs: Long = 400L,
    val isMuted: Boolean = false,
    val noiseReduction: Float = 0f,    // 0..100
    val autoDucking: Boolean = false,
    val beatSyncMarkersMs: List<Long> = emptyList(),
    val sourceDurationMs: Long = durationMs,
    val sourceStartMs: Long = 0L
)

data class SubtitleCue(
    val id: String,
    val index: Int,
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val stylePreset: String = "Clean", // Clean, Cinema, BoldYellow, Karaoke
    val language: String = "en"
)

data class EqualizerState(
    val band60Hz: Float = 0f,   // -12..+12 dB
    val band230Hz: Float = 0f,
    val band910Hz: Float = 0f,
    val band3_6kHz: Float = 0f,
    val band14kHz: Float = 0f
)

data class VideoColorGrade(
    val exposure: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val temperature: Float = 0f,
    val tint: Float = 0f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val vignette: Float = 0f,
    val denoise: Float = 0f,
    val activeLookId: String = "original"
)

data class VideoProjectState(
    val clips: List<VideoClipItem> = emptyList(),
    val overlayClips: List<VideoClipItem> = emptyList(),
    val audioTracks: List<AudioTrackItem> = emptyList(),
    val subtitles: List<SubtitleCue> = emptyList(),
    val colorGrade: VideoColorGrade = VideoColorGrade(),
    val equalizer: EqualizerState = EqualizerState(),
    val aspectRatio: AspectRatioOption = AspectRatioOption.R_16_9,
    val targetFps: Int = 30,
    val magneticSnapping: Boolean = true,
    val rippleEdit: Boolean = true,
    val backgroundBlur: Float = 0f,
    val motionBlurAmount: Float = 0f,
    val masterVolume: Float = 1f,
    val titleOverlayText: String = "",
    val titleAnimation: String = "Fade"
) {
    val totalDurationMs: Long
        get() = clips.sumOf { it.effectiveDurationMs }.coerceAtLeast(1000L)
}
