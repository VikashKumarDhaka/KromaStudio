package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal object StudioLayoutPolicy {
    fun wide(width: Float, height: Float) = width >= 480f && width >= height * 1.15f
    fun panelHeight(height: Float, wide: Boolean): Float =
        if (wide) (height - 168f).coerceIn(72f, 420f)
        else (height * .23f).coerceIn(84f, 208f)
}

/** Shared adaptive workspace: portrait keeps the media above the dock; landscape gives both real area. */
@Composable
internal fun AdaptiveStudioWorkspace(
    modifier: Modifier,
    header: @Composable () -> Unit,
    preview: @Composable ColumnScope.() -> Unit,
    controls: @Composable (Dp, Boolean) -> Unit
) {
    BoxWithConstraints(modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLowest)) {
        val wide = StudioLayoutPolicy.wide(maxWidth.value, maxHeight.value)
        val panel = StudioLayoutPolicy.panelHeight(maxHeight.value, wide).dp
        Column(Modifier.fillMaxSize()) {
            header()
            if (wide) {
                Row(Modifier.fillMaxWidth().weight(1f)) {
                    Column(Modifier.weight(.53f).fillMaxHeight()) { preview() }
                    Column(Modifier.weight(.47f).fillMaxHeight()) { controls(panel, true) }
                }
            } else {
                preview()
                controls(panel, false)
            }
        }
    }
}
