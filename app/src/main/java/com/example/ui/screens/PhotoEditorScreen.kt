package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FilterVintage
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Gradient
import androidx.compose.material.icons.filled.Healing
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewCompact
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AspectRatioOption
import com.example.model.BlendModeOption
import com.example.model.ColorWheelValue
import com.example.model.CropTransformState
import com.example.model.CurveChannel
import com.example.model.CurvePoint
import com.example.model.DrawStroke
import com.example.model.EditorLayer
import com.example.model.HslChannel
import com.example.model.HslShift
import com.example.model.LookPreset
import com.example.model.PhotoEditState
import com.example.model.PhotoToolTab
import com.example.model.StrokePoint
import com.example.model.StudioPresets
import com.example.model.WorkspaceMode
import com.example.model.defaultCurve
import com.example.ui.StudioUiState
import com.example.ui.components.ColorGradingWheel
import com.example.ui.components.InteractiveToneCurveEditor
import com.example.ui.components.StudioBadge
import com.example.ui.components.StudioScopeView
import com.example.ui.components.StudioSlider
import com.example.ui.components.WorkspaceModeToggle
import com.example.ui.theme.HistBlue
import com.example.ui.theme.HistGreen
import com.example.ui.theme.HistLuma
import com.example.ui.theme.HistRed
import java.util.UUID

