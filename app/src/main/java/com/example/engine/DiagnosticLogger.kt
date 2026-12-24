package com.example.engine

import android.content.Context
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

enum class LogSeverity(val label: String) {
    VERBOSE("VRB"),
    DEBUG("DBG"),
    INFO("INF"),
    WARN("WRN"),
    ERROR("ERR"),
    FATAL("FTL")
}

data class DiagnosticEntry(
    val id: String = UUID.randomUUID().toString().take(8),
    val timestampMs: Long = System.currentTimeMillis(),
    val severity: LogSeverity,
    val module: String,
    val operation: String,
    val message: String,
    val errorCode: String? = null,
    val stackTrace: String? = null,
    val cause: String? = null,
    val mediaInfo: String? = null,
    val seekTelemetry: String? = null,
    val decoderName: String? = null,
    val playbackState: String? = null,
    val sessionId: String = DiagnosticLogger.sessionId
) {
    fun formattedTimestamp(): String =
        SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date(timestampMs))

    fun toPlainTextLine(): String = buildString {
        append("[${formattedTimestamp()}] [${severity.label}] [$module/$operation] ")
        if (!errorCode.isNullOrBlank()) append("($errorCode) ")
        append(message)
        if (!seekTelemetry.isNullOrBlank()) append(" | seek={${seekTelemetry}}")
        if (!mediaInfo.isNullOrBlank()) append(" | media={${mediaInfo}}")
        if (!decoderName.isNullOrBlank()) append(" | decoder=$decoderName")
        if (!playbackState.isNullOrBlank()) append(" | state=$playbackState")
        if (!cause.isNullOrBlank()) append(" | cause=$cause")
        if (!stackTrace.isNullOrBlank()) append("\n$stackTrace")
    }

    fun toJsonLine(): String {
        fun esc(s: String?) = (s ?: "")
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
        return """{"id":"${esc(id)}","ts":$timestampMs,"sev":"${severity.name}","mod":"${esc(module)}","op":"${esc(operation)}","msg":"${esc(message)}","code":"${esc(errorCode)}","seek":"${esc(seekTelemetry)}","media":"${esc(mediaInfo)}","decoder":"${esc(decoderName)}","state":"${esc(playbackState)}","cause":"${esc(cause)}","session":"${esc(sessionId)}","stack":"${esc(stackTrace)}"}"""
    }
}

/**
 * Privacy-safe, bounded centralized diagnostic logger with persistent crash recording.
 * Redacts query parameters, auth tokens, and private filesystem prefixes automatically.
 * Never uploads logs anywhere without explicit user action (share/export).
 */
object DiagnosticLogger {
    private const val MAX_MEMORY_ENTRIES = 400
    private const val MAX_DISK_BYTES = 512 * 1024L

    val sessionId: String = UUID.randomUUID().toString().take(8)

    private val entriesBuffer = CopyOnWriteArrayList<DiagnosticEntry>()
    private val _entries = MutableStateFlow<List<DiagnosticEntry>>(emptyList())
    val entries: StateFlow<List<DiagnosticEntry>> = _entries.asStateFlow()

    @Volatile
    var verboseEnabled: Boolean = false

    @Volatile
    private var logFile: File? = null

    @Volatile
    private var initialized = false

    @Volatile
    private var appVersion: String = "1.0"

    fun init(context: Context, versionName: String = "1.0") {
        if (initialized) return
        initialized = true
        appVersion = versionName
        val dir = File(context.applicationContext.filesDir, "diagnostics").apply { mkdirs() }
        val file = File(dir, "kroma_diagnostics.log")
        logFile = file
        loadTailFromDisk(file)
        installCrashHandler()
        info("System", "init", "Diagnostic session started (app=$appVersion, Android ${Build.VERSION.RELEASE} API ${Build.VERSION.SDK_INT})")
    }

