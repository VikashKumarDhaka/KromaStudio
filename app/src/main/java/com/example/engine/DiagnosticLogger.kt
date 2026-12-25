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
import java.util.ArrayDeque
import java.io.RandomAccessFile
import java.io.FileOutputStream
import java.util.concurrent.Executors

enum class LogSeverity(val label: String) {
    VERBOSE("VRB"),
    DEBUG("DBG"),
    INFO("INF"),
    WARN("WRN"),
    ERROR("ERR"),
    FATAL("FTL")
}

data class DiagnosticEntry(
    val id: String = UUID.randomUUID().toString(),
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
        fun esc(s: String?) = DiagnosticPrivacy.jsonEscape(s.orEmpty())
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

    private const val MAX_PENDING_ENTRIES = 128
    private val lock = Any()
    private val diskLock = Any()
    private val entriesBuffer = ArrayDeque<DiagnosticEntry>()
    private val pending = ArrayDeque<DiagnosticEntry>()
    private val diskWriter = Executors.newSingleThreadExecutor { task ->
        Thread(task, "KromaDiagnostics").apply { isDaemon = true }
    }
    private var writerScheduled = false
    private var clearPending = false
    private var generation = 0L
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
        synchronized(lock) {
            if (initialized) return
            initialized = true
            appVersion = versionName
            val file = File(File(context.applicationContext.filesDir, "diagnostics"), "kroma_diagnostics.log")
            logFile = file
            val historyGeneration = generation
            diskWriter.execute {
                val history = synchronized(diskLock) { readTail(file, 16 * 1024) }
                if (history.isNotBlank()) synchronized(lock) {
                    if (historyGeneration == generation) {
                        entriesBuffer.addLast(DiagnosticEntry(severity = LogSeverity.INFO,
                            module = "History", operation = "previousSession",
                            message = "Previous diagnostics (redacted tail)",
                            stackTrace = redact(history).take(4000)))
                        while (entriesBuffer.size > MAX_MEMORY_ENTRIES) entriesBuffer.removeLast()
                        _entries.value = entriesBuffer.toList()
                    }
                }
            }
            installCrashHandler()
        }
        info("System", "init", "Diagnostic session started (app=" + appVersion + ", Android " + Build.VERSION.RELEASE + " API " + Build.VERSION.SDK_INT + ")")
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
        fun clean(value: String?): String? = value?.let { redact(it.take(8192)).take(2048) }
        // Exception class and stack frames are useful, while exception message strings may
        // include private filenames supplied by providers. Redact all fields before capture.
        val stack = throwable?.let { error ->
            buildString {
                appendLine(error.javaClass.name)
                error.stackTrace.take(28).forEach { appendLine("    at " + it.toString()) }
                error.cause?.let { appendLine("Caused by: " + it.javaClass.name) }
            }
        }
        val entry = DiagnosticEntry(
            severity = severity, module = clean(module).orEmpty(), operation = clean(operation).orEmpty(),
            message = clean(message).orEmpty(), errorCode = clean(errorCode), stackTrace = clean(stack),
            cause = throwable?.cause?.javaClass?.simpleName ?: throwable?.javaClass?.simpleName,
            mediaInfo = clean(mediaInfo), seekTelemetry = clean(seekTelemetry),
            decoderName = clean(decoderName), playbackState = clean(playbackState)
        )
        synchronized(lock) {
            entriesBuffer.addFirst(entry)
            while (entriesBuffer.size > MAX_MEMORY_ENTRIES) entriesBuffer.removeLast()
            _entries.value = entriesBuffer.toList()
            if (!persistImmediately && (severity.ordinal >= LogSeverity.INFO.ordinal || verboseEnabled)) {
                if (pending.size >= MAX_PENDING_ENTRIES) pending.removeFirst()
                pending.addLast(entry)
                scheduleWriterLocked()
            }
        }
        // Only the uncaught-exception path writes synchronously, so the fatal record
        // survives imminent process termination. Routine decoder callbacks never wait on disk.
        if (persistImmediately) synchronized(diskLock) {
            logFile?.let { appendBatch(it, listOf(entry), durable = true) }
        }
    }

    fun redact(raw: String): String = DiagnosticPrivacy.redact(raw)

    private fun scheduleWriterLocked() {
        if (writerScheduled || logFile == null) return
        writerScheduled = true
        diskWriter.execute {
            while (true) {
                val (clear, batch) = synchronized(lock) {
                    if (!clearPending && pending.isEmpty()) {
                        writerScheduled = false
                        return@execute
                    }
                    val clear = clearPending
                    clearPending = false
                    val batch = List(minOf(16, pending.size)) { pending.removeFirst() }
                    Pair(clear, batch)
                }
                synchronized(diskLock) {
                    logFile?.let { file ->
                        if (clear) runCatching { file.delete() }
                        if (batch.isNotEmpty()) appendBatch(file, batch)
                    }
                }
            }
        }
    }

    private fun readTail(file: File, maxBytes: Int): String = try {
        if (!file.isFile) "" else RandomAccessFile(file, "r").use { input ->
            val start = (input.length() - maxBytes).coerceAtLeast(0L)
            input.seek(start)
            val bytes = ByteArray((input.length() - start).toInt())
            input.readFully(bytes)
            val value = bytes.toString(Charsets.UTF_8)
            if (start == 0L) value else value.substringAfter('\n', "")
        }
    } catch (_: Exception) { "" }

    private fun appendBatch(file: File, batch: List<DiagnosticEntry>, durable: Boolean = false) {
        try {
            file.parentFile?.mkdirs()
            val bytes = (batch.joinToString("\n") { it.toPlainTextLine().take(3500) } + "\n").toByteArray(Charsets.UTF_8)
            // The batch is bounded; rotate before writing, preserving a redacted recent tail.
            if (file.length() + bytes.size > MAX_DISK_BYTES) {
                val tail = redact(readTail(file, 64 * 1024)).toByteArray(Charsets.UTF_8)
                FileOutputStream(file, false).use { it.write(tail) }
            }
            FileOutputStream(file, true).use {
                it.write(bytes)
                if (durable) it.fd.sync()
            }
        } catch (_: Exception) {
            // Diagnostics must not crash or block application features if storage fails.
        }
    }

    fun clear() {
        synchronized(lock) {
            generation++
            entriesBuffer.clear()
            pending.clear()
            _entries.value = emptyList()
            clearPending = true
            scheduleWriterLocked()
        }
    }

    private fun snapshot(): List<DiagnosticEntry> = synchronized(lock) { entriesBuffer.toList() }

    fun exportAsText(): String = buildString {
        appendLine("Kroma Studio Diagnostics Report")
        appendLine("App Version: $appVersion | Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) | Device: ${Build.MANUFACTURER} ${Build.MODEL}")
        val entries = snapshot()
        appendLine("Session: $sessionId | Entries: ${entries.size}")
        appendLine("Privacy: Media URIs, identifiable paths, tokens and email patterns are redacted; review before sharing.")
        appendLine("------------------------------------------------------------")
        entries.forEach { appendLine(it.toPlainTextLine()) }
    }

    fun exportAsJson(): String = buildString {
        append("""{"appVersion":"${DiagnosticPrivacy.jsonEscape(appVersion)}","android":"${DiagnosticPrivacy.jsonEscape(Build.VERSION.RELEASE.orEmpty())}","api":${Build.VERSION.SDK_INT},"session":"$sessionId","entries":[""")
        append(snapshot().joinToString(",") { it.toJsonLine() })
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
