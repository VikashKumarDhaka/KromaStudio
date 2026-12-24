package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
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
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var activeTab by remember { mutableStateOf("LAYOUT") } // LAYOUT, CELL, STYLE

    val multiPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(6)) { uris ->
        if (uris.isNotEmpty()) {
            val tmpl = CollageTemplates.find(state.templateId)
            val newCells = List(tmpl.slots.size) { idx ->
                val uri = uris.getOrNull(idx % uris.size)?.toString() ?: ""
                CollageCell("c_$idx", idx, sourceUri = uri, sampleDrawableName = null)
            }
            state = state.copy(cells = newCells, selectedCellIndex = 0)
        }
    }

    LaunchedEffect(state) {
        previewBitmap = withContext(Dispatchers.Default) {
            CollageEngine.renderCollage(context, state, longEdgePx = 960)
        }
    }

    val template = CollageTemplates.find(state.templateId)
    val activeCell = state.cells.firstOrNull { it.slotIndex == state.selectedCellIndex }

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
                    onClick = {
                        scope.launch {
                            val file = withContext(Dispatchers.IO) { CollageEngine.exportCollage(context, state, asPng = false) }
                            onMessage("Exported high-res collage (${file.length() / 1024} KB)")
                            try { MediaExportManager.shareFile(context, file, "image/jpeg") } catch (_: Throwable) {}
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

        // Large Unobstructed Interactive Collage Canvas
        com.example.ui.components.InteractiveCanvasViewport(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(12.dp),
            maxScale = 6f,
            resetKey = state.templateId
        ) {
            previewBitmap?.let { bmp ->
                val ratio = (bmp.width.toFloat() / bmp.height.coerceAtLeast(1)).coerceIn(0.45f, 2.2f)
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Collage live preview",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .aspectRatio(ratio)
                        .clip(RoundedCornerShape(4.dp))
                        .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(4.dp))
                )
            }
        }

        Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("LAYOUT" to "Templates", "CELL" to "Cell #${state.selectedCellIndex + 1}", "STYLE" to "Borders & Text").forEach { (id, lbl) ->
                        FilterChip(selected = activeTab == id, onClick = { activeTab = id }, label = { Text(lbl) })
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp)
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
                                        onClick = {
                                            val curCells = state.cells
                                            val mapped = List(tmpl.slots.size) { idx ->
                                                curCells.getOrNull(idx % curCells.size.coerceAtLeast(1))?.copy(id = "c_$idx", slotIndex = idx)
                                                    ?: CollageCell("c_$idx", idx, sampleDrawableName = "img_sample_editorial")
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
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                repeat(template.slots.size) { idx ->
                                    FilterChip(selected = state.selectedCellIndex == idx, onClick = { state = state.copy(selectedCellIndex = idx) }, label = { Text("Slot ${idx + 1}") })
                                }
                            }
                            if (activeCell != null) {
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
}
