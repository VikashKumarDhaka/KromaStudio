package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.StudioSettings
import com.example.model.DeviceCapabilities
import com.example.model.StudioPresets
import com.example.model.WorkspaceMode
import com.example.ui.components.StudioBadge
import com.example.ui.components.WorkspaceModeToggle

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: StudioSettings,
    capabilities: DeviceCapabilities,
    onDarkThemeChange: (Boolean) -> Unit,
    onDefaultModeChange: (WorkspaceMode) -> Unit,
    onAutosaveChange: (Boolean) -> Unit,
    onShowGridChange: (Boolean) -> Unit,
    onShowHistogramChange: (Boolean) -> Unit,
    onHapticsChange: (Boolean) -> Unit,
    onOpenDiagnostics: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("settings_scroll"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Studio Settings", style = MaterialTheme.typography.headlineLarge)
                Text("Workspace appearance, non-destructive autosave & device codec capabilities", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // Workspace Preferences Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Workspace", style = MaterialTheme.typography.titleMedium)

                    SettingToggleRow(
                        icon = Icons.Default.DarkMode,
                        title = "Darkroom Charcoal Theme",
                        subtitle = "Neutral color-accurate dark UI for grading",
                        checked = settings.darkTheme,
                        testTag = "toggle_dark_theme",
                        onCheckedChange = onDarkThemeChange
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Default Editing Mode", style = MaterialTheme.typography.bodyLarge)
                            Text("Switch between simplified Quick and full Pro tools", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        WorkspaceModeToggle(mode = settings.defaultWorkspaceMode, onModeChange = onDefaultModeChange)
                    }

                    SettingToggleRow(
                        icon = Icons.Default.Save,
                        title = "Autosave & Crash Recovery",
                        subtitle = "Continuously persist edit state to local Room database",
                        checked = settings.autosaveEnabled,
                        testTag = "toggle_autosave",
                        onCheckedChange = onAutosaveChange
                    )

                    SettingToggleRow(
                        icon = Icons.Default.GridOn,
                        title = "Rule-of-Thirds Composition Grid",
                        subtitle = "Show subtle framing guide inside photo canvas",
                        checked = settings.showCompositionGrid,
                        testTag = "toggle_grid",
                        onCheckedChange = onShowGridChange
                    )

                    SettingToggleRow(
                        icon = Icons.Default.ShowChart,
                        title = "Live RGB Histogram Overlay",
                        subtitle = "Display tonal distribution & clipping indicators",
                        checked = settings.showLiveHistogram,
                        testTag = "toggle_histogram",
                        onCheckedChange = onShowHistogramChange
                    )

                    SettingToggleRow(
                        icon = Icons.Default.Vibration,
                        title = "Precision Haptic Detents",
                        subtitle = "Tactile feedback on center zero & split points",
                        checked = settings.hapticsEnabled,
                        testTag = "toggle_haptics",
                        onCheckedChange = onHapticsChange
                    )
                }
            }
        }

        // Real Hardware Capabilities Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Hardware Codec & Memory", style = MaterialTheme.typography.titleMedium)
                    }
                    CapabilityRow("Max Video Encode", "${capabilities.maxVideoWidth} × ${capabilities.maxVideoHeight}")
                    CapabilityRow("4K / 8K Hardware", "4K: ${if (capabilities.supports4kEncode) "Yes" else "Auto Cap"} · 8K: ${if (capabilities.supports8kEncode) "Yes" else "Auto Cap"}")
                    CapabilityRow("HEVC / AV1 Encode", "HEVC: ${if (capabilities.supportsHevcEncode) "Yes" else "No"} · AV1: ${if (capabilities.supportsAv1Encode) "Yes" else "No"}")
                    CapabilityRow("10-bit HDR Encode", if (capabilities.supportsHdr) "Supported (Main10)" else "Fallback to SDR Rec.709")
                    CapabilityRow("System RAM", "${capabilities.deviceRamMb} MB")
                    CapabilityRow("Available Storage", "%.2f GB free".format(capabilities.availableStorageGb))

                    if (capabilities.supportedVideoCodecs.isNotEmpty()) {
                        Text("Detected Video Encoders", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            capabilities.supportedVideoCodecs.forEach { codec ->
                                StudioBadge(text = codec.removePrefix("video/").uppercase(), color = MaterialTheme.colorScheme.secondary)
                            }
                        }
                    }
                }
            }
        }

        // Format Support Matrix
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Media Format Matrix", style = MaterialTheme.typography.titleMedium)
                    StudioPresets.supportedFormatsSummary.forEach { (group, formats) ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(group, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                formats.forEach { fmt ->
                                    StudioBadge(text = fmt, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    Text(
                        "* Container/RAW decoding depends on Android OS version and device vendor decoders. Export always detects hardware support and gracefully falls back to widely compatible JPEG/PNG/MP4.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        // Diagnostics & Logs Entry Card
        item {
            Card(
                onClick = onOpenDiagnostics,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth().testTag("settings_open_diagnostics_card")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Diagnostics & Logs", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Inspect playback seek events, decoder recovery, crashes & export TXT/JSON",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    StudioBadge(text = "Open", color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, modifier = Modifier.testTag(testTag))
    }
}

@Composable
private fun CapabilityRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
    }
}
