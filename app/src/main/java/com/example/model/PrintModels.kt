package com.example.model

enum class PrintFitMode(val label: String) {
    FIT("Fit"),
    FILL("Fill / Crop"),
    BORDERLESS("Borderless"),
    STRETCH("Stretch")
}

data class PrintPaperSize(
    val id: String,
    val label: String,
    val widthMm: Float,
    val heightMm: Float,
    val category: String // "Photo", "Frame", "Document"
) {
    val widthInches: Float get() = widthMm / 25.4f
    val heightInches: Float get() = heightMm / 25.4f
    val widthPoints: Int get() = (widthInches * 72f).toInt().coerceAtLeast(72)
    val heightPoints: Int get() = (heightInches * 72f).toInt().coerceAtLeast(72)
}

data class PrintStudioState(
    val sourceUri: String = "",
    val sampleDrawableName: String? = "img_sample_editorial",
    val paperId: String = "a4",
    val frameId: String = "5x7",
    val landscape: Boolean = false,
    val fitMode: PrintFitMode = PrintFitMode.FIT,
    val targetPpi: Int = 300,
    val mattingMm: Float = 10f,
    val bleedMm: Float = 3f,
    val showSafeArea: Boolean = true,
    val showCutMarks: Boolean = true,
    val copiesPerSheet: Int = 1,
    val tiledCols: Int = 1,
    val tiledRows: Int = 1,
    val matColorArgb: Long = 0xFFFFFFFFL,
    // Independent photo transform inside the physical frame (never alters paper size)
    val photoZoom: Float = 1f,
    val photoPanX: Float = 0f,
    val photoPanY: Float = 0f,
    val photoRotationDeg: Float = 0f,
    val photoFlipX: Boolean = false,
    val showAlignmentGuides: Boolean = true,
    val previewSingleFrameOnly: Boolean = false
)

data class PrintLayoutMetrics(
    val effectivePpi: Int,
    val ppiQualityLabel: String, // "Excellent", "Good", "Low (Warning)"
    val paperUtilizationPct: Int,
    val fittedCopies: Int,
    val totalTiles: Int
)

object PrintCatalog {
    val papers: List<PrintPaperSize> = listOf(
        PrintPaperSize("4x6", "4 × 6 in", 101.6f, 152.4f, "Photo"),
        PrintPaperSize("5x7", "5 × 7 in", 127f, 177.8f, "Photo"),
        PrintPaperSize("6x8", "6 × 8 in", 152.4f, 203.2f, "Photo"),
        PrintPaperSize("8x10", "8 × 10 in", 203.2f, 254f, "Frame"),
        PrintPaperSize("8x12", "8 × 12 in", 203.2f, 304.8f, "Frame"),
        PrintPaperSize("10x12", "10 × 12 in", 254f, 304.8f, "Frame"),
        PrintPaperSize("12x18", "12 × 18 in", 304.8f, 457.2f, "Frame"),
        PrintPaperSize("16x20", "16 × 20 in", 406.4f, 508f, "Frame"),
        PrintPaperSize("18x24", "18 × 24 in", 457.2f, 609.6f, "Frame"),
        PrintPaperSize("24x36", "24 × 36 in", 609.6f, 914.4f, "Frame"),
        PrintPaperSize("a6", "A6", 105f, 148f, "Document"),
        PrintPaperSize("a5", "A5", 148f, 210f, "Document"),
        PrintPaperSize("a4", "A4", 210f, 297f, "Document"),
        PrintPaperSize("a3", "A3", 297f, 420f, "Document"),
        PrintPaperSize("letter", "US Letter", 215.9f, 279.4f, "Document"),
        PrintPaperSize("legal", "US Legal", 215.9f, 355.6f, "Document")
    )

    fun find(id: String): PrintPaperSize = papers.firstOrNull { it.id == id } ?: papers.first { it.id == "a4" }
}
