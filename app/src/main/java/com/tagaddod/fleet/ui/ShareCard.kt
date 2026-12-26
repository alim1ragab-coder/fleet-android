package com.tagaddod.fleet.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * The share card for one analysis: the same numbers the supervisor sees, drawn as an image
 * so it can go to the WhatsApp group. Nothing is uploaded; the file lives in the cache.
 */
object ShareCard {

    fun share(
        context: Context,
        clientName: String,
        vehicleType: String,
        date: String,
        waterPct: Double,
        sedimentPct: Double,
        acidPct: Double,
        deduction: Int
    ) {
        val bitmap = render(context, clientName, vehicleType, date, waterPct, sedimentPct, acidPct, deduction)
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val file = File(dir, "analysis-" + System.currentTimeMillis() + ".png")
        FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }

        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, "تحليل عينة زيت — $clientName")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "مشاركة التحليل"))
    }

    private fun render(
        context: Context,
        clientName: String,
        vehicleType: String,
        date: String,
        waterPct: Double,
        sedimentPct: Double,
        acidPct: Double,
        deduction: Int
    ): Bitmap {
        val width = 1080
        val height = 1350
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.parseColor("#FBF8F4"))

        val wine = Color.parseColor("#6B102E")
        val deep = Color.parseColor("#3A112D")
        val ink = Color.parseColor("#1E171A")
        val muted = Color.parseColor("#4A433E")

        // Header band
        canvas.drawRect(0f, 0f, width.toFloat(), 230f, fill(deep))
        draw(canvas, "TAGADDOD · DELTA FLEET", 56f, 92f, 34f, Color.parseColor("#FFC233"), true)
        draw(canvas, "تحليل عينة زيت", 56f, 165f, 62f, Color.WHITE, true)

        // Client block
        draw(canvas, clientName.ifBlank { "عميل بدون اسم" }, 56f, 320f, 54f, wine, true)
        draw(canvas, vehicleType.ifBlank { "بدون نوع عربية" }, 56f, 385f, 34f, muted, false)
        draw(canvas, date, 56f, 435f, 30f, muted, false)

        // Result card
        val card = RectF(48f, 490f, width - 48f, 1120f)
        canvas.drawRoundRect(card, 40f, 40f, fill(Color.WHITE))
        canvas.drawRoundRect(card, 40f, 40f, stroke(Color.parseColor("#E2D8CD"), 3f))

        val rows = listOf(
            "نسبة المياه" to pct(waterPct),
            "نسبة الرواسب" to pct(sedimentPct),
            "نسبة الأحماض" to pct(acidPct)
        )
        var y = 600f
        for ((label, value) in rows) {
            draw(canvas, label, width - 96f, y, 40f, muted, false, Paint.Align.RIGHT)
            draw(canvas, value, 96f, y, 46f, ink, true, Paint.Align.LEFT)
            canvas.drawRect(96f, y + 34f, width - 96f, y + 37f, fill(Color.parseColor("#EFE6E1")))
            y += 120f
        }

        draw(canvas, "الخصم للطن", width - 96f, y + 40f, 40f, muted, false, Paint.Align.RIGHT)
        draw(canvas, "$deduction ج.م", 96f, y + 46f, 64f, wine, true, Paint.Align.LEFT)

        draw(canvas, "مشغلي الحركة — TAGADDOD", width / 2f, 1250f, 32f, muted, false, Paint.Align.CENTER)
        return bitmap
    }

    private fun pct(value: Double): String = String.format(Locale.US, "%.2f%%", value)

    private fun fill(color: Int): Paint = Paint().apply {
        this.color = color
        style = Paint.Style.FILL
        isAntiAlias = true
    }

    private fun stroke(color: Int, width: Float): Paint = Paint().apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeWidth = width
        isAntiAlias = true
    }

    private fun draw(
        canvas: Canvas,
        text: String,
        x: Float,
        y: Float,
        size: Float,
        color: Int,
        bold: Boolean,
        align: Paint.Align = Paint.Align.RIGHT
    ) {
        val paint = Paint().apply {
            this.color = color
            textSize = size
            isAntiAlias = true
            textAlign = align
            typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }
        canvas.drawText(text, x, y, paint)
    }
}
