package com.example.engine

import android.graphics.Bitmap
import java.io.OutputStream
import kotlin.math.abs

/**
 * Pure Kotlin Animated GIF89a encoder with a crisp 256-color RGB332-derived palette
 * (zero external native dependencies, 100% offline-first).
 */
class SimpleGifEncoder(private val output: OutputStream) {
    private var width = 0
    private var height = 0
    private var started = false
    private val palette = buildUniformPalette()

    fun start(w: Int, h: Int, loopForever: Boolean = true) {
        width = w
        height = h
        started = true
        // Header GIF89a
        output.write("GIF89a".toByteArray(Charsets.US_ASCII))
        writeShort(w)
        writeShort(h)
        // Global Color Table Flag (1), Color Res (7), Sort (0), Size (7 -> 256 entries)
        output.write(0xF7)
        output.write(0) // Background color index
        output.write(0) // Pixel aspect ratio
        output.write(palette)

        if (loopForever) {
            output.write(byteArrayOf(0x21, 0xFF.toByte(), 0x0B))
            output.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
            output.write(byteArrayOf(0x03, 0x01, 0x00, 0x00, 0x00))
        }
    }

    fun addFrame(bitmap: Bitmap, delayMs: Int = 100) {
        check(started) { "Call start() before addFrame()" }
        val scaled = if (bitmap.width != width || bitmap.height != height) {
            Bitmap.createScaledBitmap(bitmap, width, height, true)
        } else bitmap

        // Graphic Control Extension
        val delayCs = (delayMs / 10).coerceIn(2, 65535)
        output.write(byteArrayOf(0x21, 0xF9.toByte(), 0x04, 0x04))
        writeShort(delayCs)
        output.write(0) // Transparent index
        output.write(0) // Block terminator

        // Image Descriptor
        output.write(0x2C)
        writeShort(0)
        writeShort(0)
        writeShort(width)
        writeShort(height)
        output.write(0) // Use Global Color Table

        // Quantize pixels to 3-3-2 palette indices
        val pixels = IntArray(width * height)
        scaled.getPixels(pixels, 0, width, 0, 0, width, height)
        if (scaled !== bitmap) scaled.recycle()

        val indices = ByteArray(pixels.size) { i ->
            val c = pixels[i]
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            val ri = (r shr 5) and 0x07
            val gi = (g shr 5) and 0x07
            val bi = (b shr 6) and 0x03
            ((ri shl 5) or (gi shl 2) or bi).toByte()
        }

        // Write uncompressed LZW blocks (valid GIF89a with clear codes)
        writeUncompressedLzw(indices, minCodeSize = 8)
    }

    fun finish() {
        if (started) {
            output.write(0x3B) // GIF Trailer
            output.flush()
            started = false
        }
    }

    private fun writeShort(value: Int) {
        output.write(value and 0xFF)
        output.write((value ushr 8) and 0xFF)
    }

    private fun writeUncompressedLzw(data: ByteArray, minCodeSize: Int) {
        output.write(minCodeSize)
        val clearCode = 1 shl minCodeSize
        val eofCode = clearCode + 1
        val bitBuf = BitWriter(output)
        val codeSize = minCodeSize + 1 // 9-bit codes

        bitBuf.writeBits(clearCode, codeSize)
        var run = 0
        for (b in data) {
            bitBuf.writeBits(b.toInt() and 0xFF, codeSize)
            run++
            // Periodically emit clear code so decoder table never overflows (max 512 entries with 9-bit codes)
            if (run >= 250) {
                bitBuf.writeBits(clearCode, codeSize)
                run = 0
            }
        }
        bitBuf.writeBits(eofCode, codeSize)
        bitBuf.finish()
        output.write(0) // Block terminator
    }

    private fun buildUniformPalette(): ByteArray {
        val bytes = ByteArray(256 * 3)
        for (i in 0 until 256) {
            val r = ((i ushr 5) and 0x07) * 255 / 7
            val g = ((i ushr 2) and 0x07) * 255 / 7
            val b = (i and 0x03) * 255 / 3
            bytes[i * 3] = r.toByte()
            bytes[i * 3 + 1] = g.toByte()
            bytes[i * 3 + 2] = b.toByte()
        }
        return bytes
    }

    private class BitWriter(private val out: OutputStream) {
        private var acc = 0
        private var bitCount = 0
        private val block = ByteArray(255)
        private var blockLen = 0

        fun writeBits(value: Int, bits: Int) {
            acc = acc or (value shl bitCount)
            bitCount += bits
            while (bitCount >= 8) {
                emitByte(acc and 0xFF)
                acc = acc ushr 8
                bitCount -= 8
            }
        }

        fun finish() {
            if (bitCount > 0) {
                emitByte(acc and 0xFF)
            }
            if (blockLen > 0) {
                out.write(blockLen)
                out.write(block, 0, blockLen)
                blockLen = 0
            }
        }

        private fun emitByte(b: Int) {
            block[blockLen++] = b.toByte()
            if (blockLen == 255) {
                out.write(255)
                out.write(block, 0, 255)
                blockLen = 0
            }
        }
    }
}