    private fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                log(
                    severity = LogSeverity.FATAL,
                    module = "Crash",
                    operation = "uncaughtException",
                    message = "Thread '${thread.name}' crashed: ${throwable.javaClass.simpleName}",
                    errorCode = "UNCAUGHT_EXCEPTION",
                    throwable = throwable,
                    persistImmediately = true
                )
            } catch (_: Throwable) {
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun v(module: String, op: String, msg: String, mediaInfo: String? = null) {
        if (verboseEnabled) log(LogSeverity.VERBOSE, module, op, msg, mediaInfo = mediaInfo)
    }

    fun d(module: String, op: String, msg: String, seekTelemetry: String? = null, mediaInfo: String? = null) {
        log(LogSeverity.DEBUG, module, op, msg, seekTelemetry = seekTelemetry, mediaInfo = mediaInfo)
    }

    fun info(module: String, op: String, msg: String, mediaInfo: String? = null, decoderName: String? = null, playbackState: String? = null) {
        log(LogSeverity.INFO, module, op, msg, mediaInfo = mediaInfo, decoderName = decoderName, playbackState = playbackState)
    }

    fun warn(module: String, op: String, msg: String, errorCode: String? = null, seekTelemetry: String? = null, playbackState: String? = null) {
        log(LogSeverity.WARN, module, op, msg, errorCode = errorCode, seekTelemetry = seekTelemetry, playbackState = playbackState)
    }

    fun error(
        module: String,
        op: String,
        msg: String,
        errorCode: String? = null,
        throwable: Throwable? = null,
        mediaInfo: String? = null,
        seekTelemetry: String? = null,
        decoderName: String? = null,
        playbackState: String? = null
    ) {
        log(
            severity = LogSeverity.ERROR,
            module = module,
            operation = op,
            message = msg,
            errorCode = errorCode,
            throwable = throwable,
            mediaInfo = mediaInfo,
            seekTelemetry = seekTelemetry,
            decoderName = decoderName,
            playbackState = playbackState
        )
    }

    fun log(
        severity: LogSeverity,
        module: String,
        operation: String,
        message: String,
        errorCode: String? = null,
        throwable: Throwable? = null,
        mediaInfo: String? = null,
        seekTelemetry: String? = null,
        decoderName: String? = null,
        playbackState: String? = null,
        persistImmediately: Boolean = false
    ) {
        val redactedMsg = redact(message)
        val redactedMedia = mediaInfo?.let { redact(it) }
        val stack = throwable?.stackTraceToString()?.take(2500)?.let { redact(it) }
        val causeStr = throwable?.cause?.let { "${it.javaClass.simpleName}: ${redact(it.message ?: "")}" }
            ?: throwable?.message?.let { redact(it) }

        val entry = DiagnosticEntry(
            severity = severity,
            module = module,
            operation = operation,
            message = redactedMsg,
            errorCode = errorCode,
            stackTrace = stack,
            cause = causeStr,
            mediaInfo = redactedMedia,
            seekTelemetry = seekTelemetry,
            decoderName = decoderName,
            playbackState = playbackState
        )

        entriesBuffer.add(0, entry)
        while (entriesBuffer.size > MAX_MEMORY_ENTRIES) {
            entriesBuffer.removeAt(entriesBuffer.lastIndex)
        }
        _entries.value = entriesBuffer.toList()

        if (persistImmediately || severity.ordinal >= LogSeverity.INFO.ordinal || verboseEnabled) {
            appendToDisk(entry)
        }
    }

    /**
     * Strips query strings (may contain signed URL tokens), emails, Bearer tokens, and user-specific path prefixes.
     */
    fun redact(raw: String): String {
        return raw
            .replace(Regex("(https?://[^\\s?]+)\\?[^\\s\"']*"), "$1?[redacted]")
            .replace(Regex("(?i)(bearer|token|key|password|secret)[=:\\s]+[^\\s&,;\"']+"), "$1=[redacted]")
            .replace(Regex("/data/user/\\d+/[^/]+/"), "/app_data/")
            .replace(Regex("/storage/emulated/\\d+/"), "/device_storage/")
            .replace(Regex("[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}"), "[email]")
    }

    private fun appendToDisk(entry: DiagnosticEntry) {
        val f = logFile ?: return
        try {
            if (f.exists() && f.length() > MAX_DISK_BYTES) {
                val lines = f.readLines().takeLast(200)
                f.writeText(lines.joinToString("\n") + "\n")
            }
            f.appendText(entry.toPlainTextLine() + "\n")
        } catch (_: Throwable) {
        }
    }

    private fun loadTailFromDisk(file: File) {
        if (!file.exists()) return
        try {
            val lines = file.readLines().takeLast(40)
            if (lines.isNotEmpty()) {
                val marker = DiagnosticEntry(
                    severity = LogSeverity.INFO,
                    module = "History",
                    operation = "previousSession",
                    message = "Loaded ${lines.size} persisted log line(s) from previous session",
                    stackTrace = lines.takeLast(12).joinToString("\n")
                )
                entriesBuffer.add(marker)
                _entries.value = entriesBuffer.toList()
            }
        } catch (_: Throwable) {
        }
    }

    fun clear() {
        entriesBuffer.clear()
        _entries.value = emptyList()
        try { logFile?.delete() } catch (_: Throwable) {}
        info("System", "clearLogs", "Diagnostics buffer cleared by user")
    }

    fun exportAsText(): String = buildString {
        appendLine("Kroma Studio Diagnostics Report")
        appendLine("App Version: $appVersion | Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) | Device: ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("Session: $sessionId | Entries: ${entriesBuffer.size}")
        appendLine("Privacy: Sensitive URL parameters, tokens, and storage prefixes are redacted.")
        appendLine("------------------------------------------------------------")
        entriesBuffer.forEach { appendLine(it.toPlainTextLine()) }
    }

    fun exportAsJson(): String = buildString {
        append("""{"appVersion":"$appVersion","android":"${Build.VERSION.RELEASE}","api":${Build.VERSION.SDK_INT},"session":"$sessionId","entries":[""")
        append(entriesBuffer.joinToString(",") { it.toJsonLine() })
        append("]}")
    }

    fun writeExportFile(context: Context, asJson: Boolean): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val ext = if (asJson) "json" else "txt"
        val out = File(dir, "kroma_diagnostics_${System.currentTimeMillis()}.$ext")
        out.writeText(if (asJson) exportAsJson() else exportAsText(), Charsets.UTF_8)
        return out
    }
}
