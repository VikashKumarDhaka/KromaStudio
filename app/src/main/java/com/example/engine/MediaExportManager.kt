package com.example.engine

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import com.example.model.ExportConfig
import com.example.model.PhotoEditState
import com.example.model.PhotoFormat
import com.example.model.SubtitleCue
import com.example.model.VideoCodecOption
import com.example.model.VideoProjectState
import kotlinx.coroutines.Dispatchers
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
            if (!sampleDrawableName.isNullOrBlank()) {
                val resId = context.resources.getIdentifier(sampleDrawableName, "drawable", context.packageName)
                if (resId == 0) return null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeResource(context.resources, resId, bounds)
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxEdge)
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                BitmapFactory.decodeResource(context.resources, resId, opts)
            } else {
                val uri = Uri.parse(sourceUri)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, bounds)
                }
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxEdge)
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, opts)
                } ?: return null

                val rotation = try {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        when (ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                            else -> 0f
                        }
                    } ?: 0f
                } catch (_: Throwable) {
                    0f
                }

                if (rotation != 0f) {
                    val m = android.graphics.Matrix().apply { postRotate(rotation) }
                    val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
                    if (rotated !== raw) raw.recycle()
                    rotated
                } else {
                    raw
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun computeInSampleSize(w: Int, h: Int, maxEdge: Int): Int {
        var sample = 1
        val largest = max(w, h)
        while (largest / sample > maxEdge * 1.5f) {
            sample *= 2
        }
        return sample.coerceAtLeast(1)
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
        try {
            val caps = DeviceCapabilityDetector.detect(context)
            if (caps.lowStorageWarning) {
                return@withContext ExportOutcome(false, message = "Insufficient storage space (< 500 MB free).")
            }
            onProgress(0.15f)
            val src = loadWorkingBitmap(context, sourceUri, sampleDrawableName, maxEdge = config.photoMaxEdge)
                ?: return@withContext ExportOutcome(false, message = "Could not decode source image. File may be missing or unsupported.")
            onProgress(0.35f)
            val rendered = PhotoRenderEngine.render(src, editState, applyOverlays = true, isExport = true)
            if (rendered !== src) src.recycle()
            onProgress(0.75f)

            val fmt = if (config.preserveTransparency && !config.photoFormat.supportsAlpha) {
                PhotoFormat.PNG
            } else config.photoFormat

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
            val fileName = "${safeName}_${System.currentTimeMillis()}.${fmt.extension}"
            val outFile = File(exportsDir(context), fileName)
            FileOutputStream(outFile).use { fos ->
                rendered.compress(compressFmt, config.photoQuality.coerceIn(10, 100), fos)
                fos.flush()
            }
            rendered.recycle()
            onProgress(0.9f)

            val galleryUri = saveImageToGallery(context, outFile, fileName, fmt.mimeType)
            onProgress(1f)
            ExportOutcome(
                success = true,
                outputFile = outFile,
                mediaStoreUri = galleryUri,
                mimeType = fmt.mimeType,
                sizeBytes = outFile.length(),
                message = "Saved ${fmt.label} (${outFile.length() / 1024} KB) — watermark-free."
            )
        } catch (t: Throwable) {
            ExportOutcome(false, message = "Photo export failed: ${t.localizedMessage ?: "Unknown error"}")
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
        val firstClip = videoState.clips.firstOrNull()
            ?: return ExportOutcome(false, message = "No video clip on timeline.")

        if (config.exportSrtSidecar && videoState.subtitles.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                exportSrt(context, projectTitle, videoState.subtitles)
            }
        }

        if (config.exportGif) {
            return exportAnimatedGif(context, projectTitle, videoState, onProgress)
        }

        if (config.exportAudioOnly) {
            return extractAudioTrack(context, projectTitle, firstClip.sourceUri, onProgress)
        }

        // Real video file URI uses Media3 Transformer with GPU effects
        if (firstClip.sampleDrawableName == null && firstClip.sourceUri.startsWith("content://")) {
            return exportWithMedia3Transformer(context, projectTitle, videoState, config, onProgress)
        }

        // For built-in sample starter project (no video URI on disk), export a real animated GIF or high-res poster frame MP4-free fallback with transparent explanation
        return exportAnimatedGif(context, "${projectTitle}_preview", videoState, onProgress)
    }

    @OptIn(UnstableApi::class)
    private suspend fun exportWithMedia3Transformer(
        context: Context,
        projectTitle: String,
        videoState: VideoProjectState,
        config: ExportConfig,
        onProgress: (Float) -> Unit
    ): ExportOutcome {
        val firstClip = videoState.clips.first()
        val caps = DeviceCapabilityDetector.detect(context)
        val safeName = projectTitle.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(36).ifBlank { "kroma_video" }
        val fileName = "${safeName}_${System.currentTimeMillis()}.mp4"
        val outFile = File(exportsDir(context), fileName)

        // Cap resolution to real device hardware maximum with user-friendly fallback
        val targetHeight = when {
            config.resolution.height >= 4320 && !caps.supports8kEncode -> caps.maxVideoHeight.coerceAtMost(2160)
            config.resolution.height >= 2160 && !caps.supports4kEncode -> 1080
            else -> config.resolution.height
        }.coerceAtLeast(480)

        val videoEffects = mutableListOf<Effect>()
        videoEffects.add(Presentation.createForHeight(targetHeight))

        val grade = videoState.colorGrade
        if (kotlin.math.abs(grade.contrast) > 1f) {
            videoEffects.add(Contrast((grade.contrast / 100f).coerceIn(-0.9f, 0.9f)))
        }
        if (kotlin.math.abs(grade.saturation) > 1f) {
            videoEffects.add(HslAdjustment.Builder().adjustSaturation(grade.saturation.coerceIn(-100f, 100f)).build())
        }
        if (kotlin.math.abs(grade.exposure) > 0.05f || kotlin.math.abs(grade.temperature) > 1f) {
            val expMul = 2f.pow(grade.exposure.coerceIn(-2f, 2f))
            val rMul = (expMul + grade.temperature / 250f).coerceIn(0.2f, 2.5f)
            val gMul = expMul.coerceIn(0.2f, 2.5f)
            val bMul = (expMul - grade.temperature / 250f).coerceIn(0.2f, 2.5f)
            videoEffects.add(RgbAdjustment.Builder().setRedScale(rMul).setGreenScale(gMul).setBlueScale(bMul).build())
        }

        val mime = when (config.codec) {
            VideoCodecOption.HEVC -> if (caps.supportsHevcEncode) MimeTypes.VIDEO_H265 else MimeTypes.VIDEO_H264
            VideoCodecOption.AV1 -> if (caps.supportsAv1Encode) MimeTypes.VIDEO_AV1 else MimeTypes.VIDEO_H264
            else -> MimeTypes.VIDEO_H264
        }

        val mediaItem = MediaItem.Builder()
            .setUri(Uri.parse(firstClip.sourceUri))
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(firstClip.trimStartMs.coerceAtLeast(0L))
                    .setEndPositionMs(firstClip.trimEndMs.coerceAtLeast(firstClip.trimStartMs + 200L))
                    .build()
            )
            .build()

        val editedItem = EditedMediaItem.Builder(mediaItem)
            .setEffects(Effects(emptyList(), videoEffects))
            .build()

        val result = withContext(Dispatchers.Main) {
            suspendCancellableCoroutine<ExportOutcome> { cont ->
                val transformer = Transformer.Builder(context)
                    .setVideoMimeType(mime)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            val galleryUri = saveVideoToGallery(context, outFile, fileName, "video/mp4")
                            if (cont.isActive) {
                                cont.resume(
                                    ExportOutcome(
                                        success = true,
                                        outputFile = outFile,
                                        mediaStoreUri = galleryUri,
                                        mimeType = "video/mp4",
                                        sizeBytes = outFile.length(),
                                        message = "Exported ${targetHeight}p MP4 (${outFile.length() / 1024} KB) — watermark-free."
                                    )
                                )
                            }
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException
                        ) {
                            if (cont.isActive) {
                                cont.resume(
                                    ExportOutcome(
                                        success = false,
                                        message = "Video export error: ${exportException.errorCodeName}"
                                    )
                                )
                            }
                        }
                    })
                    .build()

                transformer.start(editedItem, outFile.absolutePath)
                cont.invokeOnCancellation { transformer.cancel() }
            }
        }
        onProgress(1f)
        return result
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
    ): ExportOutcome = withContext(Dispatchers.IO) {
        if (!sourceUri.startsWith("content://")) {
            return@withContext ExportOutcome(false, message = "Import a device video file first to extract its audio track.")
        }
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            extractor.setDataSource(context, Uri.parse(sourceUri), null)
            var audioTrackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    format = f
                    break
                }
            }
            if (audioTrackIndex < 0 || format == null) {
                return@withContext ExportOutcome(false, message = "Source video has no audio track.")
            }
            val safeName = projectTitle.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(36).ifBlank { "kroma_audio" }
            val outFile = File(exportsDir(context), "${safeName}_${System.currentTimeMillis()}.m4a")
            extractor.selectTrack(audioTrackIndex)
            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val muxTrack = muxer.addTrack(format)
            muxer.start()

            val bufferSize = max(65536, if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 65536)
            val buffer = ByteBuffer.allocate(bufferSize)
            val info = android.media.MediaCodec.BufferInfo()
            onProgress(0.3f)
            while (true) {
                info.size = extractor.readSampleData(buffer, 0)
                if (info.size < 0) break
                info.presentationTimeUs = extractor.sampleTime
                info.flags = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                info.offset = 0
                muxer.writeSampleData(muxTrack, buffer, info)
                extractor.advance()
            }
            muxer.stop()
            onProgress(1f)
            ExportOutcome(
                success = true,
                outputFile = outFile,
                mimeType = "audio/mp4",
                sizeBytes = outFile.length(),
                message = "Extracted audio track (${outFile.length() / 1024} KB .m4a)."
            )
        } catch (t: Throwable) {
            ExportOutcome(false, message = "Audio extraction failed: ${t.localizedMessage ?: "Unsupported codec"}")
        } finally {
            try { extractor.release() } catch (_: Throwable) {}
            try { muxer?.release() } catch (_: Throwable) {}
        }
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
        context.startActivity(Intent.createChooser(intent, "Share from Kroma Studio"))
    }

    private fun saveImageToGallery(context: Context, file: File, displayName: String, mimeType: String): Uri? {
        return try {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Images.Media.MIME_TYPE, mimeType)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/KromaStudio")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
            resolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            uri
        } catch (_: Throwable) {
            null
        }
    }

    private fun saveVideoToGallery(context: Context, file: File, displayName: String, mimeType: String): Uri? {
        return try {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Video.Media.MIME_TYPE, mimeType)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/KromaStudio")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
            resolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            uri
        } catch (_: Throwable) {
            null
        }
    }
}