@Composable
fun PhotoEditorScreen(
    uiState: StudioUiState,
    customPresets: List<LookPreset>,
    showCompositionGrid: Boolean,
    showLiveHistogram: Boolean,
    onBack: () -> Unit,
    onWorkspaceModeChange: (WorkspaceMode) -> Unit,
    onUpdatePhoto: ((PhotoEditState) -> PhotoEditState, String) -> Unit,
    onApplyLook: (LookPreset) -> Unit,
    onSaveCustomLook: (String) -> Unit,
    onUpdateCurve: (CurveChannel, List<CurvePoint>) -> Unit,
    onUpdateHsl: (HslChannel, HslShift) -> Unit,
    onUpdateWheel: (String, ColorWheelValue) -> Unit,
    onUpdateTransform: ((CropTransformState) -> CropTransformState, String) -> Unit,
    onUpdateLayer: (String, (EditorLayer) -> EditorLayer) -> Unit,
    onAddText: (String, String, Long) -> Unit,
    onRemoveText: (String) -> Unit,
    onAddStroke: (DrawStroke) -> Unit,
    onClearStrokes: () -> Unit,
    onAddHealSpot: (Float, Float) -> Unit,
    onClearHeals: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onReset: () -> Unit,
    onSetCompare: (Boolean) -> Unit,
    onToggleSplitCompare: () -> Unit,
    onSplitPositionChange: (Float) -> Unit,
    onOpenExport: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val availableTabs = remember(uiState.workspaceMode) {
        PhotoToolTab.entries.filter { uiState.workspaceMode == WorkspaceMode.PRO || !it.proOnly }
    }
    var activeTab by remember { mutableStateOf(PhotoToolTab.ADJUST) }
    if (activeTab !in availableTabs) activeTab = PhotoToolTab.ADJUST

    var retouchMode by remember { mutableStateOf("HEAL") } // "HEAL" or "DRAW"
    var brushColorArgb by remember { mutableStateOf(0xFFE8A838L) }
    var brushWidth by remember { mutableFloatStateOf(0.015f) }
    var showSaveLookDialog by remember { mutableStateOf(false) }
    var saveLookName by remember { mutableStateOf("") }

    var zoomScale by remember(uiState.activeProject?.id) { mutableFloatStateOf(1f) }
    var panOffset by remember(uiState.activeProject?.id) { mutableStateOf(Offset.Zero) }

    val activeLiveStroke = remember { mutableStateListOf<StrokePoint>() }
    val pState = uiState.photoState

    com.example.ui.components.AdaptiveStudioWorkspace(
        modifier = modifier,
        header = {
        // Top Studio Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("photo_back_button")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                }
                Column(modifier = Modifier.width(108.dp)) {
                    Text(
                        text = uiState.activeProject?.title ?: "Photo",
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = uiState.photoHistoryLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onUndo, enabled = uiState.photoCanUndo, modifier = Modifier.testTag("photo_undo_button")) {
                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.cd_undo))
                }
                IconButton(onClick = onRedo, enabled = uiState.photoCanRedo, modifier = Modifier.testTag("photo_redo_button")) {
                    Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = stringResource(R.string.cd_redo))
                }
                IconButton(onClick = onToggleSplitCompare, modifier = Modifier.testTag("photo_split_compare_button")) {
                    Icon(
                        Icons.Default.Compare,
                        contentDescription = stringResource(R.string.cd_compare),
                        tint = if (uiState.photoSplitCompare) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(end = 6.dp)
                        .clickable(onClick = onOpenExport)
                        .testTag("photo_export_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onPrimary)
                        Text("Export", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimary)
                    }
                }
            }
        }
        },
        preview = {
        // Main Editing Canvas (maximized workspace)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clipToBounds()
                .background(MaterialTheme.colorScheme.surfaceContainerLowest),
            contentAlignment = Alignment.Center
        ) {
            val canvasBitmap = if (uiState.photoCompareActive && !uiState.photoSplitCompare) uiState.photoOriginalBitmap else (uiState.photoRenderedBitmap ?: uiState.photoOriginalBitmap)
            val originalBitmap = uiState.photoOriginalBitmap
            val isInteractiveRetouch = activeTab == PhotoToolTab.RETOUCH

            if (canvasBitmap != null) {
                val imageGesture = isInteractiveRetouch && retouchMode in setOf("DRAW", "HEAL") || uiState.photoSplitCompare
                val imageAspect = canvasBitmap.width.toFloat() / canvasBitmap.height.coerceAtLeast(1)
                val gestureMod = if (isInteractiveRetouch && retouchMode == "DRAW") {
                    Modifier.pointerInput(brushColorArgb, brushWidth) {
                        detectDragGestures(
                            onDragStart = { off ->
                                activeLiveStroke.clear()
                                activeLiveStroke.add(StrokePoint((off.x / size.width).coerceIn(0f, 1f), (off.y / size.height).coerceIn(0f, 1f)))
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                activeLiveStroke.add(StrokePoint((change.position.x / size.width).coerceIn(0f, 1f), (change.position.y / size.height).coerceIn(0f, 1f)))
                            },
                            onDragEnd = {
                                if (activeLiveStroke.size >= 2) {
                                    onAddStroke(
                                        DrawStroke(
                                            id = "st_${UUID.randomUUID().toString().take(6)}",
                                            points = activeLiveStroke.toList(),
                                            colorArgb = brushColorArgb,
                                            widthNorm = brushWidth
                                        )
                                    )
                                }
                                activeLiveStroke.clear()
                            },
                            onDragCancel = { activeLiveStroke.clear() }
                        )
                    }
                } else if (isInteractiveRetouch && retouchMode == "HEAL") {
                    Modifier.pointerInput(Unit) {
                        detectTapGestures { off ->
                            onAddHealSpot(
                                (off.x / size.width).coerceIn(0f, 1f),
                                (off.y / size.height).coerceIn(0f, 1f)
                            )
                        }
                    }
                } else if (uiState.photoSplitCompare) {
                    Modifier.pointerInput(Unit) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            onSplitPositionChange((change.position.x / size.width).coerceIn(0.05f, 0.95f))
                        }
                    }
                } else {
                    Modifier
                        .pointerInput(imageAspect) {
                            detectTransformGestures { centroid, pan, zoom, _ ->
                                val next = com.example.ui.components.ViewportMath.applyCentroidGesture(
                                    current = com.example.ui.components.ViewportTransform(zoomScale, panOffset.x, panOffset.y, 0f),
                                    zoomChange = zoom,
                                    panChange = pan,
                                    rotationChange = 0f,
                                    centroid = centroid,
                                    viewportWidth = size.width.toFloat(),
                                    viewportHeight = size.height.toFloat(),
                                    minScale = 1f,
                                    maxScale = 8f,
                                    allowRotation = false,
                                    contentAspect = imageAspect
                                )
                                zoomScale = next.scale
                                panOffset = Offset(next.panX, next.panY)
                            }
                        }
                        .pointerInput(imageAspect) {
                            detectTapGestures(
                                onDoubleTap = { tap ->
                                    if (zoomScale > 1.25f) {
                                        zoomScale = 1f
                                        panOffset = Offset.Zero
                                    } else {
                                        val next = com.example.ui.components.ViewportMath.applyCentroidGesture(
                                            current = com.example.ui.components.ViewportTransform(zoomScale, panOffset.x, panOffset.y, 0f),
                                            zoomChange = 2.5f / zoomScale.coerceAtLeast(0.1f),
                                            panChange = Offset.Zero,
                                            rotationChange = 0f,
                                            centroid = tap,
                                            viewportWidth = size.width.toFloat(),
                                            viewportHeight = size.height.toFloat(),
                                            minScale = 1f,
                                            maxScale = 8f,
                                            allowRotation = false,
                                        contentAspect = imageAspect
                                        )
                                        zoomScale = next.scale
                                        panOffset = Offset(next.panX, next.panY)
                                    }
                                }
                            )
                        }
                }

                BoxWithConstraints(
                    modifier = Modifier.fillMaxSize().padding(10.dp).then(if (imageGesture) Modifier else gestureMod),
                    contentAlignment = Alignment.Center
                ) {
                    val fittedWidth = minOf(maxWidth, maxHeight * imageAspect)
                    val fittedHeight = fittedWidth / imageAspect
                    Box(
                        modifier = Modifier
                            .width(fittedWidth).height(fittedHeight)
                            .graphicsLayer {
                                scaleX = zoomScale
                                scaleY = zoomScale
                                translationX = panOffset.x
                                translationY = panOffset.y
                            }
                            .then(if (imageGesture) gestureMod else Modifier),
                        contentAlignment = Alignment.Center
                    ) {
                    if (uiState.photoSplitCompare && originalBitmap != null) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val bmpW = canvasBitmap.width.toFloat()
                            val bmpH = canvasBitmap.height.toFloat()
                            val scale = minOf(size.width / bmpW, size.height / bmpH)
                            val drawW = (bmpW * scale).toInt()
                            val drawH = (bmpH * scale).toInt()
                            val left = ((size.width - drawW) / 2f).toInt()
                            val top = ((size.height - drawH) / 2f).toInt()
                            val splitX = left + drawW * uiState.photoSplitPosition

                            // Draw After (full)
                            drawImage(
                                image = canvasBitmap.asImageBitmap(),
                                dstOffset = IntOffset(left, top),
                                dstSize = IntSize(drawW, drawH)
                            )
                            // Clip Before on left side
                            clipRect(right = splitX) {
                                drawImage(
                                    image = originalBitmap.asImageBitmap(),
                                    dstOffset = IntOffset(left, top),
                                    dstSize = IntSize(drawW, drawH)
                                )
                            }
                            drawLine(
                                color = Color(0xFFE8A838),
                                start = Offset(splitX, top.toFloat()),
                                end = Offset(splitX, (top + drawH).toFloat()),
                                strokeWidth = 3f
                            )
                        }
                    } else {
                        Image(
                            bitmap = canvasBitmap.asImageBitmap(),
                            contentDescription = stringResource(R.string.cd_photo_canvas),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    // Live drawing stroke preview
                    if (activeLiveStroke.size >= 2) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val path = Path().apply {
                                moveTo(activeLiveStroke.first().x * size.width, activeLiveStroke.first().y * size.height)
                                activeLiveStroke.drop(1).forEach { pt ->
                                    lineTo(pt.x * size.width, pt.y * size.height)
                                }
                            }
                            drawPath(path, Color(brushColorArgb.toInt()), style = Stroke(width = brushWidth * size.minDimension))
                        }
                    }

                    // Optional rule-of-thirds composition grid
                    if (showCompositionGrid) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val line = Color.White.copy(alpha = 0.3f)
                            drawLine(line, Offset(size.width / 3f, 0f), Offset(size.width / 3f, size.height), 1f)
                            drawLine(line, Offset(size.width * 2f / 3f, 0f), Offset(size.width * 2f / 3f, size.height), 1f)
                            drawLine(line, Offset(0f, size.height / 3f), Offset(size.width, size.height / 3f), 1f)
                            drawLine(line, Offset(0f, size.height * 2f / 3f), Offset(size.width, size.height * 2f / 3f), 1f)
                        }
                    }
                    }
                }
            } else {
                if (uiState.isRenderingPhoto) CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                else Text("Unable to load photo", style = MaterialTheme.typography.bodyMedium)
            }

            // Floating Live RGB Histogram
            if (showLiveHistogram) {
                StudioScopeView(
                    histogram = uiState.photoHistogram,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .size(width = 112.dp, height = 62.dp)
                )
            }

            // Mode badge + Quick/Pro toggle top-left
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                WorkspaceModeToggle(mode = uiState.workspaceMode, onModeChange = onWorkspaceModeChange)
                if (uiState.isRenderingPhoto) {
                    StudioBadge(text = "Rendering", color = MaterialTheme.colorScheme.primary)
                } else if (uiState.photoCompareActive) {
                    StudioBadge(text = "ORIGINAL", color = MaterialTheme.colorScheme.secondary)
                } else if (uiState.photoSplitCompare) {
                    StudioBadge(text = "BEFORE | AFTER", color = MaterialTheme.colorScheme.primary)
                }
            }

            if (canvasBitmap != null) {
                Row(modifier = Modifier.align(Alignment.BottomStart).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { zoomScale = 1f; panOffset = Offset.Zero }) { Text("${(zoomScale * 100).toInt()}% · Fit") }
                    if (!isInteractiveRetouch && !uiState.photoSplitCompare) {
                        TextButton(onClick = { onSetCompare(!uiState.photoCompareActive) }) {
                            Text(if (uiState.photoCompareActive) "After" else "Before")
                        }
                    }
                }
            }
            if (isInteractiveRetouch) {
                StudioBadge(
                    text = if (retouchMode == "HEAL") "Tap image to spot-heal" else "Drag image to paint",
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp)
                )
            }
        }
        },
        controls = { panelHeight, wide ->
        // Bottom Tool Control Panel
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = if (wide) Modifier.fillMaxSize() else Modifier.fillMaxWidth()
        ) {
            Column(modifier = if (wide) Modifier.fillMaxSize() else Modifier.fillMaxWidth()) {
                // Active Tool Body (compact scrollable dock)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (wide) Modifier.weight(1f) else Modifier.height(panelHeight))
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    when (activeTab) {
                        PhotoToolTab.ADJUST -> PhotoAdjustPanel(pState, uiState.workspaceMode, onUpdatePhoto, onReset)
                        PhotoToolTab.LOOKS -> PhotoLooksPanel(
                            activeLookId = pState.activeLookId,
                            customPresets = customPresets,
                            onApplyLook = onApplyLook,
                            onOpenSaveLook = {
                                saveLookName = ""
                                showSaveLookDialog = true
                            }
                        )
                        PhotoToolTab.CURVES -> PhotoCurvesPanel(pState, onUpdateCurve)
                        PhotoToolTab.HSL -> PhotoHslPanel(pState, onUpdateHsl)
                        PhotoToolTab.GRADE -> PhotoGradePanel(pState, onUpdateWheel)
                        PhotoToolTab.CROP -> PhotoTransformPanel(pState, onUpdateTransform)
                        PhotoToolTab.LAYERS -> PhotoLayersPanel(pState, onUpdateLayer, onUpdatePhoto)
                        PhotoToolTab.ENHANCE -> PhotoEnhancePanel(pState, onUpdatePhoto)
                        PhotoToolTab.RETOUCH -> PhotoRetouchPanel(
                            retouchMode = retouchMode,
                            onModeChange = { retouchMode = it },
                            brushColorArgb = brushColorArgb,
                            onColorChange = { brushColorArgb = it },
                            brushWidth = brushWidth,
                            onWidthChange = { brushWidth = it },
                            strokeCount = pState.drawStrokes.size,
                            healCount = pState.healSpots.size,
                            onClearStrokes = onClearStrokes,
                            onClearHeals = onClearHeals
                        )
                        PhotoToolTab.TEXT -> PhotoTextPanel(pState, onAddText, onRemoveText)
                        PhotoToolTab.FRAME -> PhotoFramePanel(pState, onUpdatePhoto)
                    }
                }

                // Tool Category Tab Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    availableTabs.forEach { tab ->
                        val selected = tab == activeTab
                        val icon = when (tab) {
                            PhotoToolTab.ADJUST -> Icons.Default.Tune
                            PhotoToolTab.LOOKS -> Icons.Default.FilterVintage
                            PhotoToolTab.CURVES -> Icons.Default.ShowChart
                            PhotoToolTab.HSL -> Icons.Default.Palette
                            PhotoToolTab.GRADE -> Icons.Default.Gradient
                            PhotoToolTab.CROP -> Icons.Default.Crop
                            PhotoToolTab.LAYERS -> Icons.Default.Layers
                            PhotoToolTab.ENHANCE -> Icons.Default.AutoAwesome
                            PhotoToolTab.RETOUCH -> Icons.Default.Healing
                            PhotoToolTab.TEXT -> Icons.Default.TextFields
                            PhotoToolTab.FRAME -> Icons.Default.ViewCompact
                        }
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                .clickable { activeTab = tab }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .testTag("photo_tab_${tab.name.lowercase()}"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(
                                icon,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                tab.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
        }
    )

    if (showSaveLookDialog) {
        AlertDialog(
            onDismissRequest = { showSaveLookDialog = false },
            title = { Text("Save Reusable Look Preset") },
            text = {
                OutlinedTextField(
                    value = saveLookName,
                    onValueChange = { saveLookName = it },
                    singleLine = true,
                    label = { Text("Preset Name") },
                    placeholder = { Text("e.g. Moody Amber 800") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onSaveCustomLook(saveLookName)
                    showSaveLookDialog = false
                }) { Text("Save Preset") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveLookDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun PhotoAdjustPanel(
    s: PhotoEditState,
    mode: WorkspaceMode,
    onUpdate: ((PhotoEditState) -> PhotoEditState, String) -> Unit,
    onReset: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Light & Color", style = MaterialTheme.typography.titleSmall)
            TextButton(onClick = onReset, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("Reset All")
            }
        }
        StudioSlider("Exposure", s.exposure, -2f..2f, formatValue = { "%+.2f EV".format(it) }) { v -> onUpdate({ it.copy(exposure = v) }, "Exposure") }
        StudioSlider("Contrast", s.contrast, -100f..100f) { v -> onUpdate({ it.copy(contrast = v) }, "Contrast") }
        StudioSlider("Highlights", s.highlights, -100f..100f) { v -> onUpdate({ it.copy(highlights = v) }, "Highlights") }
        StudioSlider("Shadows", s.shadows, -100f..100f) { v -> onUpdate({ it.copy(shadows = v) }, "Shadows") }
        if (mode == WorkspaceMode.PRO) {
            StudioSlider("Whites", s.whites, -100f..100f) { v -> onUpdate({ it.copy(whites = v) }, "Whites") }
            StudioSlider("Blacks", s.blacks, -100f..100f) { v -> onUpdate({ it.copy(blacks = v) }, "Blacks") }
        }
        StudioSlider("Temperature", s.temperature, -100f..100f) { v -> onUpdate({ it.copy(temperature = v) }, "Temp") }
        StudioSlider("Tint", s.tint, -100f..100f) { v -> onUpdate({ it.copy(tint = v) }, "Tint") }
        StudioSlider("Vibrance", s.vibrance, -100f..100f) { v -> onUpdate({ it.copy(vibrance = v) }, "Vibrance") }
        StudioSlider("Saturation", s.saturation, -100f..100f) { v -> onUpdate({ it.copy(saturation = v) }, "Saturation") }
        StudioSlider("Clarity", s.clarity, -100f..100f) { v -> onUpdate({ it.copy(clarity = v) }, "Clarity") }
        StudioSlider("Sharpen", s.sharpen, 0f..100f) { v -> onUpdate({ it.copy(sharpen = v) }, "Sharpen") }
        StudioSlider("Denoise", s.denoise, 0f..100f) { v -> onUpdate({ it.copy(denoise = v) }, "Denoise") }
        StudioSlider("Film Grain", s.grain, 0f..100f) { v -> onUpdate({ it.copy(grain = v) }, "Grain") }
        StudioSlider("Fade", s.fade, 0f..100f) { v -> onUpdate({ it.copy(fade = v) }, "Fade") }
        StudioSlider("Vignette", s.vignette, -100f..100f) { v -> onUpdate({ it.copy(vignette = v) }, "Vignette") }
    }
}

@Composable
private fun PhotoLooksPanel(
    activeLookId: String,
    customPresets: List<LookPreset>,
    onApplyLook: (LookPreset) -> Unit,
    onOpenSaveLook: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("LUTs & Film Emulations", style = MaterialTheme.typography.titleSmall)
            OutlinedButton(onClick = onOpenSaveLook, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp), modifier = Modifier.testTag("save_custom_look_button")) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("Save Look", style = MaterialTheme.typography.labelMedium)
            }
        }
        val allLooks = remember(customPresets) { customPresets + StudioPresets.looks }
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            allLooks.forEach { preset ->
                val selected = activeLookId == preset.id
                Column(
                    modifier = Modifier
                        .width(86.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)
                        .border(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                        .clickable { onApplyLook(preset) }
                        .padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(preset.accentColorHex.toInt()))
                    )
                    Text(preset.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (preset.isCustom) "Custom" else preset.category, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun PhotoCurvesPanel(
    s: PhotoEditState,
    onUpdateCurve: (CurveChannel, List<CurvePoint>) -> Unit
) {
    var channel by remember { mutableStateOf(CurveChannel.LUMA) }
    val activePoints = when (channel) {
        CurveChannel.LUMA -> s.lumaCurve
        CurveChannel.RED -> s.redCurve
        CurveChannel.GREEN -> s.greenCurve
        CurveChannel.BLUE -> s.blueCurve
    }
    val strokeColor = when (channel) {
        CurveChannel.LUMA -> HistLuma
        CurveChannel.RED -> HistRed
        CurveChannel.GREEN -> HistGreen
        CurveChannel.BLUE -> HistBlue
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        InteractiveToneCurveEditor(
            points = activePoints,
            strokeColor = strokeColor,
            onPointsChange = { onUpdateCurve(channel, it) },
            modifier = Modifier.size(148.dp)
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Tone Curve (${channel.label})", style = MaterialTheme.typography.titleSmall)
            Text("Drag points to shape shadows, midtones & highlights.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                CurveChannel.entries.forEach { ch ->
                    FilterChip(
                        selected = ch == channel,
                        onClick = { channel = ch },
                        label = { Text(ch.label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            OutlinedButton(onClick = { onUpdateCurve(channel, defaultCurve()) }) {
                Text("Reset Curve")
            }
        }
    }
}

@Composable
private fun PhotoHslPanel(
    s: PhotoEditState,
    onUpdateHsl: (HslChannel, HslShift) -> Unit
) {
    var activeCh by remember { mutableStateOf(HslChannel.RED) }
    val shift = s.hslAdjustments[activeCh.name] ?: HslShift()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            HslChannel.entries.forEach { ch ->
                FilterChip(
                    selected = ch == activeCh,
                    onClick = { activeCh = ch },
                    label = { Text(ch.label, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }
        StudioSlider("${activeCh.label} Hue", shift.hueShift, -30f..30f, formatValue = { "%+.0f°".format(it) }) {
            onUpdateHsl(activeCh, shift.copy(hueShift = it))
        }
        StudioSlider("${activeCh.label} Saturation", shift.saturation, -100f..100f) {
            onUpdateHsl(activeCh, shift.copy(saturation = it))
        }
        StudioSlider("${activeCh.label} Luminance", shift.luminance, -100f..100f) {
            onUpdateHsl(activeCh, shift.copy(luminance = it))
        }
    }
}

@Composable
private fun PhotoGradePanel(
    s: PhotoEditState,
    onUpdateWheel: (String, ColorWheelValue) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("3-Way Color Wheels (Double-tap to reset)", style = MaterialTheme.typography.titleSmall)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            ColorGradingWheel("Shadows", s.shadowsWheel, onChange = { onUpdateWheel("Shadows", it) })
            ColorGradingWheel("Midtones", s.midtonesWheel, onChange = { onUpdateWheel("Midtones", it) })
            ColorGradingWheel("Highlights", s.highlightsWheel, onChange = { onUpdateWheel("Highlights", it) })
        }
    }
}

@Composable
private fun PhotoTransformPanel(
    s: PhotoEditState,
    onUpdateTransform: ((CropTransformState) -> CropTransformState, String) -> Unit
) {
    val t = s.transform
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AspectRatioOption.entries.forEach { ratio ->
                FilterChip(
                    selected = t.aspectRatio == ratio,
                    onClick = { onUpdateTransform({ it.copy(aspectRatio = ratio) }, "Crop ${ratio.label}") },
                    label = { Text(ratio.label, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onUpdateTransform({ it.copy(quarterTurns = (it.quarterTurns + 1) % 4) }, "Rotate 90°") }) {
                Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("90°")
            }
            OutlinedButton(onClick = { onUpdateTransform({ it.copy(flipHorizontal = !it.flipHorizontal) }, "Flip H") }) {
                Icon(Icons.Default.Flip, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Flip H")
            }
            OutlinedButton(onClick = { onUpdateTransform({ it.copy(flipVertical = !it.flipVertical) }, "Flip V") }) {
                Text("Flip V")
            }
        }
        StudioSlider("Straighten", t.rotationDeg, -45f..45f, formatValue = { "%+.1f°".format(it) }) { v -> onUpdateTransform({ it.copy(rotationDeg = v) }, "Straighten") }
        StudioSlider("Perspective H (Keystone)", t.perspectiveH * 100f, -100f..100f) { v -> onUpdateTransform({ it.copy(perspectiveH = v / 100f) }, "Perspective H") }
        StudioSlider("Perspective V (Keystone)", t.perspectiveV * 100f, -100f..100f) { v -> onUpdateTransform({ it.copy(perspectiveV = v / 100f) }, "Perspective V") }
        StudioSlider("Lens Correction", t.lensDistortion * 100f, -100f..100f) { v -> onUpdateTransform({ it.copy(lensDistortion = v / 100f) }, "Lens") }
    }
}

@Composable
private fun PhotoLayersPanel(
    s: PhotoEditState,
    onUpdateLayer: (String, (EditorLayer) -> EditorLayer) -> Unit,
    onUpdatePhoto: ((PhotoEditState) -> PhotoEditState, String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Non-Destructive Layer Stack", style = MaterialTheme.typography.titleSmall)
        s.layers.forEach { layer ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(10.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text(layer.name, style = MaterialTheme.typography.titleSmall)
                        Text("${layer.type} · ${layer.blendMode.label}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { onUpdateLayer(layer.id) { it.copy(visible = !it.visible) } }) {
                        Icon(if (layer.visible) Icons.Default.Visibility else Icons.Default.VisibilityOff, contentDescription = "Toggle layer visibility")
                    }
                }
                if (layer.type != "IMAGE") {
                    StudioSlider("Opacity", layer.opacity * 100f, 0f..100f, defaultValue = 100f, formatValue = { "%.0f%%".format(it) }) { v ->
                        onUpdateLayer(layer.id) { it.copy(opacity = v / 100f) }
                    }
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        BlendModeOption.entries.take(6).forEach { mode ->
                            FilterChip(
                                selected = layer.blendMode == mode,
                                onClick = { onUpdateLayer(layer.id) { it.copy(blendMode = mode) } },
                                label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
            }
        }
        StudioSlider("Double Exposure Ghost", s.doubleExposureOpacity * 100f, 0f..100f, formatValue = { "%.0f%%".format(it) }) { v ->
            onUpdatePhoto({ it.copy(doubleExposureOpacity = v / 100f) }, "Double Exposure")
        }
    }
}

@Composable
private fun PhotoEnhancePanel(
    s: PhotoEditState,
    onUpdate: ((PhotoEditState) -> PhotoEditState, String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Offline Intelligent Enhancement & Cutout", style = MaterialTheme.typography.titleSmall)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Auto-Enhance (Levels & Tone)", style = MaterialTheme.typography.bodyMedium)
                Text("On-device histogram stretch & vibrance balance", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = s.autoEnhanceEnabled, onCheckedChange = { v -> onUpdate({ it.copy(autoEnhanceEnabled = v) }, "Auto Enhance") })
        }
        StudioSlider("Portrait Skin Smoothing", s.portraitSmooth, 0f..100f) { v -> onUpdate({ it.copy(portraitSmooth = v) }, "Portrait") }
        StudioSlider("Deblur / Deconvolution", s.deblurAmount, 0f..100f) { v -> onUpdate({ it.copy(deblurAmount = v) }, "Deblur") }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("2× Bicubic Export Upscale", style = MaterialTheme.typography.bodyMedium)
            Switch(checked = s.upscale2x, onCheckedChange = { v -> onUpdate({ it.copy(upscale2x = v) }, "Upscale 2x") })
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("RAW Linear Lift", style = MaterialTheme.typography.bodyMedium)
            Switch(checked = s.rawLinearBoost, onCheckedChange = { v -> onUpdate({ it.copy(rawLinearBoost = v) }, "RAW Lift") })
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Remove Backdrop (Corner-Sampled)", style = MaterialTheme.typography.bodyMedium)
            Switch(checked = s.removeBackground, onCheckedChange = { v -> onUpdate({ it.copy(removeBackground = v) }, "Remove BG") })
        }
        if (s.removeBackground) {
            StudioSlider("Cutout Tolerance", s.bgTolerance * 100f, 5f..65f, defaultValue = 28f, formatValue = { "%.0f%%".format(it) }) { v ->
                onUpdate({ it.copy(bgTolerance = v / 100f) }, "BG Tolerance")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    0x00000000L to "Alpha",
                    0xFFFFFFFFL to "White",
                    0xFF141418L to "Charcoal",
                    0xFFE8A838L to "Amber"
                ).forEach { (col, lbl) ->
                    FilterChip(
                        selected = s.bgReplacementColorArgb == col,
                        onClick = { onUpdate({ it.copy(bgReplacementColorArgb = col) }, "BG Color") },
                        label = { Text(lbl, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
        }
    }
}

@Composable
private fun PhotoRetouchPanel(
    retouchMode: String,
    onModeChange: (String) -> Unit,
    brushColorArgb: Long,
    onColorChange: (Long) -> Unit,
    brushWidth: Float,
    onWidthChange: (Float) -> Unit,
    strokeCount: Int,
    healCount: Int,
    onClearStrokes: () -> Unit,
    onClearHeals: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = retouchMode == "HEAL",
                onClick = { onModeChange("HEAL") },
                leadingIcon = { Icon(Icons.Default.Healing, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text("Spot Heal ($healCount)") }
            )
            FilterChip(
                selected = retouchMode == "DRAW",
                onClick = { onModeChange("DRAW") },
                leadingIcon = { Icon(Icons.Default.Brush, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text("Draw ($strokeCount)") }
            )
        }
        if (retouchMode == "DRAW") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf(0xFFE8A838L, 0xFFFFFFFFL, 0xFF18181DL, 0xFFEC6B5EL, 0xFF5B9BF8L, 0xFF34C78AL).forEach { argb ->
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(argb.toInt()))
                            .border(if (brushColorArgb == argb) 2.5.dp else 1.dp, if (brushColorArgb == argb) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                            .clickable { onColorChange(argb) }
                    )
                }
            }
            StudioSlider("Brush Size", brushWidth * 1000f, 4f..45f, defaultValue = 15f, formatValue = { "%.0fpx".format(it) }) {
                onWidthChange(it / 1000f)
            }
            OutlinedButton(onClick = onClearStrokes) { Text("Clear Strokes") }
        } else {
            Text("Tap directly on blemishes or distracting spots on the canvas to sample and blend nearby texture.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = onClearHeals) { Text("Clear Heal Spots") }
        }
    }
}

@Composable
private fun PhotoTextPanel(
    s: PhotoEditState,
    onAddText: (String, String, Long) -> Unit,
    onRemoveText: (String) -> Unit
) {
    var draft by remember { mutableStateOf("") }
    var style by remember { mutableStateOf("Sans") }
    var colorArgb by remember { mutableStateOf(0xFFFFFFFFL) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                placeholder = { Text("Add typography overlay…") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(onClick = {
                onAddText(draft, style, colorArgb)
                draft = ""
            }) { Text("Add") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Sans", "Display", "Mono").forEach { st ->
                FilterChip(selected = style == st, onClick = { style = st }, label = { Text(st, style = MaterialTheme.typography.labelSmall) })
            }
            Spacer(Modifier.width(6.dp))
            listOf(0xFFFFFFFFL, 0xFFE8A838L, 0xFF141418L).forEach { col ->
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color(col.toInt()))
                        .border(if (colorArgb == col) 2.dp else 1.dp, MaterialTheme.colorScheme.primary, CircleShape)
                        .clickable { colorArgb = col }
                )
            }
        }
        s.textOverlays.forEach { item ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("\"${item.text}\" · ${item.fontStyle}", style = MaterialTheme.typography.bodySmall)
                IconButton(onClick = { onRemoveText(item.id) }) {
                    Icon(Icons.Default.Delete, contentDescription = "Remove text", modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun PhotoFramePanel(
    s: PhotoEditState,
    onUpdate: ((PhotoEditState) -> PhotoEditState, String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        StudioSlider("Border Width", s.frame.widthPercent, 0f..14f, formatValue = { "%.1f%%".format(it) }) { v ->
            onUpdate({ it.copy(frame = it.frame.copy(widthPercent = v)) }, "Frame Width")
        }
        StudioSlider("Corner Radius", s.frame.cornerRadiusPercent, 0f..12f, formatValue = { "%.1f%%".format(it) }) { v ->
            onUpdate({ it.copy(frame = it.frame.copy(cornerRadiusPercent = v)) }, "Corner Radius")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                0xFFECECF1L to "Gallery White",
                0xFF121214L to "Obsidian",
                0xFFE8A838L to "Amber",
                0xFF2C2C36L to "Slate"
            ).forEach { (argb, lbl) ->
                FilterChip(
                    selected = s.frame.colorArgb == argb,
                    onClick = { onUpdate({ it.copy(frame = it.frame.copy(colorArgb = argb)) }, "Frame Color") },
                    label = { Text(lbl, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }
    }
}
