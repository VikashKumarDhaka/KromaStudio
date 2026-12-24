package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlin.math.abs

data class ViewportTransform(
    val scale: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f,
    val rotationDeg: Float = 0f
) {
    val isDefault: Boolean
        get() = abs(scale - 1f) < 0.02f && abs(panX) < 1f && abs(panY) < 1f && abs(rotationDeg) < 0.5f
}

/**
 * Pure, testable math for centroid-anchored pinch zoom and intelligent pan boundaries.
 */
object ViewportMath {
    fun applyCentroidGesture(
        current: ViewportTransform,
        zoomChange: Float,
        panChange: Offset,
        rotationChange: Float,
        centroid: Offset,
        viewportWidth: Float,
        viewportHeight: Float,
        minScale: Float = 1f,
        maxScale: Float = 8f,
        allowRotation: Boolean = true
    ): ViewportTransform {
        val nextScale = (current.scale * zoomChange).coerceIn(minScale, maxScale)
        val factor = if (current.scale > 0.001f) nextScale / current.scale else 1f
        val center = Offset(viewportWidth / 2f, viewportHeight / 2f)
        val deltaFromCenter = centroid - center

        // Keep the exact pixel under the pinch centroid anchored while scaling
        val rawPanX = (current.panX - deltaFromCenter.x) * factor + deltaFromCenter.x + panChange.x
        val rawPanY = (current.panY - deltaFromCenter.y) * factor + deltaFromCenter.y + panChange.y

        val clamped = clampPan(rawPanX, rawPanY, nextScale, viewportWidth, viewportHeight)
        val nextRot = if (allowRotation) {
            snapAngleIfClose((current.rotationDeg + rotationChange) % 360f)
        } else {
            current.rotationDeg
        }
        return ViewportTransform(nextScale, clamped.x, clamped.y, nextRot)
    }

    fun clampPan(
        panX: Float,
        panY: Float,
        scale: Float,
        viewportWidth: Float,
        viewportHeight: Float
    ): Offset {
        if (scale <= 1.01f) return Offset.Zero
        val maxX = ((viewportWidth * (scale - 1f)) * 0.55f).coerceAtLeast(0f)
        val maxY = ((viewportHeight * (scale - 1f)) * 0.55f).coerceAtLeast(0f)
        return Offset(panX.coerceIn(-maxX, maxX), panY.coerceIn(-maxY, maxY))
    }

    fun snapAngleIfClose(angleDeg: Float, thresholdDeg: Float = 2.5f): Float {
        val normalized = ((angleDeg % 360f) + 360f) % 360f
        val targets = floatArrayOf(0f, 90f, 180f, 270f, 360f)
        for (t in targets) {
            if (abs(normalized - t) <= thresholdDeg) return if (t == 360f) 0f else t
        }
        return if (normalized > 180f) normalized - 360f else normalized
    }
}

/**
 * Unified GPU-accelerated interactive preview canvas.
 * Shared across Photo Studio, Passport Studio, Collage Studio, and Print & Frame Studio.
 * Uses graphicsLayer so pinch/pan/rotate never trigger bitmap re-renders or layout passes.
 */
@Composable
fun InteractiveCanvasViewport(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    allowRotation: Boolean = false,
    minScale: Float = 1f,
    maxScale: Float = 8f,
    showOverlayHud: Boolean = true,
    resetKey: Any? = null,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.(ViewportTransform) -> Unit
) {
    var transform by remember(resetKey) { mutableStateOf(ViewportTransform()) }
    var animateSnap by remember { mutableStateOf(false) }

    val renderScale by animateFloatAsState(
        targetValue = transform.scale,
        animationSpec = if (animateSnap) spring(stiffness = Spring.StiffnessMediumLow) else spring(stiffness = Spring.StiffnessHigh),
        label = "viewportScale"
    )
    val renderPanX by animateFloatAsState(
        targetValue = transform.panX,
        animationSpec = if (animateSnap) spring(stiffness = Spring.StiffnessMediumLow) else spring(stiffness = Spring.StiffnessHigh),
        label = "viewportPanX"
    )
    val renderPanY by animateFloatAsState(
        targetValue = transform.panY,
        animationSpec = if (animateSnap) spring(stiffness = Spring.StiffnessMediumLow) else spring(stiffness = Spring.StiffnessHigh),
        label = "viewportPanY"
    )
    val renderRot by animateFloatAsState(
        targetValue = transform.rotationDeg,
        animationSpec = if (animateSnap) spring(stiffness = Spring.StiffnessMediumLow) else spring(stiffness = Spring.StiffnessHigh),
        label = "viewportRot"
    )

    // Keep state usable even when gestures are externally toggled off
    var lastTapReset by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = modifier
            .clipToBounds()
            .then(
                if (enabled) {
                    Modifier
                        .pointerInput(allowRotation, minScale, maxScale) {
                            detectTapGestures(
                                onDoubleTap = { tapOffset ->
                                    animateSnap = true
                                    transform = if (transform.scale > 1.25f) {
                                        ViewportTransform()
                                    } else {
                                        ViewportMath.applyCentroidGesture(
                                            current = transform,
                                            zoomChange = 2.5f / transform.scale.coerceAtLeast(0.1f),
                                            panChange = Offset.Zero,
                                            rotationChange = 0f,
                                            centroid = tapOffset,
                                            viewportWidth = size.width.toFloat(),
                                            viewportHeight = size.height.toFloat(),
                                            minScale = minScale,
                                            maxScale = maxScale,
                                            allowRotation = false
                                        )
                                    }
                                    lastTapReset += 1f
                                }
                            )
                        }
                        .pointerInput(allowRotation, minScale, maxScale) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                animateSnap = false
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val pressed = event.changes.filter { it.pressed }
                                    if (pressed.isEmpty()) break

                                    val shouldPan = pressed.size >= 2 || transform.scale > 1.03f
                                    if (shouldPan) {
                                        val zoom = event.calculateZoom()
                                        val pan = event.calculatePan()
                                        val rot = if (allowRotation && pressed.size >= 2) event.calculateRotation() else 0f
                                        val centroid = event.calculateCentroid(useCurrent = true)
                                        if (zoom != 1f || pan != Offset.Zero || rot != 0f) {
                                            transform = ViewportMath.applyCentroidGesture(
                                                current = transform,
                                                zoomChange = zoom,
                                                panChange = pan,
                                                rotationChange = rot,
                                                centroid = centroid,
                                                viewportWidth = size.width.toFloat(),
                                                viewportHeight = size.height.toFloat(),
                                                minScale = minScale,
                                                maxScale = maxScale,
                                                allowRotation = allowRotation
                                            )
                                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                                        }
                                    }
                                }
                            }
                        }
                } else {
                    Modifier
                }
            ),
        contentAlignment = contentAlignment
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = renderScale
                    scaleY = renderScale
                    translationX = renderPanX
                    translationY = renderPanY
                    rotationZ = renderRot
                },
            contentAlignment = contentAlignment
        ) {
            content(transform)
        }

        if (showOverlayHud && !transform.isDefault) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(10.dp)
                    .clickable {
                        animateSnap = true
                        transform = ViewportTransform()
                    }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.Default.FitScreen, contentDescription = "Reset zoom", modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(
                        "${(transform.scale * 100).toInt()}%${if (abs(transform.rotationDeg) > 1f) " · ${transform.rotationDeg.toInt()}°" else ""} · Fit",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
    }
}
