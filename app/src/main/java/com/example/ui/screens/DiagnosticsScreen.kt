package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.engine.DiagnosticEntry
import com.example.engine.DiagnosticLogger
import com.example.engine.LogSeverity
import com.example.engine.MediaExportManager
import com.example.ui.components.StudioBadge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException

@Composable
fun DiagnosticsScreen(
    onBack: () -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val allEntries by DiagnosticLogger.entries.collectAsStateWithLifecycle()

    val scope = rememberCoroutineScope()
    var exportBusy by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    fun shareDiagnostics(asJson: Boolean) {
        if (exportBusy) return
        exportBusy = true
        scope.launch {
            try {
                val file = withContext(Dispatchers.IO) { DiagnosticLogger.writeExportFile(context, asJson) }
                MediaExportManager.shareFile(context, file, if (asJson) "application/json" else "text/plain")
                onMessage("Diagnostics ready to share. Review the report before sending.")
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                onMessage("Could not share diagnostics. Try again.")
                DiagnosticLogger.warn("Diagnostics", "export", "Share failed: " + e.javaClass.simpleName)
            } finally { exportBusy = false }
        }
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Clear diagnostics?") },
        text = { Text("Removes locally captured logs only. Projects, media and settings are unaffected.") },
        confirmButton = { TextButton(onClick = {
            DiagnosticLogger.clear()
            confirmClear = false
            onMessage("Cleared diagnostic logs.")
        }) { Text("Clear logs") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } }
    )

    var query by remember { mutableStateOf("") }
    var selectedSeverity by remember { mutableStateOf<LogSeverity?>(null) }
    var selectedModule by remember { mutableStateOf<String?>(null) }
    var expandedId by remember { mutableStateOf<String?>(null) }
    var verboseOn by remember { mutableStateOf(DiagnosticLogger.verboseEnabled) }

    val modules = remember(allEntries) {
        allEntries.map { it.module }.distinct().sorted()
    }

    val filtered = remember(allEntries, query, selectedSeverity, selectedModule) {
        val q = query.trim().lowercase()
        allEntries.filter { e ->
            (selectedSeverity == null || e.severity == selectedSeverity) &&
                (selectedModule == null || e.module == selectedModule) &&
                (q.isEmpty() ||
                    e.message.lowercase().contains(q) ||
                    e.operation.lowercase().contains(q) ||
                    e.module.lowercase().contains(q) ||
                    (e.errorCode?.lowercase()?.contains(q) == true) ||
                    (e.seekTelemetry?.lowercase()?.contains(q) == true))
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("diagnostics_back_button")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column {
                    Text("Diagnostics & Logs", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${filtered.size}/${allEntries.size} entries · Session ${DiagnosticLogger.sessionId}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Row {
                IconButton(onClick = {
                    clipboard.setText(AnnotatedString(DiagnosticLogger.exportAsText()))
                    onMessage("Copied ${allEntries.size} redacted log entries.")
                }) {
                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy logs")
                }
                IconButton(onClick = { confirmClear = true }) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = "Clear logs")
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // Search & Filter Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Verbose diagnostic capture", style = MaterialTheme.typography.bodySmall)
                Switch(
                    checked = verboseOn,
                    onCheckedChange = {
                        verboseOn = it
                        DiagnosticLogger.verboseEnabled = it
                    }
                )
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search seek, codec, error code…") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("diagnostics_search_input")
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(selected = selectedSeverity == null, onClick = { selectedSeverity = null }, label = { Text("All") })
                listOf(LogSeverity.ERROR, LogSeverity.FATAL, LogSeverity.WARN, LogSeverity.INFO, LogSeverity.DEBUG).forEach { sev ->
                    FilterChip(
                        selected = selectedSeverity == sev,
                        onClick = { selectedSeverity = if (selectedSeverity == sev) null else sev },
                        label = { Text(sev.label) }
                    )
                }
            }
            if (modules.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(selected = selectedModule == null, onClick = { selectedModule = null }, label = { Text("All Modules") })
                    modules.forEach { mod ->
                        FilterChip(
                            selected = selectedModule == mod,
                            onClick = { selectedModule = if (selectedModule == mod) null else mod },
                            label = { Text(mod) }
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (filtered.isEmpty()) {
                item {
                    Text(
                        "No diagnostic entries match the current filter. Logs remain on-device unless you choose to share. Review the report for sensitive information.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                items(filtered, key = { it.id }) { entry ->
                    DiagnosticLogRow(
                        entry = entry,
                        expanded = expandedId == entry.id,
                        onToggle = { expandedId = if (expandedId == entry.id) null else entry.id }
                    )
                }
            }
        }

        // Export Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = { shareDiagnostics(false) },
                enabled = !exportBusy,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Export TXT")
            }
            OutlinedButton(
                onClick = { shareDiagnostics(true) },
                enabled = !exportBusy,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Export JSON")
            }
        }
    }
}

@Composable
private fun DiagnosticLogRow(
    entry: DiagnosticEntry,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    val sevColor = when (entry.severity) {
        LogSeverity.FATAL, LogSeverity.ERROR -> MaterialTheme.colorScheme.error
        LogSeverity.WARN -> Color(0xFFE8A838)
        LogSeverity.INFO -> MaterialTheme.colorScheme.tertiary
        LogSeverity.DEBUG, LogSeverity.VERBOSE -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle)
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StudioBadge(text = entry.severity.label, color = sevColor)
                Text(
                    "${entry.module}/${entry.operation}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(entry.formattedTimestamp(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = FontFamily.Monospace)
                Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null, modifier = Modifier.size(16.dp))
            }
            Text(
                entry.message,
                style = MaterialTheme.typography.bodySmall,
                maxLines = if (expanded) 12 else 2,
                overflow = TextOverflow.Ellipsis
            )
            if (expanded) {
                if (!entry.errorCode.isNullOrBlank()) DetailLine("Code", entry.errorCode)
                if (!entry.seekTelemetry.isNullOrBlank()) DetailLine("Seek", entry.seekTelemetry)
                if (!entry.mediaInfo.isNullOrBlank()) DetailLine("Media", entry.mediaInfo)
                if (!entry.decoderName.isNullOrBlank()) DetailLine("Decoder", entry.decoderName)
                if (!entry.playbackState.isNullOrBlank()) DetailLine("State", entry.playbackState)
                if (!entry.cause.isNullOrBlank()) DetailLine("Cause", entry.cause)
                if (!entry.stackTrace.isNullOrBlank()) {
                    Text(
                        entry.stackTrace,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("$label:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
    }
}
