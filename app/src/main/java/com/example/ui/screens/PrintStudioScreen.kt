package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.engine.MediaExportManager
import com.example.engine.PrintEngine
import com.example.model.PrintCatalog
import com.example.model.PrintFitMode
import com.example.model.PrintLayoutMetrics
import com.example.model.PrintStudioState
import com.example.ui.components.StudioBadge
import com.example.ui.components.StudioSlider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    var activeTab by remember { mutableStateOf("PAPER") } // PAPER, LAYOUT, TILE

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            state = state.copy(sourceUri = uri.toString(), sampleDrawableName = null)
        }
    }

    LaunchedEffect(state.sourceUri, state.sampleDrawableName) {
        sourceBitmap = withContext(Dispatchers.IO) {
            MediaExportManager.loadWorkingBitmap(context, state.sourceUri, state.sampleDrawableName, 2400)
        }
    }

    LaunchedEffect(sourceBitmap, state) {
        val src = sourceBitmap ?: return@LaunchedEffect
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("print_back_button")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column {
                    Text("Print & Frame Studio", style = MaterialTheme.typography.titleMedium)
                    Text("${paper.label} · ${frame.label} · ${metrics.effectivePpi} PPI", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            IconButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                Icon(Icons.Default.PhotoLibrary, contentDescription = "Choose photo to print")
            }
        }

        // True-Proportion Paper Preview
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(18.dp),
            contentAlignment = Alignment.Center
        ) {
            previewBitmap?.let { bmp ->
                val ratio = (bmp.width.toFloat() / bmp.height.coerceAtLeast(1)).coerceIn(0.5f, 1.85f)
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Print sheet preview",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .aspectRatio(ratio)
                        .clip(RoundedCornerShape(3.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(3.dp))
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
                    text = if (metrics.totalTiles > 1) "${metrics.totalTiles}-page Poster" else "${metrics.paperUtilizationPct}% Paper Used",
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }

        Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("PAPER" to "Paper & Frame", "LAYOUT" to "Mat & Bleed", "TILE" to "Poster Tile").forEach { (id, lbl) ->
                        FilterChip(selected = activeTab == id, onClick = { activeTab = id }, label = { Text(lbl) })
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(164.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    when (activeTab) {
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
                                val pdf = withContext(Dispatchers.IO) { PrintEngine.exportTrueSizePdf(context, "Kroma_Print", src, state) }
                                onMessage("Exported true-size PDF (${pdf.length() / 1024} KB)")
                                try { MediaExportManager.shareFile(context, pdf, "application/pdf") } catch (_: Throwable) {}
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
