package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.model.ColorWheelValue
import com.example.model.CurvePoint
import com.example.model.HistogramData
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
    val latestChange by rememberUpdatedState(onValueChange)
    val reset = defaultValue.coerceIn(range.start, range.endInclusive)
    val safeValue = value.coerceIn(range.start, range.endInclusive)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(reset) {
                    detectTapGestures(onDoubleTap = { latestChange(reset) })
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
                text = formatValue(safeValue),
                style = MaterialTheme.typography.labelSmall,
                color = if (kotlin.math.abs(value - defaultValue) > 0.01f) accentColor else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Slider(
            value = safeValue,
            onValueChange = { latestChange(it.coerceIn(range.start, range.endInclusive)) },
            valueRange = range,
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag(testTag)
                .semantics {
                    contentDescription = label
                    stateDescription = formatValue(safeValue)
                    customActions = listOf(CustomAccessibilityAction("Reset to default") { latestChange(reset); true })
                },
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
            .padding(2.dp)
            .selectableGroup(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        WorkspaceMode.entries.forEach { item ->
            val selected = item == mode
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .selectable(selected = selected, role = Role.Tab, onClick = { onModeChange(item) })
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
 * Measured RGB and luma histogram rendered from actual photo pixel data.
 */
@Composable
fun StudioScopeView(
    histogram: HistogramData,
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
    val latestPoints by rememberUpdatedState(sorted)
    val latestPointsChange by rememberUpdatedState(onPointsChange)
    var selectedPoint by remember { mutableIntStateOf(0) }
    fun moveY(delta: Float): Boolean {
        val updated = latestPoints.toMutableList()
        if (updated.isEmpty()) return false
        val i = selectedPoint.coerceIn(0, updated.lastIndex)
        updated[i] = updated[i].copy(y = (updated[i].y + delta).coerceIn(0f, 1f))
        latestPointsChange(updated)
        return true
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
            .semantics {
                contentDescription = "Tone curve"
                if (sorted.isNotEmpty()) {
                    val index = selectedPoint.coerceIn(0, sorted.lastIndex)
                    stateDescription = "Point " + (index + 1) + " of " + sorted.size + ", output " + (sorted[index].y * 100).toInt() + " percent"
                    customActions = listOf(
                        CustomAccessibilityAction("Select next point") { selectedPoint = (index + 1) % sorted.size; true },
                        CustomAccessibilityAction("Raise output") { moveY(.02f) },
                        CustomAccessibilityAction("Lower output") { moveY(-.02f) }
                    )
                }
            }
            .pointerInput(Unit) {
                val inset = 10.dp.toPx()
                fun x(px: Float) = ((px - inset) / (size.width - 2f * inset).coerceAtLeast(1f)).coerceIn(0f, 1f)
                fun y(py: Float) = (1f - (py - inset) / (size.height - 2f * inset).coerceAtLeast(1f)).coerceIn(0f, 1f)
                var active = -1
                var working = emptyList<CurvePoint>()
                detectDragGestures(onDragStart = { start ->
                    working = latestPoints.toList()
                    active = working.indices.minByOrNull { index ->
                        val dx = working[index].x - x(start.x)
                        val dy = working[index].y - y(start.y)
                        dx * dx + dy * dy
                    } ?: -1
                    if (active >= 0) selectedPoint = active
                }, onDragEnd = { active = -1 }, onDragCancel = { active = -1 }) { change, _ ->
                    if (active !in working.indices) return@detectDragGestures
                    change.consume()
                    val next = working.toMutableList()
                    val lo = if (active == 0) 0f else next[active - 1].x + .05f
                    val hi = if (active == next.lastIndex) 1f else next[active + 1].x - .05f
                    val nx = when {
                        active == 0 -> 0f
                        active == next.lastIndex -> 1f
                        lo <= hi -> x(change.position.x).coerceIn(lo, hi)
                        else -> next[active].x
                    }
                    next[active] = CurvePoint(nx, y(change.position.y))
                    working = next
                    latestPointsChange(next)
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
    val latestValue by rememberUpdatedState(value)
    val latestWheelChange by rememberUpdatedState(onChange)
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
                .semantics {
                    contentDescription = label + " color wheel"
                    stateDescription = "Hue " + value.hue.toInt() + " degrees, saturation " + (value.saturation * 100).toInt() + " percent"
                    customActions = listOf(
                        CustomAccessibilityAction("Rotate hue") { latestWheelChange(latestValue.copy(hue = (latestValue.hue + 15f) % 360f)); true },
                        CustomAccessibilityAction("Increase saturation") { latestWheelChange(latestValue.copy(saturation = (latestValue.saturation + .05f).coerceAtMost(1f))); true },
                        CustomAccessibilityAction("Decrease saturation") { latestWheelChange(latestValue.copy(saturation = (latestValue.saturation - .05f).coerceAtLeast(0f))); true },
                        CustomAccessibilityAction("Reset wheel") { latestWheelChange(ColorWheelValue()); true }
                    )
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = { latestWheelChange(ColorWheelValue()) },
                        onTap = { offset ->
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val dx = offset.x - cx
                            val dy = offset.y - cy
                            val r = min(cx, cy).coerceAtLeast(1f)
                            val sat = (sqrt(dx * dx + dy * dy) / r).coerceIn(0f, 1f)
                            val hue = ((atan2(dy, dx) * 180.0 / PI) + 360.0).toFloat() % 360f
                            latestWheelChange(latestValue.copy(hue = hue, saturation = sat))
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val dx = change.position.x - cx
                        val dy = change.position.y - cy
                        val r = min(cx, cy).coerceAtLeast(1f)
                        val sat = (sqrt(dx * dx + dy * dy) / r).coerceIn(0f, 1f)
                        val hue = ((atan2(dy, dx) * 180.0 / PI) + 360.0).toFloat() % 360f
                        latestWheelChange(latestValue.copy(hue = hue, saturation = sat))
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
