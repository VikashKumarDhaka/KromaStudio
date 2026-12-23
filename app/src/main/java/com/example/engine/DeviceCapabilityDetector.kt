package com.example.engine

import android.app.ActivityManager
import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Environment
import android.os.StatFs
import com.example.model.DeviceCapabilities

/**
 * Queries real Android hardware codec capabilities, storage headroom, and RAM
 * so export presets reflect what the user's device actually supports.
 */
object DeviceCapabilityDetector {

    fun detect(context: Context): DeviceCapabilities {
        val videoEncoders = mutableSetOf<String>()
        val audioEncoders = mutableSetOf<String>()
        var maxW = 1920
        var maxH = 1080
        var supportsHevc = false
        var supportsAv1 = false
        var supportsHdr = false

        try {
            val codecList = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            for (info in codecList.codecInfos) {
                if (!info.isEncoder) continue
                for (type in info.supportedTypes) {
                    val lower = type.lowercase()
                    if (lower.startsWith("video/")) {
                        videoEncoders.add(type)
                        if (lower.contains("hevc")) supportsHevc = true
                        if (lower.contains("av01")) supportsAv1 = true
                        try {
                            val caps = info.getCapabilitiesForType(type)
                            val vc = caps.videoCapabilities
                            if (vc != null) {
                                val w = vc.supportedWidths.upper
                                val h = vc.supportedHeights.upper
                                if (w * h > maxW * maxH) {
                                    maxW = w
                                    maxH = h
                                }
                            }
                            if (lower.contains("hevc") && caps.profileLevels.any {
                                    it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10 ||
                                        it.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10
                                }
                            ) {
                                supportsHdr = true
                            }
                        } catch (_: Throwable) {
                            // Some vendor codecs throw on capability lookup; skip gracefully
                        }
                    } else if (lower.startsWith("audio/")) {
                        audioEncoders.add(type)
                    }
                }
            }
        } catch (_: Throwable) {
            // Safe fallback defaults when running under Robolectric / restricted sandboxes
            videoEncoders.add("video/avc")
            audioEncoders.add("audio/mp4a-latm")
        }

        val (availBytes, totalBytes) = try {
            val stat = StatFs(Environment.getDataDirectory().path)
            stat.availableBytes to stat.totalBytes
        } catch (_: Throwable) {
            0L to 0L
        }

        val ramMb = try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(memInfo)
            (memInfo.totalMem / (1024L * 1024L))
        } catch (_: Throwable) {
            0L
        }

        return DeviceCapabilities(
            maxVideoWidth = maxW,
            maxVideoHeight = maxH,
            supportedVideoCodecs = videoEncoders.sorted(),
            supportedAudioEncoders = audioEncoders.sorted(),
            supportsHevcEncode = supportsHevc,
            supportsAv1Encode = supportsAv1,
            supports8kEncode = maxW >= 7680 && maxH >= 4320,
            supports4kEncode = maxW >= 3840 && maxH >= 2160,
            supportsHdr = supportsHdr,
            availableStorageBytes = availBytes,
            totalStorageBytes = totalBytes,
            deviceRamMb = ramMb
        )
    }
}
