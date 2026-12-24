package com.example.model

import kotlin.math.abs

enum class StudioDestination {
    HOME,
    PHOTO_EDITOR,
    VIDEO_EDITOR,
    PASSPORT_STUDIO,
    COLLAGE_STUDIO,
    PRINT_STUDIO,
    VIDEO_PLAYER,
    AUDIO_PLAYER,
    AUDIO_EXTRACTOR,
    MEDIA_LIBRARY,
    DIAGNOSTICS,
    PROJECTS,
    SETTINGS
}

enum class WorkspaceMode(val label: String) {
    QUICK("Quick"),
    PRO("Pro")
}

enum class ProjectKind(val label: String) {
    PHOTO("Photo"),
    VIDEO("Video")
}

enum class PhotoFormat(
    val extension: String,
    val mimeType: String,
    val label: String,
    val supportsAlpha: Boolean
) {
    JPEG("jpg", "image/jpeg", "JPEG", false),
    PNG("png", "image/png", "PNG", true),
    WEBP("webp", "image/webp", "WebP", true)
}

enum class VideoCodecOption(val label: String, val mimeType: String) {
    H264("H.264 / AVC", "video/avc"),
    HEVC("H.265 / HEVC", "video/hevc"),
    VP9("VP9 (WebM)", "video/x-vnd.on2.vp9"),
    AV1("AV1", "video/av01")
}

enum class ResolutionPreset(
    val label: String,
    val width: Int,
    val height: Int,
    val badge: String
) {
    HD_720("720p HD", 1280, 720, "HD"),
    FHD_1080("1080p Full HD", 1920, 1080, "FHD"),
    QHD_1440("2K / 1440p", 2560, 1440, "2K"),
    UHD_4K("4K UHD", 3840, 2160, "4K"),
    UHD_8K("8K Master", 7680, 4320, "8K")
}

enum class AspectRatioOption(val label: String, val ratio: Float?) {
    FREE("Free", null),
    ORIGINAL("Original", null),
    R_1_1("1:1", 1f),
    R_4_5("4:5", 4f / 5f),
    R_4_3("4:3", 4f / 3f),
    R_3_2("3:2", 3f / 2f),
    R_16_9("16:9", 16f / 9f),
    R_9_16("9:16", 9f / 16f),
    R_21_9("2.39:1", 2.39f)
}

enum class ColorSpaceOption(val label: String) {
    SRGB("sRGB (SDR)"),
    DISPLAY_P3("Display P3"),
    BT709("Rec. 709 (SDR)"),
    BT2020_HDR("Rec. 2020 / HLG (HDR)")
}

data class SocialExportPreset(
    val id: String,
    val platform: String,
    val title: String,
    val width: Int,
    val height: Int,
    val fps: Int,
    val bitrateMbps: Int,
    val aspectLabel: String
)

data class ExportConfig(
    val isVideo: Boolean = false,
    val photoFormat: PhotoFormat = PhotoFormat.JPEG,
    val photoQuality: Int = 92,
    val photoMaxEdge: Int = 4096,
    val preserveTransparency: Boolean = false,
    val resolution: ResolutionPreset = ResolutionPreset.FHD_1080,
    val fps: Int = 30,
    val bitrateMbps: Int = 16,
    val codec: VideoCodecOption = VideoCodecOption.H264,
    val colorSpace: ColorSpaceOption = ColorSpaceOption.SRGB,
    val hdrEnabled: Boolean = false,
    val exportAudioOnly: Boolean = false,
    val exportGif: Boolean = false,
    val exportSrtSidecar: Boolean = true,
    val aspectRatioLabel: String = "Original",
    val activePresetId: String? = null
)

data class StudioProject(
    val id: String,
    val title: String,
    val kind: ProjectKind,
    val sourceUri: String,
    val sampleDrawableName: String? = null,
    val thumbnailPath: String? = null,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val isAutosaveDirty: Boolean = false,
    val stateJson: String = "",
    val formatTag: String = "RAW/JPEG"
)

data class DeviceCapabilities(
    val maxVideoWidth: Int = 3840,
    val maxVideoHeight: Int = 2160,
    val supportedVideoCodecs: List<String> = emptyList(),
    val supportedAudioEncoders: List<String> = emptyList(),
    val supportsHevcEncode: Boolean = false,
    val supportsAv1Encode: Boolean = false,
    val supports8kEncode: Boolean = false,
    val supports4kEncode: Boolean = true,
    val supportsHdr: Boolean = false,
    val availableStorageBytes: Long = 0L,
    val totalStorageBytes: Long = 0L,
    val deviceRamMb: Long = 0L
) {
    val availableStorageGb: Float get() = availableStorageBytes / (1024f * 1024f * 1024f)
    val lowStorageWarning: Boolean get() = availableStorageBytes in 1L..(500L * 1024L * 1024L)
}

fun formatTimecode(ms: Long, fps: Int = 30): String {
    val safeMs = ms.coerceAtLeast(0L)
    val totalSeconds = safeMs / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    val frames = ((safeMs % 1000L) * fps / 1000L).toInt().coerceIn(0, (fps - 1).coerceAtLeast(0))
    return if (hours > 0) {
        "%02d:%02d:%02d:%02d".format(hours, minutes, seconds, frames)
    } else {
        "%02d:%02d:%02d".format(minutes, seconds, frames)
    }
}

fun formatDurationShort(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
    val m = totalSeconds / 60L
    val s = totalSeconds % 60L
    val tenths = (abs(ms) % 1000L) / 100L
    return "%02d:%02d.%d".format(m, s, tenths)
}
