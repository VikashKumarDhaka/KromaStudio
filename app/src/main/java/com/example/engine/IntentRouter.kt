package com.example.engine

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.webkit.MimeTypeMap

sealed class IncomingMediaRoute {
    data class OpenPhoto(val uri: Uri, val forEdit: Boolean) : IncomingMediaRoute()
    data class OpenVideo(val uri: Uri, val forEdit: Boolean) : IncomingMediaRoute()
    data class OpenAudio(val uri: Uri) : IncomingMediaRoute()
    data class OpenMultipleVideos(val uris: List<Uri>) : IncomingMediaRoute()
    data class OpenMultipleAudio(val uris: List<Uri>) : IncomingMediaRoute()
    data class OpenMultiplePhotos(val uris: List<Uri>) : IncomingMediaRoute()
    data class OpenMixed(val videos: List<Uri>, val audio: List<Uri>, val photos: List<Uri>) : IncomingMediaRoute()
}

object IntentRouter {
    private fun kind(mime: String?): String? =
        mime?.lowercase()?.substringBefore('/')?.takeIf { it in setOf("audio", "video", "image") }

    /** Provider metadata is more specific than a sender's wildcard or inaccurate batch type. */
    fun resolveMime(uri: Uri, declared: String?, mimeResolver: (Uri) -> String?): String {
        val resolved = runCatching { mimeResolver(uri) }.getOrNull()?.lowercase()
        if (resolved != null && kind(resolved) != null && !resolved.endsWith("/*")) return resolved
        val guessed = guessMimeFromUri(uri)
        if (guessed.isNotEmpty()) return guessed
        return listOfNotNull(resolved, declared?.lowercase()).firstOrNull { kind(it) != null }.orEmpty()
    }

    fun parse(intent: Intent?, mimeResolver: (Uri) -> String?): IncomingMediaRoute? {
        val action = intent?.action ?: return null
        val candidates = when (action) {
            Intent.ACTION_VIEW, Intent.ACTION_EDIT -> listOfNotNull(intent.data)
            Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE -> sharedUris(intent)
            else -> return null
        }
        val uris = candidates.distinct().filter { it.scheme == "content" || it.scheme == "file" }
        if (uris.isEmpty()) return null
        val byKind = uris.groupBy { kind(resolveMime(it, intent.type, mimeResolver)) }
        val videos = byKind["video"].orEmpty()
        val audio = byKind["audio"].orEmpty()
        val photos = byKind["image"].orEmpty()
        if (byKind.keys.any { it == null }) return null // Do not silently drop unsupported files.
        if (listOf(videos, audio, photos).count { it.isNotEmpty() } > 1) {
            return IncomingMediaRoute.OpenMixed(videos, audio, photos)
        }
        if (action == Intent.ACTION_SEND_MULTIPLE || uris.size > 1) {
            return when {
                videos.isNotEmpty() -> IncomingMediaRoute.OpenMultipleVideos(videos)
                audio.isNotEmpty() -> IncomingMediaRoute.OpenMultipleAudio(audio)
                photos.isNotEmpty() -> IncomingMediaRoute.OpenMultiplePhotos(photos)
                else -> null
            }
        }
        val forEdit = action == Intent.ACTION_EDIT
        return when {
            videos.isNotEmpty() -> IncomingMediaRoute.OpenVideo(uris.first(), forEdit)
            audio.isNotEmpty() -> IncomingMediaRoute.OpenAudio(uris.first())
            photos.isNotEmpty() -> IncomingMediaRoute.OpenPhoto(uris.first(), forEdit || action == Intent.ACTION_SEND)
            else -> null
        }
    }

    fun guessMimeFromUri(uri: Uri): String = guessMimeFromName(uri.lastPathSegment.orEmpty())

    fun guessMimeFromName(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        val known = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        if (kind(known) != null) return known.orEmpty()
        return when (ext) {
            "mp4", "mkv", "mov", "webm", "avi", "3gp", "m4v", "ts", "m2ts", "mpeg", "mpg", "flv", "wmv", "vob" -> "video/$ext"
            "mp3", "m4a", "wav", "flac", "ogg", "aac", "opus", "wma", "aiff", "amr", "alac", "mka" -> "audio/$ext"
            "jpg", "jpeg", "png", "webp", "heic", "heif", "dng", "bmp", "gif", "tiff", "tif", "avif" -> "image/$ext"
            else -> ""
        }
    }

    private fun sharedUris(intent: Intent): List<Uri> {
        val extras = runCatching {
            if (intent.action == Intent.ACTION_SEND_MULTIPLE) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
                else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
                }
            } else {
                val stream = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                }
                listOfNotNull(stream)
            }
        }.getOrDefault(emptyList())
        val clips = intent.clipData?.let { clip ->
            (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
        }.orEmpty()
        return extras + clips
    }
}
