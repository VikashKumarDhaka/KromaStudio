package com.example.engine

internal object DiagnosticPrivacy {
    // Match the whole locator, not just its private parent directory. Provider paths
    // often include display names, account IDs and encoded paths.
    private val locator = Regex("""(?i)\b(?:https?|content|file|ftp|smb|rtsp|data|android\.resource):/{0,3}[^\s"'<>]+""")
    private val localPath = Regex("""(?i)(?:/(?:storage|sdcard|data|mnt|system|vendor|cache|home|Users|tmp)/|[A-Z]:\\)[^\r\n"'<>\],;|]*""")
    private val bearer = Regex("""(?i)\bBearer\s+[^\s&,;"']+""")
    private val secret = Regex("""(?i)\b(bearer|token|access_token|api[_-]?key|key|password|secret|authorization|signature|sig|cookie)\s*(?:[=:\s])+\s*(?:"[^"]*"|'[^']*'|[^\s&,;"']+)""")
    private val email = Regex("""[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}""")
    private val filename = Regex("""(?i)\b(?:[\p{L}\p{N}._() -]{1,255})\.(?:mp4|mov|mkv|avi|webm|mp3|m4a|wav|aac|flac|ogg|opus|jpg|jpeg|png|webp|heic|heif|dng|gif|bmp|tiff|srt|pdf)\b""")

    fun redact(raw: String): String = raw
        .replace(locator, "[redacted]")
        .replace(localPath, "[redacted]")
        .replace(bearer, "Bearer=[redacted]")
        .replace(secret) { it.groupValues[1] + "=[redacted]" }
        .replace(email, "[email]")
        .replace(filename, "[media name]")

    fun jsonEscape(value: String): String = buildString(value.length) {
        value.forEach { c ->
            when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '\b' -> append("\\b")
                '\u000c' -> append("\\f")
                else -> if (c.code < 32) {
                    append("\\u")
                    append(c.code.toString(16).padStart(4, '0'))
                } else append(c)
            }
        }
    }
}
