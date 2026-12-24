package com.example.model

enum class PlaybackMode(val label: String) {
    VIDEO("Video"),
    AUDIO_ONLY("Play as Audio")
}

enum class RepeatModeOption(val label: String) {
    OFF("Off"),
    ONE("One"),
    ALL("All")
}

enum class PlayerAspectMode(val label: String) {
    FIT("Fit"),
    FILL("Fill"),
    STRETCH("Stretch"),
    ORIGINAL("Original"),
    R_16_9("16:9"),
    R_4_3("4:3")
}

enum class PlayerOrientationMode(val label: String) {
    AUTO_VIDEO("Auto Video"),
    DEVICE("Device"),
    PORTRAIT("Portrait"),
    LANDSCAPE("Landscape"),
    LOCKED("Locked")
}

enum class AudioExportFormat(val extension: String, val label: String, val mimeType: String) {
    M4A_COPY("m4a", "M4A (Stream Copy / AAC)", "audio/mp4"),
    WAV_PCM("wav", "WAV (Lossless PCM)", "audio/wav")
}

data class AudioTrackOption(
    val id: String,
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val language: String,
    val channels: Int,
    val selected: Boolean
)

data class MediaTechnicalInfo(
    val containerMime: String = "",
    val videoCodec: String = "",
    val audioCodec: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val rotationDeg: Int = 0,
    val fps: Float = 0f,
    val bitrateKbps: Int = 0,
    val videoDecoder: String = "",
    val audioDecoder: String = "",
    val isSeekable: Boolean = true,
    val displayAspectRatio: Float = 0f,
    val displayWidth: Int = 0,
    val displayHeight: Int = 0
) {
    val summary: String
        get() = buildList {
            if (width > 0 && height > 0) add("${width}×${height}")
            if (fps > 0f) add("${"%.1f".format(fps)} fps")
            if (videoCodec.isNotBlank()) add(videoCodec)
            if (audioCodec.isNotBlank()) add(audioCodec)
            if (!isSeekable) add("Non-seekable")
        }.joinToString(" · ").ifBlank { "Probing…" }
}

data class MediaTrackItem(
    val id: String,
    val title: String,
    val artist: String = "Local Media",
    val uri: String,
    val isVideo: Boolean = false,
    val durationMs: Long = 0L,
    val isFavorite: Boolean = false,
    val lastPositionMs: Long = 0L,
    val folderLabel: String = "Library",
    val sizeBytes: Long = 0L,
    val dateAddedMs: Long = 0L,
    val mimeType: String = "",
    val bookmarksMs: List<Long> = emptyList(),
    val sampleDrawableName: String? = null,
    /** Stable discovery source: folder tree URI, device collection key, or empty for imported items. */
    val librarySource: String = ""
)

data class LyricLine(
    val timeMs: Long,
    val text: String
)

data class EqPreset(
    val id: String,
    val name: String,
    val bandsDb: List<Float> // 5 bands: 60Hz, 230Hz, 910Hz, 3.6kHz, 14kHz
)

object AudioEqPresets {
    val all: List<EqPreset> = listOf(
        EqPreset("flat", "Flat", listOf(0f, 0f, 0f, 0f, 0f)),
        EqPreset("bass", "Deep Bass", listOf(6f, 4f, 0f, 0.5f, 1.5f)),
        EqPreset("vocal", "Vocal / Podcast", listOf(-2f, -1f, 4f, 3.5f, 1f)),
        EqPreset("cinema", "Cinema", listOf(4.5f, 1.5f, 0f, 2.5f, 4f)),
        EqPreset("acoustic", "Acoustic", listOf(2f, 2.5f, 1.5f, 2f, 3f)),
        EqPreset("rock", "Rock", listOf(4f, 2f, -1f, 2.5f, 4f)),
        EqPreset("night", "Late Night", listOf(-3f, 1f, 2.5f, 0f, -2f))
    )
}

data class AudioExtractionJob(
    val id: String,
    val sourceUri: String,
    val sourceTitle: String,
    val format: AudioExportFormat = AudioExportFormat.M4A_COPY,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 0L,
    val volumeGain: Float = 1f,
    val normalize: Boolean = false,
    val fadeInMs: Long = 0L,
    val fadeOutMs: Long = 0L,
    val status: String = "Ready",
    val progress: Float = 0f,
    val outputPath: String? = null,
    val outputSizeBytes: Long = 0L
)

/**
 * Pure, testable seek-target validator that prevents clamping valid seeks to 0ms when duration is unknown/unset.
 */
object SeekPolicy {
    fun resolveSafeTargetMs(
        requestedMs: Long,
        knownDurationMs: Long,
        isSeekable: Boolean,
        fallbackPositionMs: Long
    ): Long? {
        if (!isSeekable) return null
        val nonNegative = requestedMs.coerceAtLeast(0L)
        return when {
            knownDurationMs > 0L -> nonNegative.coerceAtMost(knownDurationMs)
            fallbackPositionMs >= 0L -> nonNegative // Allow seeking forward/back even while duration is still probing
            else -> nonNegative
        }
    }

    fun isTransientResetToZero(
        reportedPositionMs: Long,
        previousValidPositionMs: Long,
        pendingSeekTargetMs: Long?
    ): Boolean {
        if (pendingSeekTargetMs == null) return false
        return pendingSeekTargetMs > 1500L && reportedPositionMs <= 250L && previousValidPositionMs > 1000L
    }
}
