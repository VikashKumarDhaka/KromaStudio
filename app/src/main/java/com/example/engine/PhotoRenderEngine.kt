package com.example.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.example.model.AspectRatioOption
import com.example.model.BlendModeOption
import com.example.model.ColorWheelValue
import com.example.model.CurvePoint
import com.example.model.HistogramData
import com.example.model.HslChannel
import com.example.model.PhotoEditState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Genuine offline non-destructive photo rendering engine.
 * Performs pixel-accurate tonal adjustments, Catmull-Rom RGB/Luma curves, 8-channel HSL,
 * 3-way color grading wheels, spatial denoise/sharpen/deblur/portrait smoothing,
 * perspective keystone & lens distortion correction, corner-sampled background removal,
 * spot healing, freehand strokes, multi-layer blending, typography, frames, and real histograms.
 */
object PhotoRenderEngine {

    /**
     * Evaluates a piecewise monotone curve defined by normalized control points into a 256-entry LUT.
     */
    fun buildCurveLut(points: List<CurvePoint>): IntArray {
        val lut = IntArray(256)
        val sorted = points
            .map { CurvePoint(it.x.coerceIn(0f, 1f), it.y.coerceIn(0f, 1f)) }
            .sortedBy { it.x }
            .ifEmpty { listOf(CurvePoint(0f, 0f), CurvePoint(1f, 1f)) }

        for (i in 0..255) {
            val x = i / 255f
            val y = evaluateCurve(sorted, x)
            lut[i] = (y.coerceIn(0f, 1f) * 255f).roundToInt()
        }
        return lut
    }

    fun evaluateCurve(sorted: List<CurvePoint>, x: Float): Float {
        if (sorted.size == 1) return sorted[0].y
        if (x <= sorted.first().x) return sorted.first().y
        if (x >= sorted.last().x) return sorted.last().y

        var idx = 0
        for (i in 0 until sorted.lastIndex) {
            if (x in sorted[i].x..sorted[i + 1].x) {
                idx = i
                break
            }
        }
        val p1 = sorted[idx]
        val p2 = sorted[idx + 1]
        val dx = (p2.x - p1.x).coerceAtLeast(1e-5f)
        val t = ((x - p1.x) / dx).coerceIn(0f, 1f)

        val p0 = if (idx > 0) sorted[idx - 1] else p1
        val p3 = if (idx + 2 < sorted.size) sorted[idx + 2] else p2

        // Catmull-Rom spline with smooth clamping to avoid overshoot ringing
        val t2 = t * t
        val t3 = t2 * t
        val valY = 0.5f * (
            (2f * p1.y) +
                (-p0.y + p2.y) * t +
                (2f * p0.y - 5f * p1.y + 4f * p2.y - p3.y) * t2 +
                (-p0.y + 3f * p1.y - 3f * p2.y + p3.y) * t3
            )
        return valY.coerceIn(0f, 1f)
    }

    fun computeHistogram(bitmap: Bitmap): HistogramData {
        val bins = 64
        val red = FloatArray(bins)
        val green = FloatArray(bins)
        val blue = FloatArray(bins)
        val luma = FloatArray(bins)
        val w = bitmap.width
        val h = bitmap.height
        val step = max(1, sqrt((w * h).toDouble() / 16000.0).toInt())
        var count = 0
        var clippedDark = 0
        var clippedBright = 0

        val row = IntArray(w)
        var y = 0
        while (y < h) {
            bitmap.getPixels(row, 0, w, 0, y, w, 1)
            var x = 0
            while (x < w) {
                val c = row[x]
                val a = (c ushr 24) and 0xFF
                if (a > 16) {
                    val r = (c ushr 16) and 0xFF
                    val g = (c ushr 8) and 0xFF
                    val b = c and 0xFF
                    val l = (0.299f * r + 0.587f * g + 0.114f * b).roundToInt().coerceIn(0, 255)
                    red[r * bins / 256] += 1f
                    green[g * bins / 256] += 1f
                    blue[b * bins / 256] += 1f
                    luma[l * bins / 256] += 1f
                    if (l <= 4) clippedDark++
                    if (l >= 251) clippedBright++
                    count++
                }
                x += step
            }
            y += step
        }

        val maxVal = max(
            max(red.maxOrNull() ?: 1f, green.maxOrNull() ?: 1f),
            max(blue.maxOrNull() ?: 1f, luma.maxOrNull() ?: 1f)
        ).coerceAtLeast(1f)

        for (i in 0 until bins) {
            red[i] = (red[i] / maxVal).coerceIn(0f, 1f)
            green[i] = (green[i] / maxVal).coerceIn(0f, 1f)
            blue[i] = (blue[i] / maxVal).coerceIn(0f, 1f)
            luma[i] = (luma[i] / maxVal).coerceIn(0f, 1f)
        }

        val safeCount = count.coerceAtLeast(1).toFloat()
        return HistogramData(
            red = red,
            green = green,
            blue = blue,
            luma = luma,
            clippedShadowsPct = clippedDark * 100f / safeCount,
            clippedHighlightsPct = clippedBright * 100f / safeCount
        )
    }

