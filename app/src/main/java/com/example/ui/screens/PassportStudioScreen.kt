package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.MediaExportManager
import com.example.engine.PassportEngine
import com.example.engine.PrintEngine
import com.example.model.DimensionUnit
import com.example.model.PassportPresets
import com.example.model.PassportStudioState
import com.example.model.PassportValidationCheck
import com.example.model.PrintCatalog
import com.example.model.PrintStudioState
import com.example.ui.components.StudioBadge
import com.example.ui.components.StudioSlider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PassportStudioScreen(
    onBack: () -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var state by remember { mutableStateOf(PassportStudioState()) }
    var sourceUri by remember { mutableStateOf("") }
    var sampleDrawable by remember { mutableStateOf<String?>("img_sample_portrait") }
    var sourceBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var renderedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var sheetPreview by remember { mutableStateOf<Bitmap?>(null) }
    var showSheetMode by remember { mutableStateOf(false) }
    var checks by remember { mutableStateOf<List<PassportValidationCheck>>(emptyList()) }
    var fittedCopies by remember { mutableStateOf(4) }
    var activeTab by remember { mutableStateOf("PRESET") } // PRESET, ADJUST, SHEET, CHECK

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            sourceUri = uri.toString()
            sampleDrawable = null
            state = state.copy(zoom = 1f, panX = 0f, panY = 0f, rotationDeg = 0f)
        }
    }

    LaunchedEffect(sourceUri, sampleDrawable) {
        val loaded = withContext(Dispatchers.IO) {
            MediaExportManager.loadWorkingBitmap(context, sourceUri, sampleDrawable, 1440)
        }
        sourceBitmap = loaded
    }

    LaunchedEffect(sourceBitmap, state, showSheetMode) {
        val src = sourceBitmap ?: return@LaunchedEffect
        val result = withContext(Dispatchers.Default) {
            val single = PassportEngine.renderSinglePhoto(src, state)
            val estBytes = PassportEngine.compressToTargetBytes(single, state.targetMaxKb).size.toLong()
            val vChecks = PassportEngine.validate(single, state, estBytes)
            val (wMm, hMm) = PassportEngine.effectiveSizeMm(state)
            val paper = PrintCatalog.find(state.sheetPaperId)
            val (sheet, count) = PassportEngine.renderPrintSheet(
                single, paper.widthMm, paper.heightMm, wMm, hMm, state.ppi.coerceAtMost(200), state.sheetCopies, state.showCutMarks
            )
            Triple(single, vChecks, sheet to count)
        }
        renderedBitmap = result.first
        checks = result.second
        sheetPreview = result.third.first
        fittedCopies = result.third.second
    }

    val preset = PassportPresets.find(state.presetId)
    val (effWMm, effHMm) = PassportEngine.effectiveSizeMm(state)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
    ) {
        // Compact Studio Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("passport_back_button")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column {
                    Text("Passport & ID Studio", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${preset.region} · ${"%.0f".format(effWMm)}×${"%.0f".format(effHMm)} mm @ ${state.ppi} PPI",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    modifier = Modifier.testTag("passport_import_button")
                ) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = "Pick portrait photo")
                }
                IconButton(onClick = { showSheetMode = !showSheetMode }) {
                    Icon(
                        Icons.Default.GridView,
                        contentDescription = "Toggle multi-copy print sheet",
                        tint = if (showSheetMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Precision Preview Canvas
        com.example.ui.components.InteractiveCanvasViewport(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(16.dp),
            enabled = showSheetMode,
            maxScale = 6f,
            resetKey = showSheetMode
        ) {
            val previewBmp = if (showSheetMode) sheetPreview else renderedBitmap
            if (previewBmp != null) {
                val ratio = (previewBmp.width.toFloat() / previewBmp.height.coerceAtLeast(1)).coerceIn(0.45f, 1.8f)
                Box(
                    modifier = Modifier
                        .aspectRatio(ratio)
                        .clip(RoundedCornerShape(4.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp))
                        .pointerInput(showSheetMode) {
                            if (!showSheetMode) {
                                detectTransformGestures { _, pan, zoom, rot ->
                                    state = state.copy(
                                        zoom = (state.zoom * zoom).coerceIn(0.75f, 3.5f),
                                        panX = (state.panX + pan.x / size.width.coerceAtLeast(1)).coerceIn(-0.4f, 0.4f),
                                        panY = (state.panY + pan.y / size.height.coerceAtLeast(1)).coerceIn(-0.4f, 0.4f),
                                        rotationDeg = (state.rotationDeg + rot).coerceIn(-25f, 25f)
                                    )
                                }
                            }
                        }
                ) {
                    Image(
                        bitmap = previewBmp.asImageBitmap(),
                        contentDescription = "Passport photo preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (!showSheetMode && state.showGuides) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val w = size.width
                            val h = size.height
                            val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
                            // Center axis
                            drawLine(Color(0x99E8A838), Offset(w / 2f, 0f), Offset(w / 2f, h), 1.5f, pathEffect = dash)
                            // Eye-line band (~38%-46% from top)
                            drawLine(Color(0xAA3EC4D4), Offset(0f, h * 0.40f), Offset(w, h * 0.40f), 1.5f, pathEffect = dash)
                            // Head oval guide
                            val ovalW = w * 0.48f
                            val ovalH = h * (preset.headRatioMax * 0.92f)
                            drawOval(
                                color = Color(0xCCE8A838),
                                topLeft = Offset((w - ovalW) / 2f, h * 0.13f),
                                size = Size(ovalW, ovalH),
                                style = Stroke(width = 2.2f, pathEffect = dash)
                            )
                        }
                    }
                }
            }
            if (state.complianceStrictMode) {
                StudioBadge(
                    text = "COMPLIANCE MODE",
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.align(Alignment.TopStart)
                )
            }
        }

        // Control Panel
        Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
            Column {
                // Panel Tab Selector
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("PRESET" to "Presets", "ADJUST" to "Align & BG", "SHEET" to "Print Sheet", "CHECK" to "Validate (${checks.count { it.passed }}/${checks.size})").forEach { (id, lbl) ->
                        FilterChip(selected = activeTab == id, onClick = { activeTab = id; if (id == "SHEET") showSheetMode = true }, label = { Text(lbl) })
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(172.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    when (activeTab) {
                        "PRESET" -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PassportPresets.all.forEach { p ->
                                    val selected = p.id == state.presetId
                                    Column(
                                        modifier = Modifier
                                            .width(126.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)
                                            .border(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                                            .clickable {
                                                state = state.copy(
                                                    presetId = p.id,
                                                    bgColorArgb = p.recommendedBgArgb,
                                                    ppi = p.defaultPpi,
                                                    targetMaxKb = p.maxFileSizeKb ?: 0
                                                )
                                            }
                                            .padding(10.dp)
                                    ) {
                                        Text(p.region, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                        Text(p.documentType, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${"%.0f".format(p.widthMm)}×${"%.0f".format(p.heightMm)} mm", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                            Text(preset.complianceNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (state.presetId == "custom_id") {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    DimensionUnit.entries.forEach { u ->
                                        FilterChip(selected = state.customUnit == u, onClick = { state = state.copy(customUnit = u) }, label = { Text(u.label) })
                                    }
                                }
                                StudioSlider("Custom Width", state.customWidth, 15f..150f, defaultValue = 35f, formatValue = { "%.1f ${state.customUnit.label}".format(it) }) { state = state.copy(customWidth = it) }
                                StudioSlider("Custom Height", state.customHeight, 15f..180f, defaultValue = 45f, formatValue = { "%.1f ${state.customUnit.label}".format(it) }) { state = state.copy(customHeight = it) }
                            }
                        }

                        "ADJUST" -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            StudioSlider("Zoom", state.zoom, 0.75f..3f, defaultValue = 1f, formatValue = { "%.2f×".format(it) }) { state = state.copy(zoom = it) }
                            StudioSlider("Straighten", state.rotationDeg, -15f..15f, formatValue = { "%+.1f°".format(it) }) { state = state.copy(rotationDeg = it) }
                            StudioSlider("Lighting Balance", state.brightnessBoost, -0.4f..0.4f, formatValue = { "%+.2f EV".format(it) }) { state = state.copy(brightnessBoost = it) }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Replace Backdrop", style = MaterialTheme.typography.bodyMedium)
                                Switch(checked = state.removeBackground, onCheckedChange = { state = state.copy(removeBackground = it) })
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(0xFFFFFFFFL to "White", 0xFFE6E8EBL to "Light Gray", 0xFFD6E6F7L to "Ice Blue", 0xFF3A7BD5L to "Royal Blue").forEach { (col, lbl) ->
                                    FilterChip(selected = state.bgColorArgb == col, onClick = { state = state.copy(bgColorArgb = col) }, label = { Text(lbl, style = MaterialTheme.typography.labelSmall) })
                                }
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Show Face Oval & Eye Guides", style = MaterialTheme.typography.bodyMedium)
                                Switch(checked = state.showGuides, onCheckedChange = { state = state.copy(showGuides = it) })
                            }
                        }

                        "SHEET" -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("4x6" to "4×6 in", "5x7" to "5×7 in", "a4" to "A4").forEach { (id, lbl) ->
                                    FilterChip(selected = state.sheetPaperId == id, onClick = { state = state.copy(sheetPaperId = id) }, label = { Text(lbl) })
                                }
                            }
                            StudioSlider("Copies on Sheet (Fitted: $fittedCopies)", state.sheetCopies.toFloat(), 1f..16f, defaultValue = 4f, formatValue = { "%.0f".format(it) }) {
                                state = state.copy(sheetCopies = it.toInt())
                            }
                            StudioSlider("Target Max File Size", state.targetMaxKb.toFloat(), 0f..500f, defaultValue = 0f, formatValue = { if (it < 10f) "Max" else "%.0f KB".format(it) }) {
                                state = state.copy(targetMaxKb = it.toInt())
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Show Dashed Cut Marks", style = MaterialTheme.typography.bodyMedium)
                                Switch(checked = state.showCutMarks, onCheckedChange = { state = state.copy(showCutMarks = it) })
                            }
                        }

                        "CHECK" -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            checks.forEach { c ->
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(
                                        if (c.passed) Icons.Default.CheckCircle else Icons.Default.WarningAmber,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                        tint = if (c.passed) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
                                    )
                                    Column {
                                        Text(c.label, style = MaterialTheme.typography.titleSmall)
                                        Text(c.detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                            Text(
                                "Note: Automated checks are guidance only and never guarantee agency acceptance.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Bottom Primary Export & Print Actions
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val bmp = sheetPreview ?: return@OutlinedButton
                            PrintEngine.launchNativePrint(context, "Kroma ID Sheet", bmp, PrintStudioState(paperId = state.sheetPaperId, fitMode = com.example.model.PrintFitMode.FILL, mattingMm = 0f))
                        },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Print Sheet")
                    }
                    Button(
                        onClick = {
                            val target = (if (showSheetMode) sheetPreview else renderedBitmap) ?: return@Button
                            scope.launch {
                                val file = withContext(Dispatchers.IO) {
                                    PassportEngine.exportPassportJpeg(context, "${preset.region}_ID", target, state.targetMaxKb)
                                }
                                onMessage("Exported ${file.length() / 1024} KB JPEG (${target.width}×${target.height}px)")
                                try { MediaExportManager.shareFile(context, file, "image/jpeg") } catch (_: Throwable) {}
                            }
                        },
                        modifier = Modifier.weight(1.3f).height(48.dp).testTag("passport_export_button")
                    ) {
                        Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (showSheetMode) "Export Sheet" else "Export ID Photo")
                    }
                }
            }
        }
    }
}
