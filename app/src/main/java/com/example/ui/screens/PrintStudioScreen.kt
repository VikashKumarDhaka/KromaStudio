package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.engine.DiagnosticLogger
import com.example.engine.MediaExportManager
import com.example.engine.PrintEngine
import com.example.engine.PrintGeometry
import com.example.model.PrintCatalog
import com.example.model.PrintFitMode
import com.example.model.PrintLayoutMetrics
import com.example.model.PrintStudioState
import com.example.ui.components.InteractiveCanvasViewport
import com.example.ui.components.StudioBadge
import com.example.ui.components.StudioSlider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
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
    var activeTab by remember { mutableStateOf("PHOTO") } // PAPER, PHOTO, LAYOUT, TILE
    var exporting by remember { mutableStateOf(false) }
    var tileIndex by remember { mutableStateOf(0) }
    var gestureMode by remember { mutableStateOf("PHOTO") } // PHOTO (edit inside frame) vs SHEET (workspace zoom)

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            tileIndex = 0
            state = state.copy(
                sourceUri = uri.toString(),
                sampleDrawableName = null,
                photoZoom = 1f, photoPanX = 0f, photoPanY = 0f, photoRotationDeg = 0f, photoFlipX = false
            )
        }
    }

    LaunchedEffect(state.sourceUri, state.sampleDrawableName) {
        sourceBitmap = null
        sourceBitmap = withContext(Dispatchers.IO) {
            MediaExportManager.loadWorkingBitmap(context, state.sourceUri, state.sampleDrawableName, 2400)
        }
    }

    val paper = PrintCatalog.find(state.paperId)
    val frame = PrintCatalog.find(state.frameId)
    val layout = remember(state) { PrintGeometry.layout(state) }
    val tiled = PrintGeometry.tiled(state)
    val valid = tiled || layout.fits
    val metrics = remember(sourceBitmap, state) {
        sourceBitmap?.let { PrintEngine.calculateMetrics(it.width, it.height, state) }
            ?: PrintLayoutMetrics(0, "No photo", 0, 0, 1)
    }
    val paperRatio = layout.paper.width / layout.paper.height
    val pageCount = PrintGeometry.pageCount(state)
    LaunchedEffect(tiled, pageCount) {
        tileIndex = tileIndex.coerceIn(0, pageCount - 1)
        if (tiled) { gestureMode = "SHEET"; activeTab = "TILE" }
    }

    com.example.ui.components.AdaptiveStudioWorkspace(
        modifier = modifier,
        header = {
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
                    Text("Print & frame", style = MaterialTheme.typography.titleMedium)
                    Text(if (tiled) "${paper.label} · Poster" else "${paper.label} · ${frame.label}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row {
                IconButton(enabled = !tiled, onClick = {
                    state = state.copy(photoZoom = 1f, photoPanX = 0f, photoPanY = 0f, photoRotationDeg = 0f, photoFlipX = false)
                }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Reset photo framing")
                }
                IconButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = "Choose photo to print")
                }
            }
        }
        },
        preview = {
        // Interaction Mode Switcher: separates Sheet Workspace Zoom from Photo Frame Transform
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = gestureMode == "PHOTO" && !tiled,
                enabled = !tiled && valid,
                onClick = { gestureMode = "PHOTO" },
                leadingIcon = { Icon(Icons.Default.CropFree, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text("Transform Photo") },
                modifier = Modifier.testTag("print_mode_photo")
            )
            FilterChip(
                selected = gestureMode == "SHEET" || tiled,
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
            enabled = gestureMode == "SHEET" || tiled,
            maxScale = 6f,
            resetKey = "${state.paperId}_${state.landscape}_${state.sourceUri}_${gestureMode}"
        ) {
            val source = sourceBitmap
            if (!valid) {
                Text("The selected frame is larger than the paper. Choose a larger paper or smaller frame.",
                    modifier = Modifier.align(Alignment.Center).padding(20.dp), color = MaterialTheme.colorScheme.error)
            } else if (source != null) {
                Canvas(
                    modifier = Modifier
                        .aspectRatio(paperRatio)
                        .clip(RoundedCornerShape(3.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(3.dp))
                        .pointerInput(gestureMode, tiled) {
                            if (gestureMode == "PHOTO" && !tiled) {
                                detectTransformGestures { centroid, pan, zoom, rotation ->
                                    state = PrintGeometry.transformPhoto(state, size.width.toFloat(),
                                        centroid.x, centroid.y, pan.x, pan.y, zoom, rotation)
                                }
                            }
                        }
                ) {
                    drawIntoCanvas { canvas ->
                        PrintEngine.drawPreview(canvas.nativeCanvas, source, state, size.width, size.height, tileIndex)
                    }
                }
            } else {
                Text("Choose a photo", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.align(Alignment.Center))
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(if (valid && sourceBitmap != null) "Preview ${metrics.effectivePpi} PPI" else "No print preview",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f))
            if (pageCount > 1) {
                TextButton(onClick = { tileIndex-- }, enabled = tileIndex > 0) { Text("Prev") }
                Text("${tileIndex + 1}/$pageCount", style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { tileIndex++ }, enabled = tileIndex < pageCount - 1) { Text("Next") }
            } else Text("${metrics.paperUtilizationPct}% used", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        },
        controls = { panelHeight, wide ->
        Surface(color = MaterialTheme.colorScheme.surface, modifier = if (wide) Modifier.fillMaxSize() else Modifier.fillMaxWidth()) {
            Column(modifier = if (wide) Modifier.fillMaxSize() else Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("PHOTO" to "Photo Fit", "PAPER" to "Paper & Frame", "LAYOUT" to "Mat & Bleed", "TILE" to "Poster Tile").forEach { (id, lbl) ->
                        FilterChip(selected = activeTab == id, onClick = { activeTab = id }, label = { Text(lbl) }, enabled = !tiled || id == "PAPER" || id == "TILE")
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (wide) Modifier.weight(1f) else Modifier.height(panelHeight))
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    when (activeTab) {
                        "PHOTO" -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            StudioSlider("Photo Scale", state.photoZoom, 0.5f..5f, defaultValue = 1f, formatValue = { "%.2f×".format(it) }) { state = state.copy(photoZoom = it) }
                            StudioSlider("Horizontal Shift", state.photoPanX, -0.5f..0.5f, defaultValue = 0f, formatValue = { "%+.0f%%".format(it * 100) }) { state = state.copy(photoPanX = it) }
                            StudioSlider("Vertical Shift", state.photoPanY, -0.5f..0.5f, defaultValue = 0f, formatValue = { "%+.0f%%".format(it * 100) }) { state = state.copy(photoPanY = it) }
                            StudioSlider("Rotation", state.photoRotationDeg, -180f..180f, defaultValue = 0f, formatValue = { "%+.0f°".format(it) }) { state = state.copy(photoRotationDeg = it) }
                            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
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
                                    FilterChip(selected = state.frameId == f.id, enabled = !tiled, onClick = { state = state.copy(frameId = f.id) }, label = { Text(f.label, style = MaterialTheme.typography.labelSmall) })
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
                            Text("Poster tiling", style = MaterialTheme.typography.titleSmall)
                            StudioSlider("Columns", state.tiledCols.toFloat(), 1f..4f, defaultValue = 1f, formatValue = { "%.0f".format(it) }) { state = state.copy(tiledCols = it.toInt()) }
                            StudioSlider("Rows", state.tiledRows.toFloat(), 1f..4f, defaultValue = 1f, formatValue = { "%.0f".format(it) }) { state = state.copy(tiledRows = it.toInt()) }
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                PrintFitMode.entries.forEach { fit ->
                                    FilterChip(selected = state.fitMode == fit, onClick = { state = state.copy(fitMode = fit) }, label = { Text(fit.label) })
                                }
                            }
                            Text("Total pages: ${state.tiledCols * state.tiledRows} (${paper.label} each). Photo framing is not applied to tiled posters.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                        enabled = valid && sourceBitmap != null && !exporting,
                        onClick = {
                            val snapshot = state
                            exporting = true
                            scope.launch {
                                try {
                                    val result = withContext(Dispatchers.IO) { PrintEngine.exportOriginalPdf(context, "Kroma_Print", snapshot) }
                                    MediaExportManager.shareFile(context, result.file, "application/pdf")
                                    onMessage("PDF ready · " + result.metrics.effectivePpi + " PPI. Choose actual size when printing.")
                                    DiagnosticLogger.info("Print", "exportPdf", "PDF created at " + result.metrics.effectivePpi + " PPI")
                                } catch (e: CancellationException) { throw e }
                                catch (e: Exception) {
                                    DiagnosticLogger.error("Print", "exportPdfFailed", "PDF export failed", throwable = e)
                                    onMessage("Could not export PDF: " + (e.localizedMessage ?: "Unknown error"))
                                } finally { exporting = false }
                            }
                        },
                        modifier = Modifier.weight(1f).testTag("print_export_pdf_button")
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (exporting) "Rendering…" else "Save PDF")
                    }
                    Button(
                        enabled = valid && sourceBitmap != null && !exporting,
                        onClick = {
                            try { PrintEngine.launchNativePrint(context, "Kroma Print " + frame.label, state) }
                            catch (e: Exception) { onMessage(e.localizedMessage ?: "Could not open printing") }
                        },
                        modifier = Modifier.weight(1.2f).testTag("print_native_button")
                    ) {
                        Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Print Now")
                    }
                }
            }
        }
        }
    )
}
