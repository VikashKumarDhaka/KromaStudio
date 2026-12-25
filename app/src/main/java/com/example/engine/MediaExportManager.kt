package com.example.engine

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.Matrix
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Contrast
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbAdjustment
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.example.model.AudioExtractionJob
import com.example.model.AudioExportFormat
import com.example.model.ExportConfig
import com.example.model.PhotoEditState
import com.example.model.PhotoFormat
import com.example.model.SubtitleCue
import com.example.model.VideoCodecOption
import com.example.model.VideoProjectState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

data class ExportOutcome(
    val success: Boolean,
    val outputFile: File? = null,
    val mediaStoreUri: Uri? = null,
    val mimeType: String = "",
    val sizeBytes: Long = 0L,
    val message: String
)

/**
 * Watermark-free offline export engine supporting:
 * - Photos (JPEG, PNG with alpha, WebP) saved to Gallery/MediaStore & shareable cache
 * - Video via Media3 Transformer (trim, scale/resolution, H.264/HEVC, contrast/RGB/HSL color grading)
 * - Animated GIF89a export via SimpleGifEncoder
 * - Real Audio track extraction via MediaExtractor + MediaMuxer (.m4a)
 * - SRT subtitle sidecar export
 * - Lossless JSON project backup export
 */
object MediaExportManager {

