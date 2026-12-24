package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ZoomIn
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.engine.DiagnosticLogger
import com.example.engine.MediaExportManager
import com.example.engine.PrintEngine
import com.example.model.PrintCatalog
import com.example.model.PrintFitMode
import com.example.model.PrintLayoutMetrics
import com.example.model.PrintStudioState
import com.example.ui.components.InteractiveCanvasViewport
import com.example.ui.components.StudioBadge
import com.example.ui.components.StudioSlider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

@Composable
fun PrintStudioScreen(
    onBack: () -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var state by remember { mutableStateOf(PrintStudioState()) }
    var sourceBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var metrics by remember { mutableStateOf(PrintLayoutMetrics(300, "Excellent", 60, 1, 1)) }
    var activeTab by remember { mutableStateOf("PHOTO") } // PAPER, PHOTO, LAYOUT, TILE
    var gestureMode by remember { mutableStateOf("PHOTO") } // PHOTO (edit inside frame) vs SHEET (workspace zoom)

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            state = state.copy(
                sourceUri = uri.toString(),
                sampleDrawableName = null,
                photoZoom = 1f, photoPanX = 0f, photoPanY = 0f, photoRotationDeg = 0f, photoFlipX = false
            )
        }
    }

    LaunchedEffect(state.sourceUri, state.sampleDrawableName) {
        sourceBitmap = withContext(Dispatchers.IO) {
            MediaExportManager.loadWorkingBitmap(context, state.sourceUri, state.sampleDrawableName, 2400)
        }
    }

    // Light debounce keeps gesture framing snappy while maintaining crisp sheet previews
    LaunchedEffect(sourceBitmap, state) {
        val src = sourceBitmap ?: return@LaunchedEffect
        delay(24)
        val out = withContext(Dispatchers.Default) {
            val m = PrintEngine.calculateMetrics(src.width, src.height, state)
            val prev = PrintEngine.renderPreviewBitmap(src, state, longEdgePx = 1000)
            prev to m
        }
        previewBitmap = out.first
        metrics = out.second
    }

    val paper = PrintCatalog.find(state.paperId)
    val frame = PrintCatalog.find(state.frameId)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("print_back_button")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column {
                    Text("Print & Frame Studio", style = MaterialTheme.typography.titleMedium)
                    Text("${paper.label} · ${frame.label} · ${metrics.effectivePpi} PPI", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row {
                IconButton(onClick = {
                    state = state.copy(photoZoom = 1f, photoPanX = 0f, photoPanY = 0f, photoRotationDeg = 0f, photoFlipX = false)
                }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Reset photo framing")
                }
                IconButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = "Choose photo to print")
                }
            }
        }

        // Interaction Mode Switcher: separates Sheet Workspace Zoom from Photo Frame Transform
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = gestureMode == "PHOTO",
                onClick = { gestureMode = "PHOTO" },
                leadingIcon = { Icon(Icons.Default.CropFree, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text("Transform Photo") },
                modifier = Modifier.testTag("print_mode_photo")
            )
            FilterChip(
                selected = gestureMode == "SHEET",
                onClick = { gestureMode = "SHEET" },
                leadingIcon = { Icon(Icons.Default.ZoomIn, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text("Zoom Sheet") },
                modifier = Modifier.testTag("print_mode_sheet")
            )
        }

        // Interactive Preview Canvas (exact physical dimensions preserved regardless of viewport zoom)
        InteractiveCanvasViewport(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(14.dp),
            enabled = gestureMode == "SHEET",
            maxScale = 6f,
            resetKey = "${state.paperId}_${state.landscape}"
        ) {
            previewBitmap?.let { bmp ->
                val ratio = (bmp.width.toFloat() / bmp.height.coerceAtLeast(1)).coerceIn(0.45f, 2.0f)
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Print sheet preview",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .aspectRatio(ratio)
                        .clip(RoundedCornerShape(3.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(3.dp))
                        .pointerInput(gestureMode) {
                            if (gestureMode == "PHOTO") {
                                detectTransformGestures { _, pan, zoom, rot ->
                                    val nextPanX = state.photoPanX + pan.x / size.width.coerceAtLeast(1)
                                    val nextPanY = state.photoPanY + pan.y / size.height.coerceAtLeast(1)
                                    // Soft snap to exact center (0, 0)
                                    val snappedX = if (abs(nextPanX) < 0.012f) 0f else nextPanX.coerceIn(-0.6f, 0.6f)
                                    val snappedY = if (abs(nextPanY) < 0.012f) 0f else nextPanY.coerceIn(-0.6f, 0.6f)
                                    val rawRot = state.photoRotationDeg + rot
                                    val snappedRot = when {
                                        abs(rawRot) < 2f -> 0f
                                        abs(rawRot - 90f) < 2f -> 90f
                                        abs(rawRot + 90f) < 2f -> -90f
                                        else -> rawRot.coerceIn(-180f, 180f)
                                    }
                                    state = state.copy(
                                        photoZoom = (state.photoZoom * zoom).coerceIn(0.5f, 5f),
                                        photoPanX = snappedX,
                                        photoPanY = snappedY,
                                        photoRotationDeg = snappedRot
                                    )
                                }
                            }
                        }
                )
            }
            Row(
                modifier = Modifier.align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StudioBadge(
                    text = "${metrics.effectivePpi} PPI · ${metrics.ppiQualityLabel.substringBefore(" ")}",
                    color = if (metrics.effectivePpi >= 280) MaterialTheme.colorScheme.tertiary else if (metrics.effectivePpi >= 180) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
                StudioBadge(
                    text = if (metrics.totalTiles > 1) "${metrics.totalTiles}-page Poster" else "${metrics.paperUtilizationPct}% Sheet Used",
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }

        Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("PHOTO" to "Photo Fit", "PAPER" to "Paper & Frame", "LAYOUT" to "Mat & Bleed", "TILE" to "Poster Tile").forEach { (id, lbl) ->
                        FilterChip(selected = activeTab == id, onClick = { activeTab = id }, label = { Text(lbl) })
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
                        "PHOTO" -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            StudioSlider("Photo Scale", state.photoZoom, 0.5f..5f, defaultValue = 1f, formatValue = { "%.2f×".format(it) }) { state = state.copy(photoZoom = it) }
                            StudioSlider("Horizontal Shift", state.photoPanX, -0.5f..0.5f, defaultValue = 0f, formatValue = { "%+.0f%%".format(it * 100) }) { state = state.copy(photoPanX = it) }
                            StudioSlider("Vertical Shift", state.photoPanY, -0.5f..0.5f, defaultValue = 0f, formatValue = { "%+.0f%%".format(it * 100) }) { state = state.copy(photoPanY = it) }
                            StudioSlider("Rotation", state.photoRotationDeg, -180f..180f, defaultValue = 0f, formatValue = { "%+.0f°".format(it) }) { state = state.copy(photoRotationDeg = it) }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                FilterChip(
                                    selected = state.photoFlipX,
                                    onClick = { state = state.copy(photoFlipX = !state.photoFlipX) },
                                    leadingIcon = { Icon(Icons.Default.Flip, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                    label = { Text("Flip H") }
                                )
                                FilterChip(
                                    selected = state.showAlignmentGuides,
                                    onClick = { state = state.copy(showAlignmentGuides = !state.showAlignmentGuides) },
                                    label = { Text("Center Guides") }
                                )
                                FilterChip(
                                    selected = false,
                                    onClick = { state = state.copy(photoZoom = 1f, photoPanX = 0f, photoPanY = 0f, photoRotationDeg = 0f, photoFlipX = false) },
                                    label = { Text("Reset") }
                                )
                            }
                        }

                        "PAPER" -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Paper Sheet", style = MaterialTheme.typography.titleSmall)
                            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                PrintCatalog.papers.filter { it.category != "Frame" }.forEach { p ->
                                    FilterChip(selected = state.paperId == p.id, onClick = { state = state.copy(paperId = p.id) }, label = { Text(p.label, style = MaterialTheme.typography.labelSmall) })
                                }
                            }
                            Text("Frame / Print Size", style = MaterialTheme.typography.titleSmall)
                            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                PrintCatalog.papers.filter { it.category != "Document" }.forEach { f ->
                                    FilterChip(selected = state.frameId == f.id, onClick = { state = state.copy(frameId = f.id) }, label = { Text(f.label, style = MaterialTheme.typography.labelSmall) })
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                FilterChip(selected = !state.landscape, onClick = { state = state.copy(landscape = false) }, label = { Text("Portrait") })
                                FilterChip(selected = state.landscape, onClick = { state = state.copy(landscape = true) }, label = { Text("Landscape") })
                            }
                        }

                        "LAYOUT" -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                PrintFitMode.entries.forEach { fm ->
                                    FilterChip(selected = state.fitMode == fm, onClick = { state = state.copy(fitMode = fm) }, label = { Text(fm.label, style = MaterialTheme.typography.labelSmall) })
                                }
                            }
                            StudioSlider("Matting Border", state.mattingMm, 0f..35f, defaultValue = 10f, formatValue = { "%.0f mm".format(it) }) { state = state.copy(mattingMm = it) }
                            StudioSlider("Bleed / Safe Margin", state.bleedMm, 0f..10f, defaultValue = 3f, formatValue = { "%.1f mm".format(it) }) { state = state.copy(bleedMm = it) }
                            StudioSlider("Copies / Sheet (${metrics.fittedCopies} fitted)", state.copiesPerSheet.toFloat(), 1f..12f, defaultValue = 1f, formatValue = { "%.0f".format(it) }) { state = state.copy(copiesPerSheet = it.toInt()) }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Cut Marks & Safe Area", style = MaterialTheme.typography.bodyMedium)
                                Switch(checked = state.showCutMarks, onCheckedChange = { state = state.copy(showCutMarks = it, showSafeArea = it) })
                            }
                        }

                        "TILE" -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Large-Format Poster Tiling (splits photo across sheets)", style = MaterialTheme.typography.titleSmall)
                            StudioSlider("Columns", state.tiledCols.toFloat(), 1f..4f, defaultValue = 1f, formatValue = { "%.0f".format(it) }) { state = state.copy(tiledCols = it.toInt()) }
                            StudioSlider("Rows", state.tiledRows.toFloat(), 1f..4f, defaultValue = 1f, formatValue = { "%.0f".format(it) }) { state = state.copy(tiledRows = it.toInt()) }
                            Text("Total pages exported: ${state.tiledCols * state.tiledRows} (${paper.label} each)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                // Bottom Print & PDF Actions
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val src = sourceBitmap ?: return@OutlinedButton
                            scope.launch {
                                try {
                                    val pdf = withContext(Dispatchers.IO) { PrintEngine.exportTrueSizePdf(context, "Kroma_Print", src, state) }
                                    DiagnosticLogger.info("Print", "exportPdf", "Exported ${paper.label} PDF (${pdf.length() / 1024} KB)")
                                    onMessage("Exported true-size PDF (${pdf.length() / 1024} KB)")
                                    try { MediaExportManager.shareFile(context, pdf, "application/pdf") } catch (_: Throwable) {}
                                } catch (t: Throwable) {
                                    DiagnosticLogger.error("Print", "exportPdfFailed", "PDF export failed: ${t.message}", throwable = t)
                                    onMessage("PDF export failed: ${t.localizedMessage}")
                                }
                            }
                        },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("print_export_pdf_button")
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save PDF")
                    }
                    Button(
                        onClick = {
                            val src = sourceBitmap ?: return@Button
                            PrintEngine.launchNativePrint(context, "Kroma Print ${frame.label}", src, state)
                        },
                        modifier = Modifier.weight(1.2f).height(48.dp).testTag("print_native_button")
                    ) {
                        Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Print Now")
                    }
                }
            }
        }
    }
}
