package com.example.engine

import org.junit.Assert.*
import org.junit.Test
import kotlin.concurrent.thread

class DiagnosticPrivacyTest {
    @Test fun removesCompleteLocatorsAndCredentials() {
        val raw = "content://provider/primary%3APictures%2FPrivateName.jpg file:///storage/emulated/0/My Secret.mp4 | /data/user/0/package/files/another.txt | Authorization: Bearer ABC123 | password=\"private words\" | user@example.org"
        val clean = DiagnosticPrivacy.redact(raw)
        for (secret in listOf("provider", "PrivateName", "My Secret", "another.txt", "ABC123", "private words", "user@example.org")) {
            assertFalse(secret, clean.contains(secret))
        }
        assertTrue(clean.contains("[redacted]"))
        assertEquals("prev=1000 req=5000", DiagnosticPrivacy.redact("prev=1000 req=5000"))
    }

    @Test fun redactsAuxiliaryFieldsAndEscapesJsonControls() {
        DiagnosticLogger.clear()
        DiagnosticLogger.log(LogSeverity.WARN, "Test", "escape", "a\tb\u0001",
            seekTelemetry = "content://private/id", decoderName = "token=ABCD", playbackState = "x\ny",
            errorCode = "https://example.com/hidden", mediaInfo = "test@example.org")
        val json = DiagnosticLogger.exportAsJson()
        assertTrue(json.contains("a\\tb\\u0001"))
        assertTrue(json.contains("x\\ny"))
        for (secret in listOf("content://", "private/id", "ABCD", "example.com/hidden", "test@example.org")) {
            assertFalse(json.contains(secret))
        }
    }

    @Test fun concurrentCaptureStaysBoundedAndExportsConsistentSnapshot() {
        DiagnosticLogger.clear()
        val threads = List(8) { worker ->
            thread {
                repeat(100) { DiagnosticLogger.d("Test", "worker", "worker=" + worker + " index=" + it) }
            }
        }
        threads.forEach { it.join() }
        assertEquals(400, DiagnosticLogger.entries.value.size)
        val ids = DiagnosticLogger.entries.value.map { it.id }
        assertEquals(ids.size, ids.distinct().size)
        assertTrue(DiagnosticLogger.exportAsText().contains("Entries: 400"))
    }
}
