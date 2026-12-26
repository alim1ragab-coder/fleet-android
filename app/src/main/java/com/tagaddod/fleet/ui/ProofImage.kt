package com.tagaddod.fleet.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

/**
 * Invoice photos, prepared the way the web prepares them before upload: the longest edge is
 * capped at 1280, the JPEG starts at quality 0.72 and steps down until the data URL fits in
 * 600,000 characters — the same ceiling the web app uses.
 */
object ProofImage {

    private const val MAX_EDGE = 1280
    private const val MAX_DATA_URL = 600_000
    private const val START_QUALITY = 72
    private const val FLOOR_QUALITY = 42

    fun folder(context: Context): File = File(context.cacheDir, "invoices").apply { mkdirs() }

    fun newFile(context: Context): File =
        File(folder(context), "invoice-" + System.currentTimeMillis() + ".jpg")

    fun prepare(context: Context, uri: Uri): File {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= MAX_EDGE && bounds.outHeight / (sample * 2) >= MAX_EDGE) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: throw IllegalStateException("تعذر قراءة الصورة.")
        val scaled = scaleTo(decoded)
        val file = newFile(context)
        FileOutputStream(file).use { it.write(compressToLimit(scaled)) }
        if (scaled !== decoded) decoded.recycle()
        return file
    }

    private fun scaleTo(source: Bitmap): Bitmap {
        val longest = maxOf(source.width, source.height)
        if (longest <= MAX_EDGE) return source
        val ratio = MAX_EDGE.toFloat() / longest
        val width = (source.width * ratio).toInt().coerceAtLeast(1)
        val height = (source.height * ratio).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(scaled)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(source, null, Rect(0, 0, width, height), null)
        return scaled
    }

    private fun compressToLimit(bitmap: Bitmap): ByteArray {
        var quality = START_QUALITY
        var bytes = compress(bitmap, quality)
        while (base64Length(bytes) > MAX_DATA_URL && quality > FLOOR_QUALITY) {
            quality -= 8
            bytes = compress(bitmap, quality)
        }
        return bytes
    }

    private fun compress(bitmap: Bitmap, quality: Int): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        return out.toByteArray()
    }

    private fun base64Length(bytes: ByteArray): Int =
        (bytes.size + 2) / 3 * 4 + "data:image/jpeg;base64,".length

    /** The data URL the Apps Script expects, built from the compressed file on the phone. */
    fun dataUrl(file: File): String =
        "data:image/jpeg;base64," + Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
}
