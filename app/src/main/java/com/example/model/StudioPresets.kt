package com.example.model

data class LookPreset(
    val id: String,
    val name: String,
    val category: String,
    val accentColorHex: Long,
    val photoPatch: PhotoEditState,
    val isCustom: Boolean = false
)

object StudioPresets {

    val looks: List<LookPreset> = listOf(
        LookPreset("original", "Original", "Neutral", 0xFF8A8A98, PhotoEditState()),
        LookPreset(
            "kodak_gold", "Amber Film", "Film", 0xFFE8A838,
            PhotoEditState(
                activeLookId = "kodak_gold",
                exposure = 0.12f,
                contrast = 18f,
                shadows = 16f,
                highlights = -18f,
                temperature = 22f,
                tint = 6f,
                vibrance = 18f,
                fade = 14f,
                grain = 18f,
                vignette = 16f,
                shadowsWheel = ColorWheelValue(hue = 38f, saturation = 0.14f),
                highlightsWheel = ColorWheelValue(hue = 48f, saturation = 0.18f)
            )
        ),
        LookPreset(
            "teal_orange", "Cinema T&O", "Cinema", 0xFF3EC4D4,
            PhotoEditState(
                activeLookId = "teal_orange",
                contrast = 26f,
                highlights = -22f,
                shadows = 12f,
                temperature = 10f,
                saturation = 8f,
                vibrance = 22f,
                clarity = 18f,
                vignette = 24f,
                shadowsWheel = ColorWheelValue(hue = 195f, saturation = 0.28f),
                highlightsWheel = ColorWheelValue(hue = 32f, saturation = 0.22f)
            )
        ),
        LookPreset(
            "portra_soft", "Soft Portrait", "Portrait", 0xFFE5B39A,
            PhotoEditState(
                activeLookId = "portra_soft",
                exposure = 0.2f,
                contrast = -8f,
                highlights = -24f,
                shadows = 28f,
                temperature = 10f,
                tint = 10f,
                saturation = -8f,
                vibrance = 14f,
                portraitSmooth = 28f,
                fade = 10f
            )
        ),
        LookPreset(
            "noir_chrome", "Noir 400", "Mono", 0xFFB0B0B8,
            PhotoEditState(
                activeLookId = "noir_chrome",
                contrast = 42f,
                highlights = 14f,
                shadows = -22f,
                saturation = -100f,
                clarity = 28f,
                grain = 34f,
                vignette = 32f,
                fade = 8f
            )
        ),
        LookPreset(
            "silver_matte", "Silver Matte", "Mono", 0xFF8C8C96,
            PhotoEditState(
                activeLookId = "silver_matte",
                contrast = 12f,
                shadows = 26f,
                saturation = -100f,
                fade = 28f,
                grain = 22f
            )
        ),
        LookPreset(
            "nordic_slate", "Nordic Slate", "Moody", 0xFF5B7D9E,
            PhotoEditState(
                activeLookId = "nordic_slate",
                exposure = -0.1f,
                contrast = 20f,
                highlights = -20f,
                shadows = 10f,
                temperature = -26f,
                tint = -4f,
                saturation = -24f,
                clarity = 22f,
                vignette = 22f,
                shadowsWheel = ColorWheelValue(hue = 215f, saturation = 0.2f)
            )
        ),
        LookPreset(
            "velvia_vivid", "Vivid Chrome", "Landscape", 0xFF34C78A,
            PhotoEditState(
                activeLookId = "velvia_vivid",
                contrast = 28f,
                clarity = 26f,
                vibrance = 36f,
                saturation = 22f,
                sharpen = 24f,
                highlights = -12f,
                shadows = 18f
            )
        ),
        LookPreset(
            "tokyo_neon", "Night Neon", "Cinema", 0xFFB388F5,
            PhotoEditState(
                activeLookId = "tokyo_neon",
                exposure = -0.15f,
                contrast = 32f,
                temperature = -18f,
                tint = 28f,
                vibrance = 34f,
                shadowsWheel = ColorWheelValue(hue = 248f, saturation = 0.24f),
                highlightsWheel = ColorWheelValue(hue = 310f, saturation = 0.16f),
                vignette = 26f
            )
        ),
        LookPreset(
            "editorial_clean", "Editorial", "Studio", 0xFFD9D9E3,
            PhotoEditState(
                activeLookId = "editorial_clean",
                exposure = 0.15f,
                contrast = 16f,
                highlights = -16f,
                shadows = 20f,
                clarity = 14f,
                sharpen = 18f,
                saturation = -6f
            )
        ),
        LookPreset(
            "golden_dusk", "Golden Dusk", "Landscape", 0xFFE68A3E,
            PhotoEditState(
                activeLookId = "golden_dusk",
                exposure = 0.08f,
                contrast = 18f,
                temperature = 36f,
                tint = 12f,
                highlights = -28f,
                shadows = 22f,
                vibrance = 24f,
                fade = 6f,
                vignette = 14f
            )
        ),
        LookPreset(
            "vintage_fade", "Matte 1978", "Film", 0xFFC5A87A,
            PhotoEditState(
                activeLookId = "vintage_fade",
                contrast = -10f,
                temperature = 18f,
                saturation = -22f,
                fade = 32f,
                grain = 28f,
                vignette = 20f,
                shadowsWheel = ColorWheelValue(hue = 50f, saturation = 0.15f)
            )
        )
    )

    val socialPresets: List<SocialExportPreset> = listOf(
        SocialExportPreset("ig_reel", "Instagram", "Reel / Story", 1080, 1920, 30, 14, "9:16"),
        SocialExportPreset("ig_post", "Instagram", "Portrait Post", 1080, 1350, 30, 12, "4:5"),
        SocialExportPreset("ig_sq", "Instagram", "Square", 1080, 1080, 30, 10, "1:1"),
        SocialExportPreset("yt_4k", "YouTube", "4K Master", 3840, 2160, 60, 48, "16:9"),
        SocialExportPreset("yt_1080", "YouTube", "1080p HD", 1920, 1080, 30, 16, "16:9"),
        SocialExportPreset("yt_shorts", "YouTube", "Shorts", 1080, 1920, 60, 18, "9:16"),
        SocialExportPreset("tiktok", "TikTok", "HD Vertical", 1080, 1920, 30, 15, "9:16"),
        SocialExportPreset("x_video", "X / Feed", "Landscape HD", 1280, 720, 30, 8, "16:9"),
        SocialExportPreset("cinema_2k", "Cinema", "2.39:1 Scope", 2560, 1072, 24, 30, "2.39:1"),
        SocialExportPreset("master_8k", "Archive", "8K Master", 7680, 4320, 24, 90, "16:9")
    )

    val supportedFormatsSummary: Map<String, List<String>> = mapOf(
        "Photo & RAW" to listOf("JPEG", "PNG (Alpha)", "WebP", "HEIF", "DNG / RAW*", "TIFF*", "GIF", "SVG*"),
        "Video" to listOf("MP4 (H.264/HEVC)", "MOV*", "MKV*", "WebM (VP9)", "AVI*"),
        "Audio" to listOf("AAC / M4A", "MP3", "WAV", "FLAC"),
        "Subtitles & Project" to listOf("SRT", "Kroma JSON Backup")
    )

    fun findLook(id: String): LookPreset = looks.firstOrNull { it.id == id } ?: looks.first()
}
