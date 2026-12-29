package com.tagaddod.fleet.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import java.util.Locale

/**
 * تسوية العهدة share image: 900px wide, height computed as the web computes it, with the paper
 * form look (numbered rows, minimum 20, green for a filled row).
 */
object SettlementImage {

    const val WIDTH = 900

    data class Line(val name: String, val amount: Double)

    fun render(
        ctx: Context,
        dateIso: String,
        repName: String,
        receivedToday: Double,
        priorBalance: Double,
        lines: List<Line>,
        gratuities: List<Line>
    ): Bitmap {
        val cairo = Typeface.create("sans-serif", Typeface.BOLD)
        val cairoBlack = Typeface.create("sans-serif-black", Typeface.BOLD)
        val mono = Typeface.create("monospace", Typeface.BOLD)

        val dataRows = (lines + gratuities).size
        val rows = maxOf(20, dataRows)
        val height = 160 + 46 + rows * 36 + 14 + 5 * 42 + 54

        val bmp = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        // dark green night backdrop with a soft sheen
        val backdrop = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, WIDTH.toFloat(), height.toFloat(), Color.parseColor("#0b1f18"), Color.parseColor("#071410"), Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), height.toFloat(), backdrop)
        val sheen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, WIDTH.toFloat(), 260f, Color.parseColor("#1FFFFFFF"), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), 260f, sheen)

        // white sheet with padding 18
        val pad = 18f
        val sheet = RectF(pad, pad, WIDTH - pad, height - pad)
        canvas.drawRoundRect(sheet, 28f, 28f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })

        fun text(value: String, size: Float, color: Int, x: Float, y: Float, type: Typeface, align: Paint.Align) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                textSize = size
                typeface = type
                textAlign = align
            }
            canvas.drawText(value, x, y, p)
        }

        // TAGADDOD title
        text("TAGADDOD", 38f, Color.parseColor("#e11d21"), WIDTH / 2f, pad + 40f, cairoBlack, Paint.Align.CENTER)

        // date box
        val dateBox = RectF(pad + 18f, pad + 62f, WIDTH - pad - 18f, pad + 62f + 44f)
        canvas.drawRect(dateBox, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        })
        canvas.drawRect(dateBox, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
        })
        text(
            "بيان مصروفات يوم ${dmy(dateIso)}",
            22f, Color.BLACK, dateBox.right - 10f, dateBox.centerY() + 8f, cairo, Paint.Align.RIGHT
        )

        // rep box
        val repBox = RectF(pad + 18f, dateBox.bottom + 4f, WIDTH - pad - 18f, dateBox.bottom + 4f + 40f)
        canvas.drawRect(repBox, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        })
        canvas.drawRect(repBox, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
        })
        text("اسم المندوب : $repName", 20f, Color.BLACK, repBox.centerX(), repBox.centerY() + 7f, cairo, Paint.Align.CENTER)

        // table
        val tableTop = repBox.bottom + 6f
        val numberWidth = 64f
        val amountWidth = 220f
        val tableLeft = pad + 18f
        val tableRight = WIDTH - pad - 18f
        val nameLeft = tableRight - amountWidth - (tableRight - tableLeft - numberWidth - amountWidth)
        val headerHeight = 34f
        val header = RectF(tableLeft, tableTop, tableRight, tableTop + headerHeight)
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(tableLeft, tableTop, tableLeft, tableTop + headerHeight, Color.parseColor("#E7EAEF"), Color.parseColor("#C6CCD6"), Shader.TileMode.CLAMP)
        }
        canvas.drawRect(header, headerPaint)
        canvas.drawRect(header, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
        })
        text("م", 18f, Color.BLACK, tableRight - numberWidth / 2f, header.centerY() + 6f, cairo, Paint.Align.CENTER)
        text("بيان", 18f, Color.BLACK, nameLeft + (tableRight - amountWidth - nameLeft) / 2f, header.centerY() + 6f, cairo, Paint.Align.CENTER)
        text("المبلغ", 18f, Color.BLACK, tableRight - amountWidth - amountWidth / 2f, header.centerY() + 6f, cairo, Paint.Align.CENTER)

        var y = header.bottom
        val rowHeight = 36f
        for (i in 0 until rows) {
            val rowRect = RectF(tableLeft, y, tableRight, y + rowHeight)
            val line: Line? = (lines + gratuities).getOrNull(i)
            if (line != null) {
                val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(tableLeft, y, tableRight, y + rowHeight, Color.parseColor("#C6EBD3"), Color.parseColor("#A9DCBB"), Shader.TileMode.CLAMP)
                }
                canvas.drawRect(rowRect, fill)
            } else {
                canvas.drawRect(rowRect, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
            }
            canvas.drawRect(rowRect, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                style = Paint.Style.STROKE
                strokeWidth = 1.5f
            })
            // vertical separators
            canvas.drawLine(tableRight - numberWidth, y, tableRight - numberWidth, y + rowHeight, Paint().apply { color = Color.BLACK; strokeWidth = 1.5f })
            canvas.drawLine(tableRight - amountWidth - numberWidth, y, tableRight - amountWidth - numberWidth, y + rowHeight, Paint().apply { color = Color.BLACK; strokeWidth = 1.5f })

            text("${i + 1}", 16f, Color.BLACK, tableRight - numberWidth / 2f, y + rowHeight - 11f, cairo, Paint.Align.CENTER)
            if (line != null) {
                val italic = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.BLACK
                    textSize = 17f
                    typeface = Typeface.create(cairo, Typeface.ITALIC)
                    textAlign = Paint.Align.RIGHT
                }
                canvas.drawText(line.name, tableRight - numberWidth - 8f, y + rowHeight - 11f, italic)
                text(fmt(line.amount), 17f, Color.BLACK, tableRight - amountWidth - numberWidth - 8f, y + rowHeight - 11f, mono, Paint.Align.RIGHT)
            }
            y += rowHeight
        }

        // summary rows
        y += 14f
        val spent = (lines + gratuities).sumOf { it.amount }
        val totalCash = receivedToday + priorBalance
        val remaining = totalCash - spent
        val summary = listOf(
            "المبلغ المستلم اليوم" to receivedToday,
            "المبلغ المتبقي من رحلات سابقة" to priorBalance,
            "إجمالي رصيد العهدة" to totalCash,
            "اجمالي المصروفات" to spent,
            "الرصيد المتبقي" to remaining
        )
        summary.forEach { (label, value) ->
            val box = RectF(tableLeft, y, tableRight, y + 36f)
            canvas.drawRoundRect(box, 8f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F4F6F8") })
            text(label, 18f, Color.BLACK, tableRight - 12f, y + 24f, cairo, Paint.Align.RIGHT)
            text(fmt(value) + " جنيه", 18f, Color.parseColor("#0b3b2b"), tableLeft + 12f, y + 24f, mono, Paint.Align.LEFT)
            y += 42f
        }

        text("Built By Ali Ragab", 16f, Color.parseColor("#6b7280"), WIDTH / 2f, height - pad - 18f, cairo, Paint.Align.CENTER)
        return bmp
    }

    private fun dmy(iso: String): String {
        val parts = iso.split("-")
        return if (parts.size == 3) "${parts[2]}/${parts[1]}/${parts[0]}" else iso
    }

    private fun fmt(value: Double): String {
        val rounded = Math.round(value * 100.0) / 100.0
        return if (rounded == Math.floor(rounded)) rounded.toLong().toString() else String.format(Locale.US, "%.2f", rounded)
    }
}
