package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.engine.CollageEngine
import com.example.engine.MediaExportManager
import com.example.model.AspectRatioOption
import com.example.model.CollageCell
import com.example.model.CollageState
import com.example.model.CollageTemplates
import com.example.ui.components.StudioSlider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun CollageStudioScreen(
    onBack: () -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var state by remember {
        mutableStateOf(
            CollageState(
                templateId = "hero_top",
                cells = listOf(
                    CollageCell("c0", 0, sampleDrawableName = "img_sample_editorial"),
                    CollageCell("c1", 1, sampleDrawableName = "img_sample_portrait"),
                    CollageCell("c2", 2, sampleDrawableName = "img_studio_hero")
                )
            )
        )
    }
    var previewSources by remember { mutableStateOf<Map<Pair<String, String?>, Bitmap>>(emptyMap()) }
    var isExporting by remember { mutableStateOf(false) }
    var activeTab by remember { mutableStateOf("LAYOUT") } // LAYOUT, CELL, STYLE

    val multiPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(6)) { uris ->
        if (uris.isNotEmpty()) {
            val current = CollageTemplates.find(state.templateId)
            val tmpl = if (current.slots.size >= uris.size) current else CollageTemplates.all
                .filter { it.slots.size >= uris.size }.minByOrNull { it.slots.size } ?: current
            val newCells = List(tmpl.slots.size) { idx ->
                val uri = uris.getOrNull(idx)?.toString().orEmpty()
                CollageCell("c_$idx", idx, sourceUri = uri)
            }
            state = state.copy(templateId = tmpl.id, cells = newCells, selectedCellIndex = 0)
        }
    }

    val sourceKeys = state.cells.map(CollageEngine::sourceKey).distinct()
    LaunchedEffect(sourceKeys) {
        val cached = previewSources
        previewSources = withContext(Dispatchers.IO) {
            sourceKeys.mapNotNull { key ->
                val bmp = cached[key] ?: MediaExportManager.loadWorkingBitmap(context, key.first, key.second, 1440)
                bmp?.let { key to it }
            }.toMap()
        }
    }

    val cellPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val selected = state.selectedCellIndex
            state = state.copy(cells = state.cells.map {
                if (it.slotIndex == selected) it.copy(sourceUri = uri.toString(), sampleDrawableName = null, zoom = 1f,
                    panX = 0f, panY = 0f, rotationDeg = 0f) else it
            })
        }
    }

    val template = CollageTemplates.find(state.templateId)
    val activeCell = state.cells.firstOrNull { it.slotIndex == state.selectedCellIndex }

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
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("collage_back_button")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column {
                    Text("Collage Studio", style = MaterialTheme.typography.titleMedium)
                    Text("${template.name} · ${state.aspectRatio.label}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row {
                IconButton(onClick = {
                    multiPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }, modifier = Modifier.testTag("collage_pick_photos_button")) {
                    Icon(Icons.Default.AddPhotoAlternate, contentDescription = "Pick collage photos")
                }
                Button(
                    enabled = !isExporting && state.cells.any { it.sourceUri.isNotBlank() || !it.sampleDrawableName.isNullOrBlank() },
                    onClick = {
                        val current = state
                        isExporting = true
                        scope.launch {
                            try {
                                val file = withContext(Dispatchers.IO) { CollageEngine.exportCollage(context, current, asPng = false) }
                                onMessage("Exported collage (${file.length() / 1024} KB)")
                                MediaExportManager.shareFile(context, file, "image/jpeg")
                            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                            catch (e: Exception) { onMessage(e.message ?: "Collage export failed.") }
                            finally { isExporting = false }
                        }
                    },
                    modifier = Modifier.padding(end = 6.dp).testTag("collage_export_button")
                ) {
                    Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Export")
                }
            }
        }
        },
        preview = {
        // Large Unobstructed Interactive Collage Canvas
        com.example.ui.components.InteractiveCanvasViewport(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(12.dp),
            enabled = activeTab != "CELL",
            maxScale = 6f,
            resetKey = "${state.templateId}_${state.aspectRatio}_${activeTab == "CELL"}"
        ) {
            Canvas(
                modifier = Modifier.aspectRatio(state.aspectRatio.ratio ?: 1f).semantics { contentDescription = "Collage preview" }
                    .clip(RoundedCornerShape(4.dp))
                    .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(4.dp))
                    .pointerInput(activeTab) {
                        if (activeTab == "CELL") detectTapGestures { point ->
                            CollageEngine.slotRects(state, size.width.toFloat(), size.height.toFloat())
                                .indexOfLast { it.contains(point.x, point.y) }.takeIf { it >= 0 }?.let {
                                    state = state.copy(selectedCellIndex = it)
                                }
                        }
                    }
                    .pointerInput(activeTab) {
                        if (activeTab == "CELL") detectTransformGestures { centroid, pan, zoom, rotation ->
                            val selected = state.selectedCellIndex
                            val rect = CollageEngine.slotRects(state, size.width.toFloat(), size.height.toFloat()).getOrNull(selected)
                            if (rect != null) state = state.copy(cells = state.cells.map { cell ->
                                if (cell.slotIndex != selected) cell else {
                                    val nextZoom = (cell.zoom * zoom).coerceIn(0.7f, 3f)
                                    val factor = nextZoom / cell.zoom.coerceAtLeast(0.7f)
                                    val dx = (rect.centerX() + cell.panX * rect.width() - centroid.x) * factor
                                    val dy = (rect.centerY() + cell.panY * rect.height() - centroid.y) * factor
                                    val angle = Math.toRadians(rotation.toDouble())
                                    val nx = centroid.x + dx * kotlin.math.cos(angle).toFloat() - dy * kotlin.math.sin(angle).toFloat() + pan.x
                                    val ny = centroid.y + dx * kotlin.math.sin(angle).toFloat() + dy * kotlin.math.cos(angle).toFloat() + pan.y
                                    cell.copy(zoom = nextZoom,
                                        panX = ((nx - rect.centerX()) / rect.width()).coerceIn(-0.5f, 0.5f),
                                        panY = ((ny - rect.centerY()) / rect.height()).coerceIn(-0.5f, 0.5f),
                                        rotationDeg = ((cell.rotationDeg + rotation + 180f) % 360f + 360f) % 360f - 180f)
                                }
                            })
                        }
                    }
            ) {
                drawIntoCanvas { canvas ->
                    CollageEngine.drawPreview(canvas.nativeCanvas, state, size.width, size.height, previewSources)
                }
                if (activeTab == "CELL") {
                    CollageEngine.slotRects(state, size.width, size.height).getOrNull(state.selectedCellIndex)?.let { rect ->
                        drawRect(androidx.compose.ui.graphics.Color(0xFFE8A838),
                            topLeft = androidx.compose.ui.geometry.Offset(rect.left, rect.top),
                            size = androidx.compose.ui.geometry.Size(rect.width(), rect.height()),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()))
                    }
                }
            }
        }
        },
        controls = { panelHeight, wide ->
        Surface(color = MaterialTheme.colorScheme.surface, modifier = if (wide) Modifier.fillMaxSize() else Modifier.fillMaxWidth()) {
            Column(modifier = if (wide) Modifier.fillMaxSize() else Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("LAYOUT" to "Templates", "CELL" to "Cell #${state.selectedCellIndex + 1}", "STYLE" to "Borders & Text").forEach { (id, lbl) ->
                        FilterChip(selected = activeTab == id, onClick = { activeTab = id }, label = { Text(lbl) })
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
                        "LAYOUT" -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CollageTemplates.all.forEach { tmpl ->
                                    val selected = tmpl.id == state.templateId
                                    FilterChip(
                                        selected = selected,
                                        enabled = tmpl.slots.size >= state.cells.count { it.sourceUri.isNotBlank() || !it.sampleDrawableName.isNullOrBlank() },
                                        onClick = {
                                            val curCells = state.cells.sortedBy { it.slotIndex }.sortedBy { it.sourceUri.isBlank() && it.sampleDrawableName.isNullOrBlank() }
                                            val mapped = List(tmpl.slots.size) { idx ->
                                                curCells.getOrNull(idx)?.copy(id = "c_$idx", slotIndex = idx)
                                                    ?: CollageCell("c_$idx", idx)
                                            }
                                            state = state.copy(templateId = tmpl.id, cells = mapped, selectedCellIndex = 0)
                                        },
                                        label = { Text(tmpl.name) }
                                    )
                                }
                            }
                            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(AspectRatioOption.R_1_1, AspectRatioOption.R_4_5, AspectRatioOption.R_4_3, AspectRatioOption.R_16_9, AspectRatioOption.R_9_16).forEach { ar ->
                                    FilterChip(selected = state.aspectRatio == ar, onClick = { state = state.copy(aspectRatio = ar) }, label = { Text(ar.label) })
                                }
                            }
                            OutlinedButton(onClick = {
                                // Swap cells circularly
                                if (state.cells.size >= 2) {
                                    val rotated = state.cells.map { c ->
                                        val nextIdx = (c.slotIndex + 1) % state.cells.size
                                        c.copy(slotIndex = nextIdx)
                                    }
                                    state = state.copy(cells = rotated)
                                }
                            }) {
                                Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Shuffle / Swap Positions")
                            }
                        }

                        "CELL" -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                repeat(template.slots.size) { idx ->
                                    FilterChip(selected = state.selectedCellIndex == idx, onClick = { state = state.copy(selectedCellIndex = idx) }, label = { Text("Slot ${idx + 1}") })
                                }
                            }
                            if (activeCell != null) {
                                OutlinedButton(onClick = { cellPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("Replace selected photo") }
                                StudioSlider("Cell Zoom", activeCell.zoom, 0.7f..3f, defaultValue = 1f, formatValue = { "%.2f×".format(it) }) { z ->
                                    state = state.copy(cells = state.cells.map { if (it.slotIndex == activeCell.slotIndex) it.copy(zoom = z) else it })
                                }
                                StudioSlider("Cell Pan X", activeCell.panX, -0.5f..0.5f, formatValue = { "%+.0f%%".format(it * 100f) }) { px ->
                                    state = state.copy(cells = state.cells.map { if (it.slotIndex == activeCell.slotIndex) it.copy(panX = px) else it })
                                }
                                StudioSlider("Cell Rotation", activeCell.rotationDeg, -45f..45f, formatValue = { "%+.0f°".format(it) }) { rot ->
                                    state = state.copy(cells = state.cells.map { if (it.slotIndex == activeCell.slotIndex) it.copy(rotationDeg = rot) else it })
                                }
                            }
                        }

                        "STYLE" -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            StudioSlider("Spacing", state.spacingDp, 0f..28f, defaultValue = 8f, formatValue = { "%.0f dp".format(it) }) { state = state.copy(spacingDp = it) }
                            StudioSlider("Corner Radius", state.borderRadiusDp, 0f..36f, defaultValue = 8f, formatValue = { "%.0f dp".format(it) }) { state = state.copy(borderRadiusDp = it) }
                            StudioSlider("Outer Margin", state.outerMarginDp, 0f..40f, defaultValue = 12f, formatValue = { "%.0f dp".format(it) }) { state = state.copy(outerMarginDp = it) }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                listOf(0xFF141418L, 0xFFFFFFFFL, 0xFFEAE5DCL, 0xFFE8A838L, 0xFF28303DL).forEach { col ->
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(Color(col.toInt()))
                                            .border(if (state.backgroundArgb == col) 2.5.dp else 1.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                            .clickable { state = state.copy(backgroundArgb = col) }
                                    )
                                }
                                Spacer(Modifier.weight(1f))
                                Text("Shadow", style = MaterialTheme.typography.bodySmall)
                                Switch(checked = state.shadowEnabled, onCheckedChange = { state = state.copy(shadowEnabled = it) })
                            }
                            OutlinedTextField(
                                value = state.captionText,
                                onValueChange = { state = state.copy(captionText = it) },
                                placeholder = { Text("Optional footer caption…") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
        }
    )
}
