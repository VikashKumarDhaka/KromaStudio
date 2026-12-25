package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.engine.MediaExportManager
import com.example.model.ColorSpaceOption
import com.example.model.DeviceCapabilities
import com.example.model.ExportConfig
import com.example.model.PhotoFormat
import com.example.model.ResolutionPreset
import com.example.model.StudioPresets
import com.example.model.VideoCodecOption
import com.example.ui.ExportUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportSheet(
    exportState: ExportUiState,
    capabilities: DeviceCapabilities,
    onConfigChange: ((ExportConfig) -> ExportConfig) -> Unit,
    onRunExport: () -> Unit,
    onExportSrt: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!exportState.isVisible) return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    val cfg = exportState.config

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (cfg.isVideo) "Export Video" else "Export Photo",
                            style = MaterialTheme.typography.headlineMedium
                        )
                        StudioBadge(text = "Watermark-Free", color = MaterialTheme.colorScheme.tertiary)
                    }
                    Text(
                        text = "Free space: %.1f GB · Offline render".format(capabilities.availableStorageGb),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (capabilities.lowStorageWarning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close export sheet")
                }
            }

            if (!exportState.isExporting) {
            if (cfg.isVideo) {
                // Output Mode Tabs (Video MP4 / GIF / Audio M4A)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !cfg.exportGif && !cfg.exportAudioOnly,
                        onClick = { onConfigChange { it.copy(exportGif = false, exportAudioOnly = false) } },
                        label = { Text("Video MP4") },
                        modifier = Modifier.testTag("export_mode_mp4")
                    )
                    FilterChip(
                        selected = cfg.exportGif,
                        onClick = { onConfigChange { it.copy(exportGif = true, exportAudioOnly = false) } },
                        label = { Text("Animated GIF") },
                        modifier = Modifier.testTag("export_mode_gif")
                    )
                    FilterChip(
                        selected = cfg.exportAudioOnly,
                        onClick = { onConfigChange { it.copy(exportGif = false, exportAudioOnly = true) } },
                        label = { Text("Audio M4A") },
                        modifier = Modifier.testTag("export_mode_audio")
                    )
                }

                if (!cfg.exportGif && !cfg.exportAudioOnly) {
                    // Social Presets Strip
                    Text("Social & Delivery Presets", style = MaterialTheme.typography.titleSmall)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StudioPresets.socialPresets.forEach { preset ->
                            val selected = cfg.activePresetId == preset.id
                            Column(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)
                                    .border(
                                        1.dp,
                                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable {
                                        val res = when {
                                            preset.height >= 4320 -> ResolutionPreset.UHD_8K
                                            preset.height >= 2160 -> ResolutionPreset.UHD_4K
                                            preset.height >= 1440 -> ResolutionPreset.QHD_1440
                                            preset.height >= 1080 -> ResolutionPreset.FHD_1080
                                            else -> ResolutionPreset.HD_720
                                        }
                                        onConfigChange {
                                            it.copy(
                                                resolution = res,
                                                fps = preset.fps,
                                                bitrateMbps = preset.bitrateMbps,
                                                aspectRatioLabel = preset.aspectLabel,
                                                activePresetId = preset.id
                                            )
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(preset.platform, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Text(preset.title, style = MaterialTheme.typography.bodyMedium)
                                Text("${preset.aspectLabel} · ${preset.fps}fps", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    // Resolution Selector with Real Hardware Capability Badges
                    Text("Resolution (Device Max: ${capabilities.maxVideoWidth}×${capabilities.maxVideoHeight})", style = MaterialTheme.typography.titleSmall)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ResolutionPreset.entries.forEach { res ->
                            val supported = when (res) {
                                ResolutionPreset.UHD_8K -> capabilities.supports8kEncode
                                ResolutionPreset.UHD_4K -> capabilities.supports4kEncode
                                else -> true
                            }
                            FilterChip(
                                selected = cfg.resolution == res,
                                onClick = { onConfigChange { it.copy(resolution = res, activePresetId = null) } },
                                label = { Text(if (supported) res.badge else "${res.badge} (Auto Cap)") },
                                modifier = Modifier.testTag("export_res_${res.badge.lowercase()}")
                            )
                        }
                    }

                    // Codec Selector
                    Text("Codec", style = MaterialTheme.typography.titleSmall)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VideoCodecOption.entries.forEach { codec ->
                            val avail = when (codec) {
                                VideoCodecOption.H264 -> true
                                VideoCodecOption.HEVC -> capabilities.supportsHevcEncode
                                VideoCodecOption.AV1 -> capabilities.supportsAv1Encode
                                VideoCodecOption.VP9 -> false
                            }
                            FilterChip(
                                selected = cfg.codec == codec,
                                enabled = avail,
                                onClick = { onConfigChange { it.copy(codec = codec) } },
                                label = { Text(if (avail) codec.label else "${codec.label} (unavailable)") }
                            )
                        }
                    }

                    // Frame Rate
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Max FPS:", style = MaterialTheme.typography.titleSmall)
                        listOf(24, 30, 60).forEach { fps ->
                            FilterChip(
                                selected = cfg.fps == fps,
                                onClick = { onConfigChange { it.copy(fps = fps) } },
                                label = { Text("$fps") }
                            )
                        }
                    }

                    StudioSlider(
                        label = "Requested bitrate",
                        value = cfg.bitrateMbps.toFloat(),
                        range = 4f..100f,
                        defaultValue = 16f,
                        formatValue = { "%.0f Mbps".format(it) },
                        onValueChange = { v -> onConfigChange { it.copy(bitrateMbps = v.toInt()) } }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Include .SRT Subtitle Sidecar", style = MaterialTheme.typography.bodyMedium)
                            Text("Also writes an SRT copy to export cache; captions are burned into the video", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = cfg.exportSrtSidecar,
                            onCheckedChange = { v -> onConfigChange { it.copy(exportSrtSidecar = v) } }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("HDR / 10-bit Master", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                if (capabilities.supportsHdr) "Preserve supported HDR sources; device encoding may vary" else "HDR encoding unavailable; use SDR",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = cfg.hdrEnabled,
                            enabled = capabilities.supportsHdr,
                            onCheckedChange = { v -> onConfigChange { it.copy(hdrEnabled = v, colorSpace = if (v) ColorSpaceOption.BT2020_HDR else ColorSpaceOption.BT709) } }
                        )
                    }
                }
            } else {
                // PHOTO EXPORT OPTIONS
                Text("Format", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PhotoFormat.entries.forEach { fmt ->
                        FilterChip(
                            selected = cfg.photoFormat == fmt,
                            onClick = { onConfigChange { it.copy(photoFormat = fmt) } },
                            label = { Text(fmt.label) },
                            modifier = Modifier.testTag("export_fmt_${fmt.extension}")
                        )
                    }
                }

                Text("Color Space", style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(ColorSpaceOption.SRGB, ColorSpaceOption.DISPLAY_P3).forEach { cs ->
                        FilterChip(
                            selected = cfg.colorSpace == cs,
                            enabled = cs == ColorSpaceOption.SRGB,
                            onClick = { onConfigChange { it.copy(colorSpace = cs) } },
                            label = { Text(if (cs == ColorSpaceOption.DISPLAY_P3) "Display P3 (unavailable)" else cs.label) }
                        )
                    }
                }

                Text("Maximum edge (pixels)", style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(1080 to "1080px", 2048 to "2K", 4096 to "4K", 7680 to "8K Max").forEach { (px, lbl) ->
                        FilterChip(
                            selected = cfg.photoMaxEdge == px,
                            onClick = { onConfigChange { it.copy(photoMaxEdge = px) } },
                            label = { Text(lbl) }
                        )
                    }
                }

                StudioSlider(
                    label = "Compression Quality",
                    value = cfg.photoQuality.toFloat(),
                    range = 30f..100f,
                    defaultValue = 92f,
                    formatValue = { "%.0f%%".format(it) },
                    onValueChange = { v -> onConfigChange { it.copy(photoQuality = v.toInt()) } }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Preserve Transparency (Alpha)", style = MaterialTheme.typography.bodyMedium)
                        Text("JPEG uses a white background; enabling alpha switches JPEG to PNG", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = cfg.preserveTransparency,
                        onCheckedChange = { v -> onConfigChange { it.copy(preserveTransparency = v) } }
                    )
                }
            }

            }

            // Progress or Outcome Feedback
            if (exportState.isExporting) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(
                        progress = { exportState.progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "Exporting… ${(exportState.progress * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            exportState.outcome?.let { out ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (out.success) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.errorContainer)
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (out.success) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = if (out.success) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error
                    )
                    Text(
                        text = out.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (out.success) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                    if (out.success && out.outputFile != null) {
                        IconButton(
                            onClick = { MediaExportManager.shareFile(context, out.outputFile, out.mimeType) },
                            modifier = Modifier.testTag("share_export_button")
                        ) {
                            Icon(Icons.Default.Share, contentDescription = "Share exported file")
                        }
                    }
                }
            }

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (cfg.isVideo && !exportState.isExporting) {
                    OutlinedButton(
                        onClick = onExportSrt,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("export_srt_only_button")
                    ) {
                        Text("Export .SRT")
                    }
                }
                Button(
                    onClick = onRunExport,
                    enabled = !exportState.isExporting,
                    modifier = Modifier.weight(1.6f).height(48.dp).testTag("confirm_export_button")
                ) {
                    Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (exportState.isExporting) "Exporting…" else "Export Now")
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Default.Verified, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    "All processing runs offline on-device. Original files are never altered.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