    private fun exportsDir(context: Context): File {
        val dir = File(context.cacheDir, "exports")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    /**
     * Loads a bitmap from a content:// Uri or bundled drawable name, honoring EXIF orientation
     * and clamping maximum edge to prevent OutOfMemoryError on 50MP/RAW captures.
     */
    fun loadWorkingBitmap(
        context: Context,
        sourceUri: String,
        sampleDrawableName: String?,
        maxEdge: Int = 1280
    ): Bitmap? {
        return try {
            require(maxEdge > 0)
            val resource = sampleDrawableName?.takeIf { it.isNotBlank() }?.let {
                context.resources.getIdentifier(it, "drawable", context.packageName)
            }
            if (resource == 0) return null
            val uri = if (resource == null) Uri.parse(sourceUri) else null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true; inScaled = false }
            if (resource != null) BitmapFactory.decodeResource(context.resources, resource, bounds)
            else context.contentResolver.openInputStream(requireNotNull(uri))?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            if (bounds.outWidth < 1 || bounds.outHeight < 1) return null
            val opts = BitmapFactory.Options().apply {
                inSampleSize = PhotoOutputGeometry.sampleSize(bounds.outWidth, bounds.outHeight, maxEdge)
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inScaled = false
                if (Build.VERSION.SDK_INT >= 26) inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
            }
            var raw = if (resource != null) BitmapFactory.decodeResource(context.resources, resource, opts)
            else context.contentResolver.openInputStream(requireNotNull(uri))?.use {
                BitmapFactory.decodeStream(it, null, opts)
            }
            raw ?: return null
            try {
                // First constrain the decoded bitmap to the requested maximum edge.
                val (width, height) = PhotoOutputGeometry.fitWithin(raw.width, raw.height, maxEdge)
                if (width != raw.width || height != raw.height) {
                    val scaled = Bitmap.createScaledBitmap(raw, width, height, true)
                    if (scaled !== raw) raw.recycle()
                    raw = scaled
                }
                val orientation = if (uri == null) ExifInterface.ORIENTATION_NORMAL else try {
                    context.contentResolver.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
                        ?: ExifInterface.ORIENTATION_NORMAL
                } catch (_: Exception) { ExifInterface.ORIENTATION_NORMAL }
                val transform = PhotoOutputGeometry.exifTransform(orientation)
                if (transform.first || transform.second != 0) {
                    val matrix = Matrix().apply {
                        if (transform.first) postScale(-1f, 1f)
                        postRotate(transform.second.toFloat())
                    }
                    val oriented = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
                    if (oriented !== raw) raw.recycle()
                    raw = oriented
                }
                raw
            } catch (t: Throwable) {
                raw?.recycle()
                throw t
            }
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    suspend fun exportPhoto(
        context: Context,
        projectTitle: String,
        sourceUri: String,
        sampleDrawableName: String?,
        editState: PhotoEditState,
        config: ExportConfig,
        onProgress: (Float) -> Unit
    ): ExportOutcome = withContext(Dispatchers.IO) {
        var source: Bitmap? = null
        var rendered: Bitmap? = null
        var output: File? = null
        try {
            if (config.colorSpace != com.example.model.ColorSpaceOption.SRGB) {
                return@withContext ExportOutcome(false, message = "Photo export currently supports sRGB only. Select sRGB to preserve predictable colors.")
            }
            val caps = DeviceCapabilityDetector.detect(context)
            if (caps.lowStorageWarning) {
                return@withContext ExportOutcome(false, message = "Insufficient storage space (< 500 MB free).")
            }
            require(config.photoMaxEdge in 1..7680) { "Unsupported photo output size" }
            onProgress(0.15f)
            val src = loadWorkingBitmap(context, sourceUri, sampleDrawableName, maxEdge = config.photoMaxEdge)
                ?: return@withContext ExportOutcome(false, message = "Could not decode image. Try a smaller size or reselect the source.")
            source = src
            coroutineContext.ensureActive()
            onProgress(0.35f)
            var result = PhotoRenderEngine.render(src, editState, applyOverlays = true, isExport = true, maxOutputEdge = config.photoMaxEdge)
            rendered = result
            if (result !== src) { src.recycle(); source = null }
            coroutineContext.ensureActive()
            val (width, height) = PhotoOutputGeometry.fitWithin(result.width, result.height, config.photoMaxEdge)
            if (result.width != width || result.height != height) {
                val resized = Bitmap.createScaledBitmap(result, width, height, true)
                if (resized !== result) result.recycle()
                result = resized
                rendered = result
            }
            onProgress(0.75f)

            val fmt = if (config.preserveTransparency && !config.photoFormat.supportsAlpha) PhotoFormat.PNG else config.photoFormat
            if (fmt == PhotoFormat.JPEG && result.hasAlpha()) {
                val flat = Bitmap.createBitmap(result.width, result.height, Bitmap.Config.ARGB_8888)
                Canvas(flat).apply { drawColor(Color.WHITE); drawBitmap(result, 0f, 0f, null) }
                result.recycle()
                rendered = flat
                result = flat
            }
            val compressFmt = when (fmt) {
                PhotoFormat.JPEG -> Bitmap.CompressFormat.JPEG
                PhotoFormat.PNG -> Bitmap.CompressFormat.PNG
                PhotoFormat.WEBP -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
            }

            val safeName = projectTitle.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(36).ifBlank { "kroma_photo" }
            val fileName = "${safeName}_${java.util.UUID.randomUUID()}.${fmt.extension}"
            val outFile = File(exportsDir(context), fileName)
            output = outFile
            val dimensions = "${result.width}×${result.height}"
            FileOutputStream(outFile).use { fos ->
                check(result.compress(compressFmt, config.photoQuality.coerceIn(10, 100), fos)) { "Image encoder failed" }
            }
            require(outFile.length() > 0L) { "Image encoder produced an empty file" }
            result.recycle()
            rendered = null
            coroutineContext.ensureActive()
            onProgress(0.9f)
            val galleryUri = saveImageToGallery(context, outFile, fileName, fmt.mimeType)
            onProgress(1f)
            val location = if (galleryUri != null) "Saved to gallery" else "Ready to share (gallery save unsuccessful)"
            ExportOutcome(true, outFile, galleryUri, fmt.mimeType, outFile.length(),
                "$location · ${fmt.label} $dimensions · ${outFile.length() / 1024} KB")
        } catch (t: Throwable) {
            output?.delete()
            if (t is CancellationException) throw t
            ExportOutcome(false, message = "Photo export failed: ${t.localizedMessage ?: "Try a smaller output size"}")
        } finally {
            if (rendered?.isRecycled == false) rendered.recycle()
            if (source?.isRecycled == false) source.recycle()
        }
    }

    @OptIn(UnstableApi::class)
    suspend fun exportVideo(
        context: Context,
        projectTitle: String,
        videoState: VideoProjectState,
        config: ExportConfig,
        onProgress: (Float) -> Unit
    ): ExportOutcome {
        if (videoState.clips.isEmpty()) return ExportOutcome(false, message = "Add a clip first.")
        if (config.exportGif) {
            val clip = videoState.clips.singleOrNull()
            if (clip == null || clip.speed != 1f || clip.isReversed || clip.isFreezeFrame ||
                videoState.overlayClips.isNotEmpty() || videoState.subtitles.isNotEmpty() ||
                videoState.titleOverlayText.isNotBlank() || videoState.colorGrade != com.example.model.VideoColorGrade()) {
                return ExportOutcome(false, message = "GIF currently supports a single unmodified trimmed clip. Export the edited timeline as video.")
            }
            return exportAnimatedGif(context, projectTitle, videoState, onProgress)
        }
        return exportWithMedia3Transformer(context, projectTitle, videoState, config, onProgress)
    }

    @OptIn(UnstableApi::class)
    private suspend fun exportWithMedia3Transformer(
        context: Context,
        projectTitle: String,
        state: VideoProjectState,
        config: ExportConfig,
        onProgress: (Float) -> Unit
    ): ExportOutcome {
        val audioOnly = config.exportAudioOnly
        val container = if (audioOnly) "audio/mp4" else "video/mp4"
        val name = projectTitle.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(36).ifBlank { "kroma" }
        val fileName = "${name}_${java.util.UUID.randomUUID()}.${if (audioOnly) "m4a" else "mp4"}"
        val outFile = File(exportsDir(context), fileName)
        var prepared: VideoTimelineEngine.Prepared? = null
        try {
            val caps = withContext(Dispatchers.IO) { DeviceCapabilityDetector.detect(context) }
            require(!caps.lowStorageWarning) { "Insufficient storage space" }
            require(audioOnly || config.codec != VideoCodecOption.VP9) { "VP9/WebM export requires a WebM muxer; choose AVC, HEVC or AV1." }
            require(audioOnly || !config.hdrEnabled || caps.supportsHdr) { "HDR encoding is not supported by this device." }
            require(audioOnly || !config.hdrEnabled || (state.colorGrade == com.example.model.VideoColorGrade() &&
                state.subtitles.isEmpty() && state.titleOverlayText.isBlank() && VideoTimelinePolicy.dips(state.clips).isEmpty())) {
                "HDR grading, text overlays and dip transitions are not yet supported; choose SDR or reset the effects."
            }
            val mime = when (config.codec) {
                VideoCodecOption.HEVC -> { require(audioOnly || caps.supportsHevcEncode) { "HEVC encoder is unavailable" }; MimeTypes.VIDEO_H265 }
                VideoCodecOption.AV1 -> { require(audioOnly || caps.supportsAv1Encode) { "AV1 encoder is unavailable" }; MimeTypes.VIDEO_AV1 }
                else -> MimeTypes.VIDEO_H264
            }
            val social = com.example.model.StudioPresets.socialPresets.firstOrNull { it.id == config.activePresetId }
            val ratio = social?.let { it.width.toFloat() / it.height } ?: state.aspectRatio.ratio
            val w = social?.width ?: config.resolution.width
            val h = social?.height ?: config.resolution.height
            val dimensions = VideoTimelinePolicy.dimensions(w, h, ratio)
            val fps = config.fps.coerceIn(1, 120)
            onProgress(0.04f)
            val built = withContext(Dispatchers.IO) {
                VideoTimelineEngine.prepare(context, state, dimensions, fps, audioOnly, config.hdrEnabled)
            }
            prepared = built
            val encoded = withContext(Dispatchers.Main.immediate) {
                val result = kotlinx.coroutines.CompletableDeferred<ExportResult>()
                val builder = Transformer.Builder(context).setAudioMimeType(MimeTypes.AUDIO_AAC)
                if (!audioOnly) {
                    val encoder = androidx.media3.transformer.DefaultEncoderFactory.Builder(context)
                        .setRequestedVideoEncoderSettings(androidx.media3.transformer.VideoEncoderSettings.Builder()
                            .setBitrate(config.bitrateMbps.coerceIn(1, 100) * 1_000_000).build())
                        .setEnableFallback(true).build()
                    builder.setVideoMimeType(mime).setEncoderFactory(encoder)
                }
                val transformer = builder.addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        result.complete(exportResult)
                    }
                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        result.completeExceptionally(exportException)
                    }
                }).build()
                try {
                    transformer.start(built.composition, outFile.absolutePath)
                    val progress = ProgressHolder()
                    while (!result.isCompleted) {
                        if (transformer.getProgress(progress) == Transformer.PROGRESS_STATE_AVAILABLE) {
                            onProgress(0.05f + 0.85f * progress.progress.coerceIn(0, 100) / 100f)
                        }
                        delay(150L)
                    }
                    result.await()
                } finally {
                    if (!result.isCompleted) transformer.cancel()
                }
            }
            return withContext(Dispatchers.IO) {
                require(outFile.isFile && outFile.length() > 0L) { "Encoder produced an empty file" }
                require(audioOnly && encoded.audioMimeType != null || !audioOnly && encoded.videoMimeType != null) {
                    "Encoded file contains no requested media track"
                }
                val gallery = if (audioOnly) publishMedia(context, outFile, fileName, container,
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, Environment.DIRECTORY_MUSIC)
                    else saveVideoToGallery(context, outFile, fileName, container)
                val sidecar = if (!audioOnly && config.exportSrtSidecar && state.subtitles.isNotEmpty()) {
                    val srt = exportSrt(context, name, state.subtitles.mapNotNull { cue ->
                        val end = minOf(cue.endMs, VideoTimelinePolicy.duration(state.clips))
                        if (end <= cue.startMs) null else cue.copy(endMs = end)
                    })
                    if (srt.success) "; SRT created in export cache" else "; SRT could not be created"
                } else ""
                val actual = if (audioOnly) "AAC audio" else "${encoded.width}×${encoded.height} · ${encoded.videoMimeType?.substringAfter('/')}"
                val location = if (gallery == null) "Ready to share (gallery save unsuccessful)" else "Saved to library"
                onProgress(1f)
                ExportOutcome(true, outFile, gallery, container, outFile.length(),
                    "$location · $actual · ${outFile.length() / 1024} KB$sidecar")
            }
        } catch (t: Throwable) {
            outFile.delete()
            if (t is CancellationException) throw t
            DiagnosticLogger.warn("Export", "timeline", "Timeline export failed: " + t.javaClass.simpleName)
            return ExportOutcome(false, message = "Timeline export failed: ${t.localizedMessage ?: "Unsupported media or encoder"}")
        } finally {
            prepared?.close()
        }
    }

    suspend fun exportAnimatedGif(
        context: Context,
        projectTitle: String,
        videoState: VideoProjectState,
        onProgress: (Float) -> Unit
    ): ExportOutcome = withContext(Dispatchers.IO) {
        try {
            val firstClip = videoState.clips.firstOrNull()
                ?: return@withContext ExportOutcome(false, message = "No clip available for GIF export.")

            val safeName = projectTitle.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(36).ifBlank { "kroma_gif" }
            val outFile = File(exportsDir(context), "${safeName}_${System.currentTimeMillis()}.gif")
            val frames = mutableListOf<Bitmap>()

            if (firstClip.sampleDrawableName == null && firstClip.sourceUri.startsWith("content://")) {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, Uri.parse(firstClip.sourceUri))
                    val startMs = firstClip.trimStartMs.coerceAtLeast(0L)
                    val endMs = firstClip.trimEndMs.coerceAtLeast(startMs + 500L)
                    val frameCount = 12
                    val step = ((endMs - startMs) / frameCount).coerceAtLeast(80L)
                    for (i in 0 until frameCount) {
                        val tUs = (startMs + i * step) * 1000L
                        val f = retriever.getFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        if (f != null) {
                            frames.add(Bitmap.createScaledBitmap(f, 360, (360f * f.height / f.width.coerceAtLeast(1)).roundToInt().coerceAtLeast(200), true))
                            f.recycle()
                        }
                        onProgress(0.1f + (i.toFloat() / frameCount) * 0.5f)
                    }
                } finally {
                    retriever.release()
                }
            } else {
                // Sample artwork motion-zoom sequence for starter preview project
                val base = loadWorkingBitmap(context, firstClip.sourceUri, firstClip.sampleDrawableName, 480)
                    ?: return@withContext ExportOutcome(false, message = "Could not load clip source for GIF.")
                val w = 360
                val h = (360f * base.height / base.width.coerceAtLeast(1)).roundToInt().coerceAtLeast(200)
                val scaled = Bitmap.createScaledBitmap(base, w, h, true)
                base.recycle()
                for (i in 0 until 8) {
                    val cropFactor = 1f - i * 0.02f
                    val cw = (w * cropFactor).roundToInt()
                    val ch = (h * cropFactor).roundToInt()
                    val frame = Bitmap.createBitmap(scaled, (w - cw) / 2, (h - ch) / 2, cw, ch)
                    frames.add(Bitmap.createScaledBitmap(frame, w, h, true))
                    frame.recycle()
                    onProgress(0.1f + i * 0.06f)
                }
                scaled.recycle()
            }

            if (frames.isEmpty()) {
                return@withContext ExportOutcome(false, message = "No video frames could be decoded.")
            }

            FileOutputStream(outFile).use { fos ->
                val encoder = SimpleGifEncoder(fos)
                encoder.start(frames.first().width, frames.first().height, loopForever = true)
                frames.forEachIndexed { idx, frame ->
                    encoder.addFrame(frame, delayMs = 140)
                    frame.recycle()
                    onProgress(0.6f + (idx.toFloat() / frames.size) * 0.35f)
                }
                encoder.finish()
            }
            onProgress(1f)
            ExportOutcome(
                success = true,
                outputFile = outFile,
                mimeType = "image/gif",
                sizeBytes = outFile.length(),
                message = "Exported Animated GIF (${outFile.length() / 1024} KB)."
            )
        } catch (t: Throwable) {
            ExportOutcome(false, message = "GIF export failed: ${t.localizedMessage ?: "Unknown error"}")
        }
    }

    suspend fun extractAudioTrack(
        context: Context,
        projectTitle: String,
        sourceUri: String,
        onProgress: (Float) -> Unit
    ): ExportOutcome = extractAudioInternal(context, projectTitle, sourceUri, 0L, 0L, onProgress)

    private suspend fun extractAudioInternal(
        context: Context, projectTitle: String, sourceUri: String,
        startMs: Long, endMs: Long, onProgress: (Float) -> Unit
    ): ExportOutcome {
        val job = AudioExtractionEngine.extractAudio(context, AudioExtractionJob(
            id = java.util.UUID.randomUUID().toString(),
            sourceUri = sourceUri, sourceTitle = projectTitle,
            format = AudioExportFormat.M4A_COPY, trimStartMs = startMs, trimEndMs = endMs
        )) { progress, _ -> onProgress(progress) }
        val file = job.outputPath?.let(::File)
        return if (file != null && file.length() > 0L) {
            onProgress(1f)
            ExportOutcome(true, file, null, "audio/mp4", file.length(), job.status)
        } else ExportOutcome(false, message = job.status)
    }

    fun exportSrt(context: Context, projectTitle: String, cues: List<SubtitleCue>): ExportOutcome {
        return try {
            val content = SrtCodec.encode(cues)
            val safeName = projectTitle.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(36).ifBlank { "kroma_captions" }
            val outFile = File(exportsDir(context), "${safeName}.srt")
            outFile.writeText(content, Charsets.UTF_8)
            ExportOutcome(
                success = true,
                outputFile = outFile,
                mimeType = "application/x-subrip",
                sizeBytes = outFile.length(),
                message = "Exported ${cues.size} SRT caption cues."
            )
        } catch (t: Throwable) {
            ExportOutcome(false, message = "SRT export failed: ${t.localizedMessage}")
        }
    }

    fun exportFrameSnapshot(context: Context, projectTitle: String, videoUri: String, sampleDrawable: String?, timeMs: Long): ExportOutcome {
        return try {
            val frame = if (sampleDrawable == null && videoUri.startsWith("content://")) {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, Uri.parse(videoUri))
                    retriever.getFrameAtTime(timeMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                } finally {
                    retriever.release()
                }
            } else {
                loadWorkingBitmap(context, videoUri, sampleDrawable, 1440)
            } ?: return ExportOutcome(false, message = "Could not extract video frame.")

            val safeName = projectTitle.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(36)
            val fileName = "${safeName}_frame_${timeMs}ms.png"
            val outFile = File(exportsDir(context), fileName)
            FileOutputStream(outFile).use { fos ->
                frame.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
            val uri = saveImageToGallery(context, outFile, fileName, "image/png")
            frame.recycle()
            ExportOutcome(true, outFile, uri, "image/png", outFile.length(), "Frame extracted to Gallery.")
        } catch (t: Throwable) {
            ExportOutcome(false, message = "Frame extract failed: ${t.localizedMessage}")
        }
    }

    fun shareFile(context: Context, file: File, mimeType: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share from Kroma Studio").apply {
            if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }

    private fun saveImageToGallery(context: Context, file: File, displayName: String, mimeType: String): Uri? =
        publishMedia(context, file, displayName, mimeType, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, Environment.DIRECTORY_PICTURES)

    private fun saveVideoToGallery(context: Context, file: File, displayName: String, mimeType: String): Uri? =
        publishMedia(context, file, displayName, mimeType, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, Environment.DIRECTORY_MOVIES)

    private fun publishMedia(context: Context, file: File, name: String, mime: String, collection: Uri, directory: String): Uri? {
        val resolver = context.contentResolver
        var inserted: Uri? = null
        return try {
            require(file.isFile && file.length() > 0L)
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                if (Build.VERSION.SDK_INT >= 29) {
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "$directory/KromaStudio")
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
            }
            val uri = resolver.insert(collection, values) ?: return null
            inserted = uri
            requireNotNull(resolver.openOutputStream(uri)).use { out ->
                file.inputStream().use { input ->
                    require(input.copyTo(out) == file.length()) { "Incomplete media write" }
                }
            }
            if (Build.VERSION.SDK_INT >= 29) {
                val published = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                check(resolver.update(uri, published, null, null) > 0) { "Media could not be published" }
            }
            uri
        } catch (_: Exception) {
            inserted?.let { try { resolver.delete(it, null, null) } catch (_: Exception) {} }
            null
        }
    }
}

