package com.example.model

data class CollageSlotDef(
    val left: Float,   // normalized 0..1
    val top: Float,
    val right: Float,
    val bottom: Float
)

data class CollageTemplate(
    val id: String,
    val name: String,
    val category: String,
    val slots: List<CollageSlotDef>
)

data class CollageCell(
    val id: String,
    val slotIndex: Int,
    val sourceUri: String = "",
    val sampleDrawableName: String? = null,
    val zoom: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f,
    val rotationDeg: Float = 0f
)

data class CollageState(
    val templateId: String = "grid_2x2",
    val aspectRatio: AspectRatioOption = AspectRatioOption.R_1_1,
    val cells: List<CollageCell> = emptyList(),
    val selectedCellIndex: Int = 0,
    val spacingDp: Float = 8f,        // 0..32
    val borderRadiusDp: Float = 8f,   // 0..40
    val outerMarginDp: Float = 12f,   // 0..48
    val backgroundArgb: Long = 0xFF141418L,
    val shadowEnabled: Boolean = false,
    val captionText: String = "",
    val captionColorArgb: Long = 0xFFECECF1L
)

object CollageTemplates {
    val all: List<CollageTemplate> = listOf(
        CollageTemplate("split_h", "2 Split H", "Grid", listOf(
            CollageSlotDef(0f, 0f, 0.5f, 1f),
            CollageSlotDef(0.5f, 0f, 1f, 1f)
        )),
        CollageTemplate("split_v", "2 Split V", "Grid", listOf(
            CollageSlotDef(0f, 0f, 1f, 0.5f),
            CollageSlotDef(0f, 0.5f, 1f, 1f)
        )),
        CollageTemplate("hero_top", "Hero Top", "Editorial", listOf(
            CollageSlotDef(0f, 0f, 1f, 0.6f),
            CollageSlotDef(0f, 0.6f, 0.5f, 1f),
            CollageSlotDef(0.5f, 0.6f, 1f, 1f)
        )),
        CollageTemplate("hero_left", "Hero Left", "Editorial", listOf(
            CollageSlotDef(0f, 0f, 0.62f, 1f),
            CollageSlotDef(0.62f, 0f, 1f, 0.5f),
            CollageSlotDef(0.62f, 0.5f, 1f, 1f)
        )),
        CollageTemplate("grid_2x2", "2×2 Classic", "Grid", listOf(
            CollageSlotDef(0f, 0f, 0.5f, 0.5f),
            CollageSlotDef(0.5f, 0f, 1f, 0.5f),
            CollageSlotDef(0f, 0.5f, 0.5f, 1f),
            CollageSlotDef(0.5f, 0.5f, 1f, 1f)
        )),
        CollageTemplate("filmstrip_3", "Filmstrip 3", "Cinema", listOf(
            CollageSlotDef(0f, 0f, 1f, 0.333f),
            CollageSlotDef(0f, 0.333f, 1f, 0.666f),
            CollageSlotDef(0f, 0.666f, 1f, 1f)
        )),
        CollageTemplate("mosaic_5", "Mosaic 5", "Mosaic", listOf(
            CollageSlotDef(0f, 0f, 0.55f, 0.5f),
            CollageSlotDef(0.55f, 0f, 1f, 0.5f),
            CollageSlotDef(0f, 0.5f, 0.333f, 1f),
            CollageSlotDef(0.333f, 0.5f, 0.666f, 1f),
            CollageSlotDef(0.666f, 0.5f, 1f, 1f)
        )),
        CollageTemplate("grid_3x2", "3×2 Story", "Grid", listOf(
            CollageSlotDef(0f, 0f, 0.333f, 0.5f),
            CollageSlotDef(0.333f, 0f, 0.666f, 0.5f),
            CollageSlotDef(0.666f, 0f, 1f, 0.5f),
            CollageSlotDef(0f, 0.5f, 0.333f, 1f),
            CollageSlotDef(0.333f, 0.5f, 0.666f, 1f),
            CollageSlotDef(0.666f, 0.5f, 1f, 1f)
        )),
        CollageTemplate("scrapbook", "Scrapbook", "Freestyle", listOf(
            CollageSlotDef(0.04f, 0.06f, 0.58f, 0.54f),
            CollageSlotDef(0.46f, 0.24f, 0.96f, 0.72f),
            CollageSlotDef(0.08f, 0.56f, 0.54f, 0.95f)
        ))
    )

    fun find(id: String): CollageTemplate = all.firstOrNull { it.id == id } ?: all[4]
}
