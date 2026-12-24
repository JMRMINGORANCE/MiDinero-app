package com.midinero.control.ui

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.util.zip.CRC32
import java.util.zip.DeflaterOutputStream

/** Carpeta de las capturas: el CI la sube a la rama «screenshots». */
internal val screenshotDir = File("build/screenshots").apply { mkdirs() }

internal fun Bitmap.savePng(name: String) {
    val pixels = IntArray(width * height)
    getPixels(pixels, 0, width, 0, 0, width, height)
    File(screenshotDir, "$name.png").writeBytes(png(width, height, pixels))
}

/** PNG mínimo (RGB de 8 bits) a partir de píxeles ARGB. */
private fun png(width: Int, height: Int, argb: IntArray): ByteArray {
    val raw = ByteArrayOutputStream()
    DeflaterOutputStream(raw).use { z ->
        val row = ByteArray(1 + width * 3)
        for (y in 0 until height) {
            row[0] = 0
            for (x in 0 until width) {
                val c = argb[y * width + x]
                row[1 + x * 3] = (c shr 16).toByte()
                row[2 + x * 3] = (c shr 8).toByte()
                row[3 + x * 3] = c.toByte()
            }
            z.write(row)
        }
    }
    val out = ByteArrayOutputStream()
    val data = DataOutputStream(out)
    data.write(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10))
    fun chunk(type: String, body: ByteArray) {
        data.writeInt(body.size)
        val typeBytes = type.toByteArray(Charsets.US_ASCII)
        data.write(typeBytes)
        data.write(body)
        val crc = CRC32().apply { update(typeBytes); update(body) }
        data.writeInt(crc.value.toInt())
    }
    val header = ByteArrayOutputStream().also { h ->
        DataOutputStream(h).apply { writeInt(width); writeInt(height); write(byteArrayOf(8, 2, 0, 0, 0)) }
    }.toByteArray()
    chunk("IHDR", header)
    chunk("IDAT", raw.toByteArray())
    chunk("IEND", ByteArray(0))
    return out.toByteArray()
}