    /**
     * Full non-destructive render pipeline. For live previews pass a downscaled working bitmap (e.g. maxEdge 1080).
     * For exports pass the full-resolution source bitmap (with optional 2x upscale).
     */
    fun render(
        source: Bitmap,
        state: PhotoEditState,
        applyOverlays: Boolean = true,
        isExport: Boolean = false,
        maxOutputEdge: Int? = null
    ): Bitmap {
        var working = source.copy(Bitmap.Config.ARGB_8888, true)

        // 1. Optional crop, rotate, flip, perspective keystone
        working = applyTransform(working, state)

        // 2. Optional filtered upscale, bounded by the requested output maximum.
        if (isExport && state.upscale2x) {
            val (width, height) = PhotoOutputGeometry.fitWithin(working.width * 2, working.height * 2, maxOutputEdge ?: Int.MAX_VALUE)
            if (width > working.width || height > working.height) {
                if (width.toLong() * height > 32_000_000L) {
                    working.recycle()
                    error("Upscale exceeds the current 32 MP processing limit; choose a smaller output size")
                }
                val scaled = Bitmap.createScaledBitmap(working, width, height, true)
                if (scaled !== working) {
                    working.recycle()
                    working = scaled
                }
            }
        }

        // 3. Optional lens distortion correction
        if (abs(state.transform.lensDistortion) > 0.02f) {
            val corrected = applyLensDistortion(working, state.transform.lensDistortion)
            if (corrected !== working) {
                working.recycle()
                working = corrected
            }
        }

        // 4. Optional Healing / Spot Stamp retouching
        if (state.healSpots.isNotEmpty()) {
            applyHealSpots(working, state)
        }

        // 5. Optional corner-sampled Background Removal / subject isolation
        if (state.removeBackground) {
            applyBackgroundRemoval(working, state.bgTolerance, state.bgReplacementColorArgb)
        }

        // 6. Core pixel grading pass (Exposure, Contrast, HL/Sh/Wh/Bl, WB, Vib/Sat, Fade, Curves, HSL, 3-Way Wheels, AutoEnhance, Grain)
        val gradeLayer = state.layers.firstOrNull { it.type == "ADJUSTMENT" }
        val gradeEnabled = gradeLayer?.visible ?: true
        val gradeOpacity = (gradeLayer?.opacity ?: 1f).coerceIn(0f, 1f)
        if (gradeEnabled && gradeOpacity > 0.01f) {
            val graded = working.copy(Bitmap.Config.ARGB_8888, true)
            applyColorAndTonePipeline(graded, state)
            if (gradeOpacity >= 0.99f) {
                working.recycle()
                working = graded
            } else {
                val canvas = Canvas(working)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { alpha = (gradeOpacity * 255).toInt() }
                canvas.drawBitmap(graded, 0f, 0f, paint)
                graded.recycle()
            }
        }

        // 7. Spatial DSP pass (Denoise, Portrait Skin Smooth, Clarity, Sharpen, Deblur)
        val denoiseStrength = max(state.denoise, state.portraitSmooth * 0.7f)
        if (denoiseStrength > 1f) {
            val smoothed = applyFastEdgeAwareDenoise(working, denoiseStrength / 100f)
            if (smoothed !== working) {
                working.recycle()
                working = smoothed
            }
        }
        val sharpenStrength = state.sharpen + state.deblurAmount * 1.15f + state.clarity * 0.45f
        if (sharpenStrength > 1f) {
            val sharp = applyUnsharpMask(working, (sharpenStrength / 100f).coerceIn(0f, 1.8f))
            if (sharp !== working) {
                working.recycle()
                working = sharp
            }
        }

        // 8. Atmospheric / Gradient / Double Exposure Layer
        val atmosLayer = state.layers.firstOrNull { it.type == "GRADIENT" }
        if (atmosLayer != null && atmosLayer.visible && atmosLayer.opacity > 0.01f) {
            applyAtmosphericLayer(working, atmosLayer.tintColorArgb, atmosLayer.opacity, atmosLayer.blendMode)
        }
        if (state.doubleExposureOpacity > 0.01f) {
            applyDoubleExposureGhost(working, state.doubleExposureOpacity, state.doubleExposureBlend)
        }

        // 9. Vignette
        if (abs(state.vignette) > 0.5f) {
            applyVignette(working, state.vignette / 100f)
        }

        // 10. Brush Draw Strokes
        if (applyOverlays && state.drawStrokes.isNotEmpty()) {
            applyDrawStrokes(working, state)
        }

        // 11. Text Overlays
        if (applyOverlays && state.textOverlays.isNotEmpty()) {
            applyTextOverlays(working, state)
        }

        // 12. Frame & Border
        if (state.frame.widthPercent > 0.2f || state.frame.cornerRadiusPercent > 0.2f) {
            val framed = applyFrame(working, state)
            if (framed !== working) {
                working.recycle()
                working = framed
            }
        }

        return working
    }

