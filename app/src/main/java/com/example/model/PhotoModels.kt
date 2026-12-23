package com.example.model

enum class BlendModeOption(val label: String) {
    NORMAL("Normal"),
    MULTIPLY("Multiply"),
    SCREEN("Screen"),
    OVERLAY("Overlay"),
    SOFT_LIGHT("Soft Light"),
    HARD_LIGHT("Hard Light"),
    DARKEN("Darken"),
    LIGHTEN("Lighten"),
    DIFFERENCE("Difference")
}

enum class CurveChannel(val label: String) {
    LUMA("RGB"),
    RED("R"),
    GREEN("G"),
    BLUE("B")
}

enum class HslChannel(val label: String, val centerHue: Float) {
    RED("Red", 0f),
    ORANGE("Orange", 30f),
    YELLOW("Yellow", 60f),
    GREEN("Green", 120f),
    AQUA("Aqua", 180f),
    BLUE("Blue", 225f),
    PURPLE("Purple", 275f),
    MAGENTA("Magenta", 320f)
}

enum class PhotoToolTab(val label: String, val proOnly: Boolean = false) {
    ADJUST("Adjust", false),
    LOOKS("Looks", false),
    CURVES("Curves", true),
    HSL("HSL", true),
    GRADE("Grade", true),
    CROP("Transform", false),
    LAYERS("Layers", true),
    ENHANCE("Enhance", false),
    RETOUCH("Retouch", true),
    TEXT("Text", false),
    FRAME("Frame", false)
}

data class CurvePoint(val x: Float, val y: Float)

data class HslShift(
    val hueShift: Float = 0f,      // -30..+30 deg
    val saturation: Float = 0f,    // -100..+100
    val luminance: Float = 0f      // -100..+100
)

data class ColorWheelValue(
    val hue: Float = 0f,           // 0..360
    val saturation: Float = 0f,    // 0..1
    val luminance: Float = 0f      // -1..+1
)

data class StrokePoint(val x: Float, val y: Float)

data class DrawStroke(
    val id: String,
    val points: List<StrokePoint>, // normalized 0..1 on image
    val colorArgb: Long,
    val widthNorm: Float = 0.012f,
    val opacity: Float = 1f,
    val isEraser: Boolean = false
)

data class HealSpot(
    val id: String,
    val x: Float,          // normalized 0..1 target center
    val y: Float,
    val radiusNorm: Float = 0.035f,
    val sourceOffsetX: Float = 0.08f,
    val sourceOffsetY: Float = -0.04f
)

data class TextOverlayItem(
    val id: String,
    val text: String,
    val x: Float = 0.5f,          // normalized 0..1
    val y: Float = 0.82f,
    val scale: Float = 1f,
    val rotationDeg: Float = 0f,
    val colorArgb: Long = 0xFFFFFFFF,
    val backgroundArgb: Long = 0x00000000,
    val fontStyle: String = "Sans", // Sans, Display, Mono
    val opacity: Float = 1f,
    val shadow: Boolean = true
)

data class EditorLayer(
    val id: String,
    val name: String,
    val type: String, // "IMAGE", "ADJUSTMENT", "TEXT", "GRADIENT"
    val visible: Boolean = true,
    val opacity: Float = 1f,
    val blendMode: BlendModeOption = BlendModeOption.NORMAL,
    val locked: Boolean = false,
    val tintColorArgb: Long = 0xFF332820,
    val maskInverted: Boolean = false
)

data class CropTransformState(
    val aspectRatio: AspectRatioOption = AspectRatioOption.ORIGINAL,
    val cropLeft: Float = 0f,
    val cropTop: Float = 0f,
    val cropRight: Float = 1f,
    val cropBottom: Float = 1f,
    val rotationDeg: Float = 0f,       // fine straighten -45..+45
    val quarterTurns: Int = 0,         // 0, 1, 2, 3 (90 deg steps)
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
    val perspectiveH: Float = 0f,      // -1..+1 horizontal keystone
    val perspectiveV: Float = 0f,      // -1..+1 vertical keystone
    val lensDistortion: Float = 0f     // -1..+1 barrel/pincushion
)

data class FrameStyleState(
    val widthPercent: Float = 0f,      // 0..15%
    val colorArgb: Long = 0xFFECECF1,
    val cornerRadiusPercent: Float = 0f,
    val shadowIntensity: Float = 0f
)

