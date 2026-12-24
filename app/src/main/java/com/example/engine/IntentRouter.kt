package com.example.engine

import android.content.Intent
import android.net.Uri
import android.os.Build

sealed class IncomingMediaRoute {
    data class OpenPhoto(val uri: Uri, val forEdit: Boolean) : IncomingMediaRoute()
    data class OpenVideo(val uri: Uri, val forEdit: Boolean) : IncomingMediaRoute()
    data class OpenAudio(val uri: Uri) : IncomingMediaRoute()
    data class OpenMultipleVideos(val uris: List<Uri>) : IncomingMediaRoute()
    data class OpenMultipleAudio(val uris: List<Uri>) : IncomingMediaRoute()
    data class OpenMultiplePhotos(val uris: List<Uri>) : IncomingMediaRoute()
}

/**
 * Resolves external Android intents (`ACTION_VIEW`, `ACTION_EDIT`, `ACTION_SEND`, `ACTION_SEND_MULTIPLE`)
 * directly into the appropriate Kroma Studio workspace without duplicating files.
 */
object IntentRouter {

    fun parse(intent: Intent?, mimeResolver: (Uri) -> String?): IncomingMediaRoute? {
        if (intent == null) return null
        val action = intent.action ?: return null
        val explicitMime = intent.type?.lowercase()

        return when (action) {
            Intent.ACTION_VIEW, Intent.ACTION_EDIT -> {
                val uri = intent.data ?: return null
                val mime = explicitMime ?: mimeResolver(uri)?.lowercase() ?: guessMimeFromUri(uri)
                val forEdit = action == Intent.ACTION_EDIT
                when {
                    mime.startsWith("video/") -> IncomingMediaRoute.OpenVideo(uri, forEdit)
                    mime.startsWith("audio/") -> IncomingMediaRoute.OpenAudio(uri)
                    mime.startsWith("image/") -> IncomingMediaRoute.OpenPhoto(uri, forEdit)
                    else -> null
                }
            }
            Intent.ACTION_SEND -> {
                val uri = extractStreamUri(intent) ?: return null
                val mime = explicitMime ?: mimeResolver(uri)?.lowercase() ?: guessMimeFromUri(uri)
                when {
                    mime.startsWith("video/") -> IncomingMediaRoute.OpenVideo(uri, forEdit = false)
                    mime.startsWith("audio/") -> IncomingMediaRoute.OpenAudio(uri)
                    mime.startsWith("image/") -> IncomingMediaRoute.OpenPhoto(uri, forEdit = true)
                    else -> null
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = extractMultipleStreamUris(intent)
                if (uris.isEmpty()) return null
                val mime = explicitMime ?: mimeResolver(uris.first())?.lowercase() ?: guessMimeFromUri(uris.first())
                when {
                    mime.startsWith("video/") -> IncomingMediaRoute.OpenMultipleVideos(uris)
                    mime.startsWith("audio/") -> IncomingMediaRoute.OpenMultipleAudio(uris)
                    mime.startsWith("image/") -> IncomingMediaRoute.OpenMultiplePhotos(uris)
                    else -> null
                }
            }
            else -> null
        }
    }

    fun guessMimeFromUri(uri: Uri): String {
        val ext = uri.lastPathSegment?.substringAfterLast('.', "")?.lowercase() ?: return ""
        return when (ext) {
            "mp4", "mkv", "mov", "webm", "avi", "3gp", "m4v", "ts" -> "video/$ext"
            "mp3", "m4a", "wav", "flac", "ogg", "aac", "opus", "wma" -> "audio/$ext"
            "jpg", "jpeg", "png", "webp", "heic", "heif", "dng", "bmp", "gif" -> "image/$ext"
            else -> ""
        }
    }

    private fun extractStreamUri(intent: Intent): Uri? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }

    private fun extractMultipleStreamUris(intent: Intent): List<Uri> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
        }
}
