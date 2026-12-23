package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.model.ColorWheelValue
import com.example.model.CurvePoint
import com.example.model.HistogramData
import com.example.model.ScopeMode
import com.example.model.WorkspaceMode
import com.example.ui.theme.HistBlue
import com.example.ui.theme.HistGreen
import com.example.ui.theme.HistLuma
import com.example.ui.theme.HistRed
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Precision slider with label, monospace readout, and double-tap-to-reset behavior.
 */
@Composable
fun StudioSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    defaultValue: Float = 0f,
    formatValue: (Float) -> String = { if (range.start < 0f && it > 0f) "+%.0f".format(it) else "%.0f".format(it) },
    accentColor: Color = MaterialTheme.colorScheme.primary,
    testTag: String = "slider_${label.lowercase().replace(" ", "_")}",
    onValueChange: (Float) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(defaultValue) {
                    detectTapGestures(onDoubleTap = { onValueChange(defaultValue) })
                },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = formatValue(value),
                style = MaterialTheme.typography.labelSmall,
                color = if (kotlin.math.abs(value - defaultValue) > 0.01f) accentColor else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp)
                .testTag(testTag)
                .semantics { contentDescription = "$label slider" },
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
            )
        )
    }
}

/**
 * Compact Quick / Pro segmented pill toggle.
 */