internal object PhotoOutputGeometry {
    fun sampleSize(width: Int, height: Int, maxEdge: Int): Int {
        require(width > 0 && height > 0 && maxEdge > 0)
        val largest = max(width, height)
        var sample = 1
        while (largest.toLong() / (2L * sample) >= maxEdge && sample < (1 shl 29)) sample *= 2
        return sample
    }

    fun fitWithin(width: Int, height: Int, maxEdge: Int): Pair<Int, Int> {
        require(width > 0 && height > 0 && maxEdge > 0)
        val largest = max(width, height)
        if (largest <= maxEdge) return width to height
        val factor = maxEdge.toDouble() / largest
        return (width * factor).roundToInt().coerceAtLeast(1) to (height * factor).roundToInt().coerceAtLeast(1)
    }

    // ExifInterface convention: horizontal flip followed by clockwise rotation.
    fun exifTransform(orientation: Int): Pair<Boolean, Int> = when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> true to 0
        ExifInterface.ORIENTATION_ROTATE_180 -> false to 180
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> true to 180
        ExifInterface.ORIENTATION_TRANSPOSE -> true to 270
        ExifInterface.ORIENTATION_ROTATE_90 -> false to 90
        ExifInterface.ORIENTATION_TRANSVERSE -> true to 90
        ExifInterface.ORIENTATION_ROTATE_270 -> false to 270
        else -> false to 0
    }
}
