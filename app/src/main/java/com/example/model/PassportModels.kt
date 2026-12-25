package com.example.model

import kotlin.math.roundToInt

enum class DimensionUnit(val label: String) {
    MM("mm"),
    CM("cm"),
    IN("in"),
    PX("px")
}

data class PassportPreset(
    val id: String,
    val region: String,
    val documentType: String,
    val widthMm: Float,
    val heightMm: Float,
    val defaultPpi: Int = 300,
    val recommendedBgArgb: Long = 0xFFFFFFFFL,
    val maxFileSizeKb: Int? = null,
    val headRatioMin: Float = 0.50f,
    val headRatioMax: Float = 0.72f,
    val complianceNote: String
) {
    fun widthPx(ppi: Int = defaultPpi): Int = ((widthMm / 25.4f) * ppi).roundToInt().coerceAtLeast(1)
    fun heightPx(ppi: Int = defaultPpi): Int = ((heightMm / 25.4f) * ppi).roundToInt().coerceAtLeast(1)
}

data class PassportValidationCheck(
    val id: String,
    val label: String,
    val detail: String,
    val passed: Boolean,
    val isWarning: Boolean = false
)

data class PassportStudioState(
    val presetId: String = "us_passport",
    val customWidth: Float = 50.8f,
    val customHeight: Float = 50.8f,
    val customUnit: DimensionUnit = DimensionUnit.MM,
    val ppi: Int = 300,
    val bgColorArgb: Long = 0xFFFFFFFFL,
    val removeBackground: Boolean = false,
    val bgTolerance: Float = 0.24f,
    val complianceStrictMode: Boolean = true,
    val brightnessBoost: Float = 0f,    // -0.5..+0.5 EV (subtle lighting balance)
    val zoom: Float = 1f,
    val panX: Float = 0f,               // normalized -0.4..+0.4
    val panY: Float = 0f,
    val rotationDeg: Float = 0f,
    val targetMaxKb: Int = 0,           // 0 = max quality, else compress under KB target
    val showGuides: Boolean = true,
    val sheetPaperId: String = "4x6",
    val sheetCopies: Int = 4,
    val showCutMarks: Boolean = true
)

object PassportPresets {
    val all: List<PassportPreset> = listOf(
        PassportPreset(
            id = "us_passport", region = "USA", documentType = "Passport / Visa",
            widthMm = 50.8f, heightMm = 50.8f, defaultPpi = 300,
            recommendedBgArgb = 0xFFFFFFFFL, maxFileSizeKb = 240,
            headRatioMin = 0.50f, headRatioMax = 0.69f,
            complianceNote = "2×2 in (51×51 mm), plain white/off-white background, neutral expression. Verify latest U.S. Dept. of State rules before submission."
        ),
        PassportPreset(
            id = "india_passport", region = "India", documentType = "Passport / OCI / Visa",
            widthMm = 50.8f, heightMm = 50.8f, defaultPpi = 300,
            recommendedBgArgb = 0xFFFFFFFFL, maxFileSizeKb = 300,
            headRatioMin = 0.50f, headRatioMax = 0.70f,
            complianceNote = "2×2 in (51×51 mm) square, plain light background, even lighting without shadows."
        ),
        PassportPreset(
            id = "india_pan_exam", region = "India", documentType = "Exam / Recruitment ID",
            widthMm = 35f, heightMm = 45f, defaultPpi = 300,
            recommendedBgArgb = 0xFFFFFFFFL, maxFileSizeKb = 50,
            complianceNote = "3.5×4.5 cm standard application size. Many portals require 20–50 KB JPEG."
        ),
        PassportPreset(
            id = "schengen_eu", region = "EU / Schengen", documentType = "Biometric Passport / Visa",
            widthMm = 35f, heightMm = 45f, defaultPpi = 300,
            recommendedBgArgb = 0xFFE8EAEDL,
            headRatioMin = 0.70f, headRatioMax = 0.80f,
            complianceNote = "35×45 mm, neutral light-gray/white background, eyes open and facing camera."
        ),
        PassportPreset(
            id = "uk_passport", region = "UK", documentType = "Passport / Driving",
            widthMm = 35f, heightMm = 45f, defaultPpi = 300,
            recommendedBgArgb = 0xFFE6E6E6L, maxFileSizeKb = 10000,
            headRatioMin = 0.64f, headRatioMax = 0.76f,
            complianceNote = "35×45 mm, plain cream or light-gray background, no digital alterations."
        ),
        PassportPreset(
            id = "canada_passport", region = "Canada", documentType = "Passport",
            widthMm = 50f, heightMm = 70f, defaultPpi = 300,
            recommendedBgArgb = 0xFFFFFFFFL,
            headRatioMin = 0.44f, headRatioMax = 0.51f,
            complianceNote = "50×70 mm, plain white/light background, head 31–36 mm chin to crown."
        ),
        PassportPreset(
            id = "australia_passport", region = "Australia", documentType = "Passport",
            widthMm = 35f, heightMm = 45f, defaultPpi = 300,
            recommendedBgArgb = 0xFFFFFFFFL,
            headRatioMin = 0.71f, headRatioMax = 0.80f,
            complianceNote = "35–40 mm wide × 45–50 mm high, plain light background."
        ),
        PassportPreset(
            id = "china_visa", region = "China", documentType = "Visa / Passport",
            widthMm = 33f, heightMm = 48f, defaultPpi = 300,
            recommendedBgArgb = 0xFFFFFFFFL, maxFileSizeKb = 120,
            complianceNote = "33×48 mm, pure white background, head 28–33 mm high."
        ),
        PassportPreset(
            id = "japan_visa", region = "Japan", documentType = "Passport / Visa",
            widthMm = 35f, heightMm = 45f, defaultPpi = 300,
            recommendedBgArgb = 0xFFFFFFFFL,
            complianceNote = "35×45 mm (or 45×45 mm for some visas), plain white background."
        ),
        PassportPreset(
            id = "uae_id", region = "UAE", documentType = "Visa / Emirates ID",
            widthMm = 43f, heightMm = 55f, defaultPpi = 300,
            recommendedBgArgb = 0xFFFFFFFFL,
            complianceNote = "43×55 mm (or 35×45 mm for some portals), pure white background."
        ),
        PassportPreset(
            id = "custom_id", region = "Custom", documentType = "Custom Dimension",
            widthMm = 35f, heightMm = 45f, defaultPpi = 300,
            recommendedBgArgb = 0xFFFFFFFFL,
            complianceNote = "Set exact mm, cm, inches, or pixel dimensions and PPI below."
        )
    )

    fun find(id: String): PassportPreset = all.firstOrNull { it.id == id } ?: all.first()

    fun toMm(value: Float, unit: DimensionUnit, ppi: Int): Float = when (unit) {
        DimensionUnit.MM -> value
        DimensionUnit.CM -> value * 10f
        DimensionUnit.IN -> value * 25.4f
        DimensionUnit.PX -> (value / ppi.coerceAtLeast(72)) * 25.4f
    }

    fun fromMm(value: Float, unit: DimensionUnit, ppi: Int): Float = when (unit) {
        DimensionUnit.MM -> value
        DimensionUnit.CM -> value / 10f
        DimensionUnit.IN -> value / 25.4f
        DimensionUnit.PX -> value / 25.4f * ppi.coerceAtLeast(72)
    }
}