@Composable
fun WorkspaceModeToggle(
    mode: WorkspaceMode,
    onModeChange: (WorkspaceMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
            .padding(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        WorkspaceMode.entries.forEach { item ->
            val selected = item == mode
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .clickable { onModeChange(item) }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
                    .testTag("mode_${item.name.lowercase()}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * Real-time RGB + Luma Histogram, Waveform, or Vectorscope visualization rendered via Compose Canvas.
 */
@Composable
fun StudioScopeView(
    histogram: HistogramData,
    scopeMode: ScopeMode = ScopeMode.HISTOGRAM,
    modifier: Modifier = Modifier
) {
    val bgColor = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.86f)
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .border(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
            .padding(6.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Subtle reference grid
            for (i in 1..3) {
                val gx = w * i / 4f
                drawLine(gridColor, Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
                val gy = h * i / 4f
                drawLine(gridColor, Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
            }

            when (scopeMode) {
                ScopeMode.HISTOGRAM -> {
                    fun drawChannel(bins: FloatArray, color: Color, fillAlpha: Float) {
                        val path = Path().apply {
                            moveTo(0f, h)
                            for (i in bins.indices) {
                                val x = (i.toFloat() / (bins.lastIndex.coerceAtLeast(1))) * w
                                val y = h - bins[i].coerceIn(0f, 1f) * (h * 0.92f)
                                lineTo(x, y)
                            }
                            lineTo(w, h)
                            close()
                        }
                        drawPath(path, color.copy(alpha = fillAlpha))
                        drawPath(path, color.copy(alpha = 0.9f), style = Stroke(width = 1.4f))
                    }
                    drawChannel(histogram.red, HistRed, 0.22f)
                    drawChannel(histogram.green, HistGreen, 0.22f)
                    drawChannel(histogram.blue, HistBlue, 0.22f)
                    drawChannel(histogram.luma, HistLuma, 0.14f)
                }

                ScopeMode.WAVEFORM -> {
                    val bins = histogram.luma
                    val colW = w / bins.size.coerceAtLeast(1)
                    bins.forEachIndexed { idx, v ->
                        val x = idx * colW + colW * 0.5f
                        val barH = v * h * 0.9f
                        drawLine(
                            color = HistLuma.copy(alpha = 0.55f),
                            start = Offset(x, h - barH * 0.35f),
                            end = Offset(x, h - barH),
                            strokeWidth = (colW * 0.7f).coerceAtLeast(1.5f),
                            cap = StrokeCap.Round
                        )
                    }
                }

                ScopeMode.VECTORSCOPE -> {
                    val cx = w / 2f
                    val cy = h / 2f
                    val r = min(w, h) * 0.44f
                    drawCircle(gridColor, r, Offset(cx, cy), style = Stroke(1.2f))
                    drawCircle(gridColor, r * 0.5f, Offset(cx, cy), style = Stroke(1f))
                    // Draw 6 color vector target ticks (R, Mg, B, Cy, G, Yl)
                    val targetColors = listOf(HistRed, Color(0xFFD96BF5), HistBlue, Color(0xFF3EC4D4), HistGreen, Color(0xFFE8D04E))
                    targetColors.forEachIndexed { idx, col ->
                        val angle = idx * (PI / 3.0)
                        val tx = cx + (cos(angle) * r * 0.78f).toFloat()
                        val ty = cy + (sin(angle) * r * 0.78f).toFloat()
                        drawCircle(col.copy(alpha = 0.85f), 4f, Offset(tx, ty))
                    }
                    // Plot RGB distribution cloud approximated from histogram channel balance
                    val bins = histogram.red.indices
                    for (i in bins step 2) {
                        val dr = histogram.red[i] - histogram.blue[i]
                        val dg = histogram.green[i] - histogram.luma[i]
                        val px = (cx + dr * r * 0.85f).coerceIn(cx - r, cx + r)
                        val py = (cy - dg * r * 0.85f).coerceIn(cy - r, cy + r)
                        drawCircle(Color(0xFFE8A838).copy(alpha = 0.6f), 2.5f, Offset(px, py))
                    }
                }
            }
        }
    }
}

/**
 * Interactive 5-point Catmull-Rom Tone Curve Editor Canvas.
 */
@Composable
fun InteractiveToneCurveEditor(
    points: List<CurvePoint>,
    strokeColor: Color,
    onPointsChange: (List<CurvePoint>) -> Unit,
    modifier: Modifier = Modifier
) {
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
    val bgColor = MaterialTheme.colorScheme.surfaceContainerLowest
    val sorted = remember(points) { points.sortedBy { it.x } }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
            .pointerInput(sorted) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val nx = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                    val ny = (1f - change.position.y / size.height.toFloat()).coerceIn(0f, 1f)
                    // Move nearest control point
                    val nearestIdx = sorted.indices.minByOrNull { idx ->
                        val dx = sorted[idx].x - nx
                        val dy = sorted[idx].y - ny
                        dx * dx + dy * dy
                    } ?: return@detectDragGestures

                    val updated = sorted.toMutableList()
                    val minX = if (nearestIdx == 0) 0f else (updated[nearestIdx - 1].x + 0.05f)
                    val maxX = if (nearestIdx == updated.lastIndex) 1f else (updated[nearestIdx + 1].x - 0.05f)
                    updated[nearestIdx] = CurvePoint(
                        x = if (nearestIdx == 0) 0f else if (nearestIdx == updated.lastIndex) 1f else nx.coerceIn(minX, maxX),
                        y = ny
                    )
                    onPointsChange(updated)
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(10.dp)) {
            val w = size.width
            val h = size.height

            // 4x4 grid + diagonal identity
            for (i in 1..3) {
                drawLine(gridColor, Offset(w * i / 4f, 0f), Offset(w * i / 4f, h), 1f)
                drawLine(gridColor, Offset(0f, h * i / 4f), Offset(w, h * i / 4f), 1f)
            }
            drawLine(gridColor.copy(alpha = 0.6f), Offset(0f, h), Offset(w, 0f), 1.5f)

            // Smooth curve polyline via PhotoRenderEngine evaluator
            val path = Path()
            val samples = 64
            for (s in 0..samples) {
                val x = s / samples.toFloat()
                val y = com.example.engine.PhotoRenderEngine.evaluateCurve(sorted, x)
                val px = x * w
                val py = (1f - y) * h
                if (s == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            drawPath(path, strokeColor, style = Stroke(width = 3.2f, cap = StrokeCap.Round))

            // Control points
            sorted.forEach { pt ->
                val center = Offset(pt.x * w, (1f - pt.y) * h)
                drawCircle(bgColor, 9f, center)
                drawCircle(strokeColor, 7f, center, style = Stroke(width = 2.5f))
                drawCircle(Color.White, 2.5f, center)
            }
        }
    }
}

/**
 * Interactive 3-way Color Grading Wheel (Lift / Gamma / Gain).
 */
@Composable
fun ColorGradingWheel(
    label: String,
    value: ColorWheelValue,
    onChange: (ColorWheelValue) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .size(96.dp)
                .clip(CircleShape)
                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                .pointerInput(value) {
                    detectTapGestures(
                        onDoubleTap = { onChange(ColorWheelValue()) },
                        onTap = { offset ->
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val dx = offset.x - cx
                            val dy = offset.y - cy
                            val r = min(cx, cy).coerceAtLeast(1f)
                            val sat = (sqrt(dx * dx + dy * dy) / r).coerceIn(0f, 1f)
                            val hue = ((atan2(dy, dx) * 180.0 / PI) + 360.0).toFloat() % 360f
                            onChange(value.copy(hue = hue, saturation = sat))
                        }
                    )
                }
                .pointerInput(value) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val dx = change.position.x - cx
                        val dy = change.position.y - cy
                        val r = min(cx, cy).coerceAtLeast(1f)
                        val sat = (sqrt(dx * dx + dy * dy) / r).coerceIn(0f, 1f)
                        val hue = ((atan2(dy, dx) * 180.0 / PI) + 360.0).toFloat() % 360f
                        onChange(value.copy(hue = hue, saturation = sat))
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val radius = size.minDimension / 2f
                val center = Offset(size.width / 2f, size.height / 2f)
                // Sweep hue wheel
                drawCircle(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            Color(0xFFE05A5A),
                            Color(0xFFE8A838),
                            Color(0xFFE8E050),
                            Color(0xFF4CC37A),
                            Color(0xFF3EC4D4),
                            Color(0xFF5B9BF8),
                            Color(0xFFB388F5),
                            Color(0xFFE05AA8),
                            Color(0xFFE05A5A)
                        ),
                        center = center
                    ),
                    radius = radius,
                    center = center
                )
                // Neutral center fade
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF282830), Color(0xFF282830).copy(alpha = 0.25f), Color.Transparent),
                        center = center,
                        radius = radius
                    ),
                    radius = radius,
                    center = center
                )
                // Crosshair
                drawLine(Color.White.copy(alpha = 0.22f), Offset(center.x - radius, center.y), Offset(center.x + radius, center.y), 1f)
                drawLine(Color.White.copy(alpha = 0.22f), Offset(center.x, center.y - radius), Offset(center.x, center.y + radius), 1f)

                // Active puck
                val rad = value.hue * (PI / 180.0)
                val px = center.x + (cos(rad) * value.saturation * radius * 0.88f).toFloat()
                val py = center.y + (sin(rad) * value.saturation * radius * 0.88f).toFloat()
                drawCircle(Color.Black.copy(alpha = 0.6f), 8.dp.toPx(), Offset(px, py))
                drawCircle(Color.White, 6.dp.toPx(), Offset(px, py), style = Stroke(width = 2.dp.toPx()))
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (value.saturation < 0.02f) "Neutral" else "%.0f° · %.0f%%".format(value.hue, value.saturation * 100f),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun StudioBadge(
    text: String,
    color: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = color.copy(alpha = 0.14f),
        border = androidx.compose.foundation.BorderStroke(0.5.dp, color.copy(alpha = 0.45f)),
        modifier = modifier
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}