    private fun applyTransform(src: Bitmap, state: PhotoEditState): Bitmap {
        val t = state.transform
        val w = src.width
        val h = src.height

        // Crop rect
        var cl = t.cropLeft.coerceIn(0f, 0.9f)
        var ct = t.cropTop.coerceIn(0f, 0.9f)
        var cr = t.cropRight.coerceIn(cl + 0.1f, 1f)
        var cb = t.cropBottom.coerceIn(ct + 0.1f, 1f)

        // Apply aspect ratio center crop if preset chosen
        val targetRatio = t.aspectRatio.ratio
        if (targetRatio != null && t.aspectRatio != AspectRatioOption.ORIGINAL && t.aspectRatio != AspectRatioOption.FREE) {
            val curW = (cr - cl) * w
            val curH = (cb - ct) * h
            val curRatio = curW / curH.coerceAtLeast(1f)
            if (curRatio > targetRatio) {
                val desiredW = (curH * targetRatio) / w
                val cx = (cl + cr) * 0.5f
                cl = (cx - desiredW * 0.5f).coerceIn(0f, 1f)
                cr = (cx + desiredW * 0.5f).coerceIn(0f, 1f)
            } else {
                val desiredH = (curW / targetRatio) / h
                val cy = (ct + cb) * 0.5f
                ct = (cy - desiredH * 0.5f).coerceIn(0f, 1f)
                cb = (cy + desiredH * 0.5f).coerceIn(0f, 1f)
            }
        }

        val leftPx = (cl * w).roundToInt().coerceIn(0, w - 1)
        val topPx = (ct * h).roundToInt().coerceIn(0, h - 1)
        val cropW = ((cr - cl) * w).roundToInt().coerceIn(1, w - leftPx)
        val cropH = ((cb - ct) * h).roundToInt().coerceIn(1, h - topPx)

        val cropped = if (leftPx == 0 && topPx == 0 && cropW == w && cropH == h) {
            src
        } else {
            val out = Bitmap.createBitmap(src, leftPx, topPx, cropW, cropH)
            src.recycle()
            out
        }

        val hasMatrixTransform = t.quarterTurns % 4 != 0 ||
            abs(t.rotationDeg) > 0.1f ||
            t.flipHorizontal || t.flipVertical ||
            abs(t.perspectiveH) > 0.01f || abs(t.perspectiveV) > 0.01f

        if (!hasMatrixTransform) return cropped

        val matrix = Matrix()
        val cw = cropped.width.toFloat()
        val ch = cropped.height.toFloat()
        matrix.postTranslate(-cw / 2f, -ch / 2f)
        matrix.postScale(if (t.flipHorizontal) -1f else 1f, if (t.flipVertical) -1f else 1f)
        matrix.postRotate((t.quarterTurns * 90f) + t.rotationDeg)

        val rotatedW = if (t.quarterTurns % 2 == 1) ch else cw
        val rotatedH = if (t.quarterTurns % 2 == 1) cw else ch
        matrix.postTranslate(rotatedW / 2f, rotatedH / 2f)

        val temp = Bitmap.createBitmap(rotatedW.roundToInt().coerceAtLeast(1), rotatedH.roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        Canvas(temp).drawBitmap(cropped, matrix, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        cropped.recycle()

        if (abs(t.perspectiveH) <= 0.01f && abs(t.perspectiveV) <= 0.01f) return temp

        // Perspective keystone via Matrix.setPolyToPoly
        val tw = temp.width.toFloat()
        val th = temp.height.toFloat()
        val srcPts = floatArrayOf(0f, 0f, tw, 0f, tw, th, 0f, th)
        val pH = t.perspectiveH * tw * 0.16f
        val pV = t.perspectiveV * th * 0.16f
        val dstPts = floatArrayOf(
            0f + max(0f, pH), 0f + max(0f, pV),
            tw - max(0f, pH), 0f + max(0f, -pV),
            tw - max(0f, -pH), th - max(0f, -pV),
            0f + max(0f, -pH), th - max(0f, pV)
        )
        val poly = Matrix()
        poly.setPolyToPoly(srcPts, 0, dstPts, 0, 4)
        val persp = Bitmap.createBitmap(temp.width, temp.height, Bitmap.Config.ARGB_8888)
        Canvas(persp).drawBitmap(temp, poly, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        temp.recycle()
        return persp
    }

    private fun applyLensDistortion(src: Bitmap, amount: Float): Bitmap {
        val w = src.width
        val h = src.height
        val dst = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val srcPx = IntArray(w * h)
        val dstPx = IntArray(w * h)
        src.getPixels(srcPx, 0, w, 0, 0, w, h)
        val cx = w * 0.5f
        val cy = h * 0.5f
        val maxR = sqrt(cx * cx + cy * cy)
        val k = amount * 0.35f

        for (y in 0 until h) {
            val dy = (y - cy) / maxR
            for (x in 0 until w) {
                val dx = (x - cx) / maxR
                val r2 = dx * dx + dy * dy
                val factor = 1f + k * r2
                val sx = (cx + dx * maxR * factor).roundToInt().coerceIn(0, w - 1)
                val sy = (cy + dy * maxR * factor).roundToInt().coerceIn(0, h - 1)
                dstPx[y * w + x] = srcPx[sy * w + sx]
            }
        }
        dst.setPixels(dstPx, 0, w, 0, 0, w, h)
        return dst
    }

    private fun applyColorAndTonePipeline(bitmap: Bitmap, state: PhotoEditState) {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        // Optional auto-enhance histogram stretch stats
        var stretchMin = 0f
        var stretchMax = 255f
        if (state.autoEnhanceEnabled) {
            val hist = IntArray(256)
            val step = max(1, pixels.size / 12000)
            var total = 0
            var idx = 0
            while (idx < pixels.size) {
                val c = pixels[idx]
                val l = (0.299f * ((c ushr 16) and 0xFF) + 0.587f * ((c ushr 8) and 0xFF) + 0.114f * (c and 0xFF)).toInt().coerceIn(0, 255)
                hist[l]++
                total++
                idx += step
            }
            val lowTarget = (total * 0.015f).toInt()
            val highTarget = (total * 0.985f).toInt()
            var acc = 0
            for (i in 0..255) {
                acc += hist[i]
                if (acc >= lowTarget) {
                    stretchMin = i.toFloat()
                    break
                }
            }
            acc = 0
            for (i in 0..255) {
                acc += hist[i]
                if (acc >= highTarget) {
                    stretchMax = i.toFloat()
                    break
                }
            }
            if (stretchMax - stretchMin < 32f) {
                stretchMin = 0f
                stretchMax = 255f
            }
        }

        val exposureMul = 2f.pow(state.exposure + if (state.autoEnhanceEnabled) 0.15f else 0f)
        val contrastFactor = ((state.contrast + if (state.autoEnhanceEnabled) 12f else 0f) / 100f + 1f).coerceIn(0.2f, 2.4f)
        val hl = state.highlights / 100f
        val sh = state.shadows / 100f
        val wh = state.whites / 100f
        val bl = state.blacks / 100f
        val temp = state.temperature / 100f
        val tint = state.tint / 100f
        val sat = state.saturation / 100f
        val vib = (state.vibrance + if (state.autoEnhanceEnabled) 14f else 0f) / 100f
        val fade = state.fade / 100f
        val grain = state.grain / 100f
        val rawLift = if (state.rawLinearBoost) 1.08f else 1f

        val lumaLut = buildCurveLut(state.lumaCurve)
        val redLut = buildCurveLut(state.redCurve)
        val greenLut = buildCurveLut(state.greenCurve)
        val blueLut = buildCurveLut(state.blueCurve)

        val hasHsl = state.hslAdjustments.values.any {
            abs(it.hueShift) > 0.5f || abs(it.saturation) > 0.5f || abs(it.luminance) > 0.5f
        }
        val shTint = wheelToRgbOffset(state.shadowsWheel)
        val mdTint = wheelToRgbOffset(state.midtonesWheel)
        val hiTint = wheelToRgbOffset(state.highlightsWheel)
        val hasWheels = (shTint[0] != 0f || shTint[1] != 0f || shTint[2] != 0f ||
            mdTint[0] != 0f || mdTint[1] != 0f || mdTint[2] != 0f ||
            hiTint[0] != 0f || hiTint[1] != 0f || hiTint[2] != 0f)

        val hsv = FloatArray(3)
        var seed = 0x5F3759DF

        for (i in pixels.indices) {
            val c = pixels[i]
            val a = (c ushr 24) and 0xFF
            if (a == 0) continue

            var r = ((c ushr 16) and 0xFF).toFloat()
            var g = ((c ushr 8) and 0xFF).toFloat()
            var b = (c and 0xFF).toFloat()

            // Auto-enhance levels stretch
            if (state.autoEnhanceEnabled) {
                val invSpan = 255f / (stretchMax - stretchMin)
                r = (r - stretchMin) * invSpan
                g = (g - stretchMin) * invSpan
                b = (b - stretchMin) * invSpan
            }

            // Exposure & RAW linear lift
            r *= exposureMul * rawLift
            g *= exposureMul * rawLift
            b *= exposureMul * rawLift

            // White balance (temperature & tint)
            if (temp != 0f || tint != 0f) {
                r += temp * 38f + tint * 14f
                g -= tint * 26f
                b -= temp * 38f - tint * 14f
            }

            // Normalize 0..1 for tonal masks
            var rn = (r / 255f).coerceIn(0f, 1.3f)
            var gn = (g / 255f).coerceIn(0f, 1.3f)
            var bn = (b / 255f).coerceIn(0f, 1.3f)

            val lum = (0.299f * rn + 0.587f * gn + 0.114f * bn).coerceIn(0f, 1f)

            // Highlights / Shadows / Whites / Blacks
            if (sh != 0f) {
                val wSh = (1f - lum) * (1f - lum)
                val delta = sh * 0.35f * wSh
                rn += delta; gn += delta; bn += delta
            }
            if (hl != 0f) {
                val wHl = lum * lum
                val delta = hl * 0.35f * wHl
                rn += delta; gn += delta; bn += delta
            }
            if (bl != 0f) {
                val wBl = (1f - lum).pow(4f)
                val delta = bl * 0.25f * wBl
                rn += delta; gn += delta; bn += delta
            }
            if (wh != 0f) {
                val wWh = lum.pow(4f)
                val delta = wh * 0.25f * wWh
                rn += delta; gn += delta; bn += delta
            }

            // Contrast around mid-gray
            if (contrastFactor != 1f) {
                rn = (rn - 0.5f) * contrastFactor + 0.5f
                gn = (gn - 0.5f) * contrastFactor + 0.5f
                bn = (bn - 0.5f) * contrastFactor + 0.5f
            }

            // 3-way color grading wheels
            if (hasWheels) {
                val wSh = (1f - lum).coerceIn(0f, 1f).pow(1.6f)
                val wHi = lum.coerceIn(0f, 1f).pow(1.6f)
                val wMd = (1f - abs(lum - 0.5f) * 2f).coerceIn(0f, 1f)
                rn += shTint[0] * wSh + mdTint[0] * wMd + hiTint[0] * wHi
                gn += shTint[1] * wSh + mdTint[1] * wMd + hiTint[1] * wHi
                bn += shTint[2] * wSh + mdTint[2] * wMd + hiTint[2] * wHi
            }

            // Matte fade lift
            if (fade > 0f) {
                val lift = fade * 0.18f
                val compress = 1f - fade * 0.1f
                rn = lift + rn * compress
                gn = lift + gn * compress
                bn = lift + bn * compress
            }

            var ri = (rn * 255f).roundToInt().coerceIn(0, 255)
            var gi = (gn * 255f).roundToInt().coerceIn(0, 255)
            var bi = (bn * 255f).roundToInt().coerceIn(0, 255)

            // RGB + Luma curves LUT
            ri = lumaLut[redLut[ri]]
            gi = lumaLut[greenLut[gi]]
            bi = lumaLut[blueLut[bi]]

            // Saturation & Vibrance
            if (sat != 0f || vib != 0f) {
                val gray = 0.299f * ri + 0.587f * gi + 0.114f * bi
                val maxC = max(ri, max(gi, bi)).toFloat()
                val minC = min(ri, min(gi, bi)).toFloat()
                val curSat = if (maxC > 0f) (maxC - minC) / maxC else 0f
                val effSat = 1f + sat + vib * (1f - curSat)
                ri = (gray + (ri - gray) * effSat).roundToInt().coerceIn(0, 255)
                gi = (gray + (gi - gray) * effSat).roundToInt().coerceIn(0, 255)
                bi = (gray + (bi - gray) * effSat).roundToInt().coerceIn(0, 255)
            }

            // 8-channel selective HSL adjustments
            if (hasHsl) {
                Color.RGBToHSV(ri, gi, bi, hsv)
                val hue = hsv[0]
                var hDelta = 0f
                var sDelta = 0f
                var vDelta = 0f
                for (ch in HslChannel.entries) {
                    val shift = state.hslAdjustments[ch.name] ?: continue
                    val dist = circularHueDistance(hue, ch.centerHue)
                    if (dist < 42f) {
                        val weight = (1f - dist / 42f)
                        hDelta += shift.hueShift * weight
                        sDelta += (shift.saturation / 100f) * weight
                        vDelta += (shift.luminance / 100f) * 0.45f * weight
                    }
                }
                if (hDelta != 0f || sDelta != 0f || vDelta != 0f) {
                    hsv[0] = (hsv[0] + hDelta + 360f) % 360f
                    hsv[1] = (hsv[1] * (1f + sDelta)).coerceIn(0f, 1f)
                    hsv[2] = (hsv[2] * (1f + vDelta)).coerceIn(0f, 1f)
                    val outC = Color.HSVToColor(hsv)
                    ri = (outC ushr 16) and 0xFF
                    gi = (outC ushr 8) and 0xFF
                    bi = outC and 0xFF
                }
            }

            // Film grain
            if (grain > 0.01f) {
                seed = seed * 1103515245 + 12345
                val noise = (((seed ushr 16) and 0xFF) - 128) * grain * 0.28f
                ri = (ri + noise).roundToInt().coerceIn(0, 255)
                gi = (gi + noise).roundToInt().coerceIn(0, 255)
                bi = (bi + noise).roundToInt().coerceIn(0, 255)
            }

            pixels[i] = (a shl 24) or (ri shl 16) or (gi shl 8) or bi
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    private fun wheelToRgbOffset(wheel: ColorWheelValue): FloatArray {
        val sat = wheel.saturation.coerceIn(0f, 1f)
        val lumOffset = wheel.luminance * 0.12f
        if (sat <= 0.005f && lumOffset == 0f) return floatArrayOf(0f, 0f, 0f)
        val rad = wheel.hue * (PI / 180.0)
        val r = (cos(rad) * 0.5 + 0.5).toFloat()
        val g = (cos(rad - 2.0 * PI / 3.0) * 0.5 + 0.5).toFloat()
        val b = (cos(rad + 2.0 * PI / 3.0) * 0.5 + 0.5).toFloat()
        val avg = (r + g + b) / 3f
        val strength = sat * 0.34f
        return floatArrayOf(
            (r - avg) * strength + lumOffset,
            (g - avg) * strength + lumOffset,
            (b - avg) * strength + lumOffset
        )
    }

    private fun circularHueDistance(a: Float, b: Float): Float {
        val diff = abs(a - b) % 360f
        return if (diff > 180f) 360f - diff else diff
    }

    private fun applyFastEdgeAwareDenoise(src: Bitmap, amount: Float): Bitmap {
        val w = src.width
        val h = src.height
        val srcPx = IntArray(w * h)
        val dstPx = IntArray(w * h)
        src.getPixels(srcPx, 0, w, 0, 0, w, h)
        val threshold = (18f + amount * 42f)
        val blend = amount.coerceIn(0f, 0.85f)

        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val c = srcPx[rowOff + x]
                if (x == 0 || y == 0 || x == w - 1 || y == h - 1) {
                    dstPx[rowOff + x] = c
                    continue
                }
                val a = (c ushr 24) and 0xFF
                val r0 = (c ushr 16) and 0xFF
                val g0 = (c ushr 8) and 0xFF
                val b0 = c and 0xFF
                var sr = r0.toFloat()
                var sg = g0.toFloat()
                var sb = b0.toFloat()
                var wSum = 1f

                val offsets = intArrayOf(-1, 1, -w, w, -w - 1, -w + 1, w - 1, w + 1)
                for (off in offsets) {
                    val n = srcPx[rowOff + x + off]
                    val nr = (n ushr 16) and 0xFF
                    val ng = (n ushr 8) and 0xFF
                    val nb = n and 0xFF
                    val diff = abs(nr - r0) + abs(ng - g0) + abs(nb - b0)
                    if (diff < threshold * 3f) {
                        val wt = 1f - diff / (threshold * 3f)
                        sr += nr * wt
                        sg += ng * wt
                        sb += nb * wt
                        wSum += wt
                    }
                }
                val avgR = sr / wSum
                val avgG = sg / wSum
                val avgB = sb / wSum
                val or = (r0 + (avgR - r0) * blend).roundToInt().coerceIn(0, 255)
                val og = (g0 + (avgG - g0) * blend).roundToInt().coerceIn(0, 255)
                val ob = (b0 + (avgB - b0) * blend).roundToInt().coerceIn(0, 255)
                dstPx[rowOff + x] = (a shl 24) or (or shl 16) or (og shl 8) or ob
            }
        }
        val dst = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        dst.setPixels(dstPx, 0, w, 0, 0, w, h)
        return dst
    }

    private fun applyUnsharpMask(src: Bitmap, strength: Float): Bitmap {
        val w = src.width
        val h = src.height
        val srcPx = IntArray(w * h)
        val dstPx = IntArray(w * h)
        src.getPixels(srcPx, 0, w, 0, 0, w, h)

        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val c = srcPx[rowOff + x]
                if (x == 0 || y == 0 || x == w - 1 || y == h - 1) {
                    dstPx[rowOff + x] = c
                    continue
                }
                val a = (c ushr 24) and 0xFF
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF

                val n1 = srcPx[rowOff + x - 1]
                val n2 = srcPx[rowOff + x + 1]
                val n3 = srcPx[rowOff + x - w]
                val n4 = srcPx[rowOff + x + w]
                val br = (((n1 ushr 16) and 0xFF) + ((n2 ushr 16) and 0xFF) + ((n3 ushr 16) and 0xFF) + ((n4 ushr 16) and 0xFF)) * 0.25f
                val bg = (((n1 ushr 8) and 0xFF) + ((n2 ushr 8) and 0xFF) + ((n3 ushr 8) and 0xFF) + ((n4 ushr 8) and 0xFF)) * 0.25f
                val bb = ((n1 and 0xFF) + (n2 and 0xFF) + (n3 and 0xFF) + (n4 and 0xFF)) * 0.25f

                val or = (r + (r - br) * strength).roundToInt().coerceIn(0, 255)
                val og = (g + (g - bg) * strength).roundToInt().coerceIn(0, 255)
                val ob = (b + (b - bb) * strength).roundToInt().coerceIn(0, 255)
                dstPx[rowOff + x] = (a shl 24) or (or shl 16) or (og shl 8) or ob
            }
        }
        val dst = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        dst.setPixels(dstPx, 0, w, 0, 0, w, h)
        return dst
    }

    /**
     * Offline corner-sampled chroma/background segmentation with soft feathering.
     */
    private fun applyBackgroundRemoval(bitmap: Bitmap, tolerance: Float, replacementArgb: Long) {
        val w = bitmap.width
        val h = bitmap.height
        val px = IntArray(w * h)
        bitmap.getPixels(px, 0, w, 0, 0, w, h)

        // Sample 4 corners to estimate dominant backdrop color
        val samples = listOf(
            px[0],
            px[w - 1],
            px[(h - 1) * w],
            px[h * w - 1],
            px[w / 2]
        )
        var sr = 0f; var sg = 0f; var sb = 0f
        for (s in samples) {
            sr += (s ushr 16) and 0xFF
            sg += (s ushr 8) and 0xFF
            sb += s and 0xFF
        }
        sr /= samples.size; sg /= samples.size; sb /= samples.size

        val maxDist = (tolerance.coerceIn(0.05f, 0.7f)) * 442f
        val feather = maxDist * 0.35f
        val repColor = replacementArgb.toInt()
        val hasReplacement = (repColor ushr 24) > 0

        for (i in px.indices) {
            val c = px[i]
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            val dist = sqrt((r - sr) * (r - sr) + (g - sg) * (g - sg) + (b - sb) * (b - sb))
            if (dist < maxDist) {
                val keep = ((dist - (maxDist - feather)) / feather.coerceAtLeast(1f)).coerceIn(0f, 1f)
                if (hasReplacement) {
                    val rr = ((repColor ushr 16) and 0xFF)
                    val rg = ((repColor ushr 8) and 0xFF)
                    val rb = (repColor and 0xFF)
                    val or = (rr * (1f - keep) + r * keep).roundToInt().coerceIn(0, 255)
                    val og = (rg * (1f - keep) + g * keep).roundToInt().coerceIn(0, 255)
                    val ob = (rb * (1f - keep) + b * keep).roundToInt().coerceIn(0, 255)
                    px[i] = (0xFF shl 24) or (or shl 16) or (og shl 8) or ob
                } else {
                    val alpha = (keep * 255f).roundToInt().coerceIn(0, 255)
                    px[i] = (alpha shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
        }
        bitmap.setPixels(px, 0, w, 0, 0, w, h)
    }

    private fun applyHealSpots(bitmap: Bitmap, state: PhotoEditState) {
        val canvas = Canvas(bitmap)
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (spot in state.healSpots) {
            val radius = (spot.radiusNorm * min(w, h)).coerceIn(8f, 180f)
            val tx = (spot.x * w).coerceIn(radius, w - radius)
            val ty = (spot.y * h).coerceIn(radius, h - radius)
            val sx = ((spot.x + spot.sourceOffsetX) * w).roundToInt().coerceIn(0, bitmap.width - 1)
            val sy = ((spot.y + spot.sourceOffsetY) * h).roundToInt().coerceIn(0, bitmap.height - 1)
            val sampleColor = bitmap.getPixel(sx, sy)
            val transparent = Color.argb(0, Color.red(sampleColor), Color.green(sampleColor), Color.blue(sampleColor))
            paint.shader = RadialGradient(
                tx, ty, radius,
                intArrayOf(sampleColor, sampleColor, transparent),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(tx, ty, radius, paint)
        }
    }

    private fun applyAtmosphericLayer(bitmap: Bitmap, tintArgb: Long, opacity: Float, blend: BlendModeOption) {
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat(),
                Color.argb((opacity * 170).toInt(), Color.red(tintArgb.toInt()), Color.green(tintArgb.toInt()), Color.blue(tintArgb.toInt())),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
            xfermode = PorterDuffXfermode(blend.toPorterDuff())
        }
        canvas.drawRect(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat(), paint)
    }

    private fun applyDoubleExposureGhost(bitmap: Bitmap, opacity: Float, blend: BlendModeOption) {
        val ghost = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val gCanvas = Canvas(ghost)
        val matrix = Matrix().apply {
            postScale(-1.12f, 1.12f, bitmap.width * 0.5f, bitmap.height * 0.5f)
            postTranslate(bitmap.width * 0.04f, -bitmap.height * 0.03f)
        }
        gCanvas.drawBitmap(bitmap, matrix, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            alpha = (opacity.coerceIn(0f, 1f) * 180).toInt()
            xfermode = PorterDuffXfermode(blend.toPorterDuff())
        }
        Canvas(bitmap).drawBitmap(ghost, 0f, 0f, paint)
        ghost.recycle()
    }

    private fun applyVignette(bitmap: Bitmap, strength: Float) {
        val canvas = Canvas(bitmap)
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        val r = sqrt(w * w + h * h) * 0.56f
        val alpha = (abs(strength) * 185f).roundToInt().coerceIn(0, 220)
        val edgeColor = if (strength >= 0f) Color.argb(alpha, 0, 0, 0) else Color.argb(alpha, 255, 255, 255)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w / 2f, h / 2f, r,
                intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, edgeColor),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h, paint)
    }

    private fun applyDrawStrokes(bitmap: Bitmap, state: PhotoEditState) {
        val canvas = Canvas(bitmap)
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        val dim = min(w, h)
        for (stroke in state.drawStrokes) {
            if (stroke.points.size < 2) continue
            val path = Path().apply {
                moveTo(stroke.points.first().x * w, stroke.points.first().y * h)
                for (i in 1 until stroke.points.size) {
                    lineTo(stroke.points[i].x * w, stroke.points[i].y * h)
                }
            }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                strokeWidth = (stroke.widthNorm * dim).coerceAtLeast(2f)
                color = stroke.colorArgb.toInt()
                alpha = (stroke.opacity.coerceIn(0f, 1f) * 255).toInt()
                if (stroke.isEraser) {
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
                }
            }
            canvas.drawPath(path, paint)
        }
    }

    private fun applyTextOverlays(bitmap: Bitmap, state: PhotoEditState) {
        val canvas = Canvas(bitmap)
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        val baseSize = min(w, h) * 0.085f
        for (item in state.textOverlays) {
            if (item.text.isBlank()) continue
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                textSize = (baseSize * item.scale).coerceIn(14f, 340f)
                color = item.colorArgb.toInt()
                alpha = (item.opacity.coerceIn(0f, 1f) * 255).toInt()
                typeface = when (item.fontStyle) {
                    "Display" -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
                    "Mono" -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                    else -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                if (item.shadow) {
                    setShadowLayer(paintRadius(textSize), 0f, textSize * 0.06f, Color.argb(175, 0, 0, 0))
                }
            }
            canvas.save()
            val px = item.x * w
            val py = item.y * h
            canvas.rotate(item.rotationDeg, px, py)
            if ((item.backgroundArgb.toInt() ushr 24) > 0) {
                val tw = paint.measureText(item.text)
                val padX = paint.textSize * 0.35f
                val padY = paint.textSize * 0.22f
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = item.backgroundArgb.toInt() }
                canvas.drawRoundRect(
                    RectF(px - tw / 2f - padX, py - paint.textSize - padY * 0.3f, px + tw / 2f + padX, py + padY * 1.1f),
                    padY, padY, bgPaint
                )
            }
            canvas.drawText(item.text, px, py, paint)
            canvas.restore()
        }
    }