data class PhotoEditState(
    // Core Tone & Light
    val exposure: Float = 0f,          // -2..+2 EV
    val contrast: Float = 0f,          // -100..+100
    val highlights: Float = 0f,        // -100..+100
    val shadows: Float = 0f,           // -100..+100
    val whites: Float = 0f,            // -100..+100
    val blacks: Float = 0f,            // -100..+100

    // Color & White Balance
    val temperature: Float = 0f,       // -100..+100
    val tint: Float = 0f,              // -100..+100
    val vibrance: Float = 0f,          // -100..+100
    val saturation: Float = 0f,        // -100..+100

    // Detail, Optics & Film
    val clarity: Float = 0f,           // -100..+100
    val sharpen: Float = 0f,           // 0..100
    val denoise: Float = 0f,           // 0..100
    val grain: Float = 0f,             // 0..100
    val vignette: Float = 0f,          // -100..+100
    val fade: Float = 0f,              // 0..100

    // Intelligent Offline Processing
    val autoEnhanceEnabled: Boolean = false,
    val portraitSmooth: Float = 0f,    // 0..100
    val deblurAmount: Float = 0f,      // 0..100
    val upscale2x: Boolean = false,
    val removeBackground: Boolean = false,
    val bgTolerance: Float = 0.28f,    // 0.05..0.65
    val bgReplacementColorArgb: Long = 0x00000000, // 0 = transparent checkerboard

    // Color Grading & Curves
    val activeLookId: String = "original",
    val lookIntensity: Float = 1f,
    val lumaCurve: List<CurvePoint> = defaultCurve(),
    val redCurve: List<CurvePoint> = defaultCurve(),
    val greenCurve: List<CurvePoint> = defaultCurve(),
    val blueCurve: List<CurvePoint> = defaultCurve(),
    val hslAdjustments: Map<String, HslShift> = emptyMap(),
    val shadowsWheel: ColorWheelValue = ColorWheelValue(),
    val midtonesWheel: ColorWheelValue = ColorWheelValue(),
    val highlightsWheel: ColorWheelValue = ColorWheelValue(),

    // Geometry, Layers, Overlays
    val transform: CropTransformState = CropTransformState(),
    val layers: List<EditorLayer> = defaultLayers(),
    val textOverlays: List<TextOverlayItem> = emptyList(),
    val drawStrokes: List<DrawStroke> = emptyList(),
    val healSpots: List<HealSpot> = emptyList(),
    val frame: FrameStyleState = FrameStyleState(),
    val doubleExposureOpacity: Float = 0f,
    val doubleExposureBlend: BlendModeOption = BlendModeOption.SCREEN,

    // Double-check flags
    val rawLinearBoost: Boolean = false
) {
    fun hasAnyEdits(): Boolean = this != PhotoEditState()
}

fun defaultCurve(): List<CurvePoint> = listOf(
    CurvePoint(0f, 0f),
    CurvePoint(0.25f, 0.25f),
    CurvePoint(0.5f, 0.5f),
    CurvePoint(0.75f, 0.75f),
    CurvePoint(1f, 1f)
)

fun defaultLayers(): List<EditorLayer> = listOf(
    EditorLayer(id = "layer_base", name = "Base Media", type = "IMAGE", visible = true, opacity = 1f),
    EditorLayer(id = "layer_grade", name = "Color Grade", type = "ADJUSTMENT", visible = true, opacity = 1f, blendMode = BlendModeOption.NORMAL),
    EditorLayer(id = "layer_atmos", name = "Atmospheric Glow", type = "GRADIENT", visible = false, opacity = 0.35f, blendMode = BlendModeOption.SCREEN, tintColorArgb = 0xFFE8A838)
)

data class HistogramData(
    val red: FloatArray = FloatArray(64),
    val green: FloatArray = FloatArray(64),
    val blue: FloatArray = FloatArray(64),
    val luma: FloatArray = FloatArray(64),
    val clippedShadowsPct: Float = 0f,
    val clippedHighlightsPct: Float = 0f
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is HistogramData) return false
        return red.contentEquals(other.red) &&
            green.contentEquals(other.green) &&
            blue.contentEquals(other.blue) &&
            luma.contentEquals(other.luma)
    }

    override fun hashCode(): Int {
        var result = red.contentHashCode()
        result = 31 * result + green.contentHashCode()
        result = 31 * result + blue.contentHashCode()
        result = 31 * result + luma.contentHashCode()
        return result
    }
}
