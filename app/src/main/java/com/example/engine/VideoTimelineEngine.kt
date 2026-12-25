package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.GainProcessor
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.CanvasOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.SingleColorLut
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import com.example.model.*
import java.io.File
import java.util.UUID
import kotlin.math.*

/** One composition factory for encoding and true preview. Build off the main thread. */
@OptIn(UnstableApi::class)
internal object VideoTimelineEngine {
    data class Prepared(val composition: Composition, val temporaryFiles: List<File>) : AutoCloseable {
        override fun close() { temporaryFiles.forEach { it.delete() } }
    }

    data class SourceInfo(val durationMs: Long, val hasVideo: Boolean, val hasAudio: Boolean)

    fun probe(context: Context, uri: Uri): SourceInfo {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            SourceInfo(
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L,
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes",
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
            )
        } finally { retriever.release() }
    }

    fun prepare(context: Context, state: VideoProjectState, dimensions: VideoTimelinePolicy.Dimensions,
                fps: Int, audioOnly: Boolean = false, keepHdr: Boolean = false): Prepared {
        val problems = VideoTimelinePolicy.clipErrors(state)
        require(problems.isEmpty()) { "These edits need a supported renderer: " + problems.joinToString("; ") }
        val totalMs = VideoTimelinePolicy.duration(state.clips)
        require(totalMs > 0) { "Empty timeline" }
        val temporary = mutableListOf<File>()
        try {
            val tracks = if (audioOnly) setOf(C.TRACK_TYPE_AUDIO) else setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO)
            val primary = EditedMediaItemSequence.Builder(tracks)
            val infoCache = mutableMapOf<String, SourceInfo>()
            fun info(uri: String): SourceInfo = infoCache.getOrPut(uri) { probe(context, Uri.parse(uri)) }
            var audible = false
            for (clip in state.clips) {
                val isStill = !clip.sampleDrawableName.isNullOrBlank() || clip.isFreezeFrame
                if (isStill) {
                    if (audioOnly) {
                        primary.addGap(clip.effectiveDurationMs * 1000L)
                    } else {
                        val imageUri = if (!clip.sampleDrawableName.isNullOrBlank()) {
                            val id = context.resources.getIdentifier(clip.sampleDrawableName, "drawable", context.packageName)
                            require(id != 0) { "Sample artwork unavailable" }
                            Uri.parse("android.resource://${context.packageName}/$id")
                        } else {
                            val file = freezeFrame(context, clip, dimensions, temporary)
                            Uri.fromFile(file)
                        }
                        val still = MediaItem.Builder()
                            .setUri(imageUri).setMimeType(MimeTypes.IMAGE_JPEG)
                            .setImageDurationMs(clip.effectiveDurationMs).build()
                        primary.addItem(EditedMediaItem.Builder(still)
                            .setFrameRate(fps).setDurationUs(clip.effectiveDurationMs * 1000L)
                            .setEffects(Effects(emptyList(), fitEffects(dimensions))).build())
                    }
                    continue
                }
                val source = info(clip.sourceUri)
                require(source.hasVideo && source.durationMs > 0) { "${clip.name}: missing or unreadable video" }
                require(clip.trimEndMs <= source.durationMs + 100L) { "${clip.name}: source duration changed; reimport the clip" }
                val end = minOf(clip.trimEndMs, source.durationMs)
                require(end > clip.trimStartMs) { "${clip.name}: empty trim" }
                val gain = if (clip.isMuted) 0f else clip.volume * state.masterVolume
                if (source.hasAudio && gain > 0f) audible = true
                if (audioOnly && (!source.hasAudio || gain == 0f)) {
                    primary.addGap(clip.effectiveDurationMs * 1000L)
                    continue
                }
                val media = MediaItem.Builder().setUri(Uri.parse(clip.sourceUri))
                    .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(clip.trimStartMs).setEndPositionMs(end).build()).build()
                val edited = EditedMediaItem.Builder(media)
                    .setDurationUs(source.durationMs * 1000L)
                    .setRemoveAudio(!audioOnly && (!source.hasAudio || gain == 0f))
                    .setRemoveVideo(audioOnly)
                    .setEffects(Effects(
                        if (gain != 1f && source.hasAudio && gain > 0f) listOf(gainProcessor(gain, clip.effectiveDurationMs, 0L, 0L)) else emptyList(),
                        if (audioOnly) emptyList() else fitEffects(dimensions)))
                if (!audioOnly) edited.setFrameRate(fps)
                if (abs(clip.speed - 1f) > 0.001f) edited.setSpeed(object : SpeedProvider {
                    override fun getSpeed(timeUs: Long) = clip.speed
                    override fun getNextSpeedChangeTimeUs(timeUs: Long) = C.TIME_UNSET
                })
                primary.addItem(edited.build())
            }
            val sequences = mutableListOf(primary.build())
            for (track in state.audioTracks) {
                if (track.isMuted || track.volume == 0f || state.masterVolume == 0f || track.startMs >= totalMs) continue
                val source = info(track.sourceUri)
                require(source.hasAudio && source.durationMs > 0L) { "${track.name}: unreadable audio source" }
                val duration = VideoTimelinePolicy.audioLength(track.startMs, track.durationMs, source.durationMs - track.sourceStartMs, totalMs)
                if (duration <= 0) continue
                audible = true
                val item = MediaItem.Builder().setUri(Uri.parse(track.sourceUri))
                    .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(track.sourceStartMs).setEndPositionMs(track.sourceStartMs + duration).build()).build()
                val seq = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO))
                if (track.startMs > 0L) seq.addGap(track.startMs * 1000L)
                seq.addItem(EditedMediaItem.Builder(item).setDurationUs(source.durationMs * 1000L)
                    .setRemoveVideo(true).setEffects(Effects(listOf(gainProcessor(
                        track.volume * state.masterVolume, duration, track.fadeInMs, track.fadeOutMs)), emptyList())).build())
                sequences.add(seq.build())
            }
            require(!audioOnly || audible) { "No unmuted audio on the timeline" }

            val effects = mutableListOf<Effect>()
            if (!audioOnly) {
                if (state.colorGrade != VideoColorGrade()) effects.add(colorLut(state.colorGrade))
                if (state.subtitles.isNotEmpty() || state.titleOverlayText.isNotBlank() || abs(state.colorGrade.vignette) > 0.01f || VideoTimelinePolicy.dips(state.clips).isNotEmpty()) {
                    effects.add(OverlayEffect(listOf(TimelineOverlay(state))))
                }
            }
            val composition = Composition.Builder(sequences)
                .setEffects(Effects(if (state.equalizer != EqualizerState()) listOf(TimelineEqualizer(state.equalizer)) else emptyList(), effects))
                .setHdrMode(if (keepHdr) Composition.HDR_MODE_KEEP_HDR else Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
                .build()
            return Prepared(composition, temporary)
        } catch (t: Throwable) {
            temporary.forEach { it.delete() }
            throw t
        }
    }

    private fun fitEffects(dimensions: VideoTimelinePolicy.Dimensions): List<Effect> = listOf(
        Presentation.createForWidthAndHeight(dimensions.width, dimensions.height, Presentation.LAYOUT_SCALE_TO_FIT)
    )

    private fun gainProcessor(volume: Float, durationMs: Long, fadeInMs: Long, fadeOutMs: Long): GainProcessor =
        GainProcessor(object : GainProcessor.GainProvider {
            override fun getGainFactorAtSamplePosition(samplePosition: Long, sampleRate: Int): Float =
                VideoTimelinePolicy.gainAt(samplePosition, sampleRate, durationMs, fadeInMs, fadeOutMs, volume)
            override fun isUnityUntil(samplePosition: Long, sampleRate: Int): Long =
                if (volume == 1f && fadeInMs <= 0 && fadeOutMs <= 0) Long.MAX_VALUE else C.TIME_UNSET
        })

    private fun freezeFrame(context: Context, clip: VideoClipItem, dimensions: VideoTimelinePolicy.Dimensions, temporary: MutableList<File>): File {
        val retriever = MediaMetadataRetriever()
        val frame = try {
            retriever.setDataSource(context, Uri.parse(clip.sourceUri))
            val timeUs = clip.freezeAtMs.coerceIn(0, clip.sourceDurationMs - 1) * 1000L
            if (android.os.Build.VERSION.SDK_INT >= 27) retriever.getScaledFrameAtTime(timeUs,
                MediaMetadataRetriever.OPTION_CLOSEST, dimensions.width, dimensions.height)
            else retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
        } finally { retriever.release() }
        requireNotNull(frame) { "Cannot decode freeze frame" }
        val out = File(context.cacheDir, "timeline_freeze_${UUID.randomUUID()}.jpg")
        temporary.add(out)
        try { out.outputStream().use { check(frame.compress(Bitmap.CompressFormat.JPEG, 95, it)) { "Freeze frame encoding failed" } } }
        finally { frame.recycle() }
        require(out.length() > 0L) { "Empty freeze frame" }
        return out
    }

    private fun colorLut(grade: VideoColorGrade): SingleColorLut {
        val n = 17
        val exposure = 2f.pow(grade.exposure.coerceIn(-2f, 2f))
        val contrast = 1f + grade.contrast.coerceIn(-100f, 100f) / 125f
        val saturation = 1f + grade.saturation.coerceIn(-100f, 100f) / 100f
        val warmth = grade.temperature.coerceIn(-100f, 100f) / 350f
        val tint = grade.tint.coerceIn(-100f, 100f) / 350f
        val cube = Array(n) { r -> Array(n) { g -> IntArray(n) { b ->
            val red = r.toFloat() / (n - 1)
            val green = g.toFloat() / (n - 1)
            val blue = b.toFloat() / (n - 1)
            val luma = red * 0.2126f + green * 0.7152f + blue * 0.0722f
            val shadow = (1f - luma).pow(2) * grade.shadows / 400f
            val highlight = luma.pow(2) * grade.highlights / 400f
            fun channel(v: Float, wb: Float): Int {
                val saturated = luma + (v - luma) * saturation
                val adjusted = ((saturated * exposure - 0.5f) * contrast + 0.5f + shadow + highlight + wb).coerceIn(0f, 1f)
                return (adjusted * 255).roundToInt()
            }
            Color.rgb(channel(red, warmth + tint * 0.5f), channel(green, -tint), channel(blue, -warmth + tint * 0.5f))
        } } }
        return SingleColorLut.createFromCube(cube)
    }

    /** Timeline timestamps, real text layout (including RTL), not a UI-only caption. */
    private class TimelineOverlay(private val state: VideoProjectState) : CanvasOverlay(true) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val dips = VideoTimelinePolicy.dips(state.clips)
        private val totalMs = VideoTimelinePolicy.duration(state.clips)
        private var lastSize = 0 to 0
        private var vignette: Shader? = null
        private var lastCaption = ""
        private var captionLayout: StaticLayout? = null
        private var titleLayout: StaticLayout? = null
        override fun onDraw(canvas: Canvas, presentationTimeUs: Long) {
            canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            val w = canvas.width
            val h = canvas.height
            if (lastSize != (w to h)) {
                lastSize = w to h
                val amount = state.colorGrade.vignette.coerceIn(-100f, 100f)
                val edge = Color.argb((abs(amount) * 2.2f).toInt().coerceIn(0, 255),
                    if (amount >= 0f) 0 else 255, if (amount >= 0f) 0 else 255, if (amount >= 0f) 0 else 255)
                vignette = if (abs(amount) > 0.01f) RadialGradient(w / 2f, h / 2f, hypot(w.toFloat(), h.toFloat()) / 2f,
                    intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, edge), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP) else null
                lastCaption = ""
                captionLayout = null
                titleLayout = if (state.titleOverlayText.isNotBlank()) layout(state.titleOverlayText, "Clean", w, h) else null
            }
            vignette?.let { paint.shader = it; canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint); paint.shader = null }
            val ms = presentationTimeUs / 1000L
            val black = dips.maxOfOrNull { it.alpha(ms) } ?: 0f
            if (black > 0f) {
                paint.color = Color.argb((black * 255).roundToInt().coerceIn(0, 255), 0, 0, 0)
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
            }
            val cue = state.subtitles.firstOrNull { ms >= it.startMs && ms < it.endMs }
            val key = cue?.let { it.id + it.text + it.stylePreset }.orEmpty()
            if (lastCaption != key) {
                lastCaption = key
                captionLayout = cue?.let { layout(it.text, it.stylePreset, w, h) }
            }
            titleLayout?.let {
                val edge = minOf(350L, totalMs / 2L).coerceAtLeast(1L)
                val alpha = if (state.titleAnimation == "Fade")
                    minOf(ms.toFloat() / edge, (totalMs - ms).toFloat() / edge).coerceIn(0f, 1f) else 1f
                drawLayout(canvas, it, h * 0.07f, alpha)
            }
            captionLayout?.let { drawLayout(canvas, it, (h * 0.92f - it.height).coerceAtLeast(0f)) }
        }

        private fun layout(text: String, style: String, width: Int, height: Int): StaticLayout {
            val maxWidth = (width * 0.86f).roundToInt().coerceAtLeast(1)
            val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (style == "BoldYellow") Color.YELLOW else Color.WHITE
                typeface = Typeface.create("sans-serif", if (style == "BoldYellow") Typeface.BOLD else Typeface.NORMAL)
                textSize = minOf(width, height) * 0.047f
            }
            fun build() = StaticLayout.Builder.obtain(text, 0, text.length, p, maxWidth)
                .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(true).build()
            var result = build()
            while (result.height > height * 0.48f && p.textSize > 10f) { p.textSize *= 0.85f; result = build() }
            return result
        }

        private fun drawLayout(canvas: Canvas, text: StaticLayout, y: Float, alpha: Float = 1f) {
            val x = (canvas.width - text.width) / 2f
            paint.color = Color.argb((155f * alpha).roundToInt(), 0, 0, 0)
            canvas.drawRoundRect(x - 8, y - 4, x + text.width + 8, y + text.height + 4, 8f, 8f, paint)
            val oldAlpha = text.paint.alpha
            text.paint.alpha = (alpha * 255).roundToInt()
            canvas.save(); canvas.translate(x, y); text.draw(canvas); canvas.restore()
            text.paint.alpha = oldAlpha
        }
    }
}