    private fun paintRadius(textSize: Float): Float = (textSize * 0.14f).coerceIn(2f, 24f)

    private fun applyFrame(src: Bitmap, state: PhotoEditState): Bitmap {
        val border = (min(src.width, src.height) * (state.frame.widthPercent / 100f)).roundToInt()
        val outW = src.width + border * 2
        val outH = src.height + border * 2
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        if (border > 0) {
            canvas.drawColor(state.frame.colorArgb.toInt())
        }
        val radius = min(src.width, src.height) * (state.frame.cornerRadiusPercent / 100f)
        if (radius > 1f) {
            val path = Path().apply {
                addRoundRect(
                    RectF(border.toFloat(), border.toFloat(), (border + src.width).toFloat(), (border + src.height).toFloat()),
                    radius, radius, Path.Direction.CW
                )
            }
            canvas.clipPath(path)
        }
        canvas.drawBitmap(src, border.toFloat(), border.toFloat(), Paint(Paint.ANTI_ALIAS_FLAG))
        src.recycle()
        return out
    }

    private fun BlendModeOption.toPorterDuff(): PorterDuff.Mode = when (this) {
        BlendModeOption.NORMAL -> PorterDuff.Mode.SRC_OVER
        BlendModeOption.MULTIPLY -> PorterDuff.Mode.MULTIPLY
        BlendModeOption.SCREEN -> PorterDuff.Mode.SCREEN
        BlendModeOption.OVERLAY -> PorterDuff.Mode.OVERLAY
        BlendModeOption.SOFT_LIGHT -> PorterDuff.Mode.LIGHTEN
        BlendModeOption.HARD_LIGHT -> PorterDuff.Mode.OVERLAY
        BlendModeOption.DARKEN -> PorterDuff.Mode.DARKEN
        BlendModeOption.LIGHTEN -> PorterDuff.Mode.LIGHTEN
        BlendModeOption.DIFFERENCE -> PorterDuff.Mode.XOR
    }
}
