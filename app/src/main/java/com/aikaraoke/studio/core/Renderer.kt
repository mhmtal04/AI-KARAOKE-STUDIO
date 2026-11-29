package com.aikaraoke.studio.core

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.min

/**
 * Karaoke çizici: önizleme (Compose) ve video dışa aktarma AYNI kodu kullanır.
 * Yerleşim canvas oranına göre ayrı hesaplanır (dikey: h > w, yatay: w > h).
 * Sarı kutu kelimeyle birlikte hareket eder; harfler vokal zamanına göre soldan sağa siyaha döner.
 */
class KaraokeRenderer {
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowRect = RectF()

    private fun smooth(x: Float) = x * x * (3f - 2f * x)
    private fun gray(b: Float): Int {
        val g = (255f * (1f - b)).toInt().coerceIn(0, 255)
        return Color.rgb(g, g, g)
    }

    private fun wrap(ls: List<Int>, b0: Int, b1: Int, total: Int, widths: FloatArray, from: Int, space: Float, maxW: Float): List<List<Int>> {
        val rows = ArrayList<List<Int>>()
        for (k in b0 until b1) {
            val s = ls[k]
            val e = if (k + 1 < ls.size) ls[k + 1] else total
            var row = ArrayList<Int>()
            var rw = 0f
            for (i in s until e) {
                val wi = widths[i - from]
                if (row.isNotEmpty() && rw + space + wi > maxW) {
                    rows.add(row); row = ArrayList(); rw = 0f
                }
                rw += if (row.isEmpty()) wi else space + wi
                row.add(i)
            }
            if (row.isNotEmpty()) rows.add(row)
        }
        return rows
    }

    fun draw(c: Canvas, w: Int, h: Int, words: List<Word>, t: Long) {
        if (words.isEmpty()) return
        val vertical = h > w
        val lineStarts = ArrayList<Int>()
        words.forEachIndexed { i, wd -> if (i == 0 || wd.newLine) lineStarts.add(i) }

        var active = -1
        for (i in words.indices) if (words[i].startMs <= t) active = i
        val cur = if (active >= 0) active else 0
        val curLine = lineStarts.indexOfLast { it <= cur }.coerceAtLeast(0)
        val block = if (vertical) 2 else 3
        val b0 = (curLine / block) * block
        val b1 = min(b0 + block, lineStarts.size)
        val from = lineStarts[b0]
        val to = if (b1 < lineStarts.size) lineStarts[b1] else words.size

        val maxW = if (vertical) w * 0.84f else w * 0.78f
        val maxH = if (vertical) h * 0.55f else h * 0.5f
        var size = if (vertical) w * 0.078f else h * 0.088f
        var rows: List<List<Int>> = emptyList()
        var widths = FloatArray(0)
        var space = 0f
        val rowFactor = 1.55f
        for (attempt in 0 until 10) {
            tp.textSize = size
            space = tp.measureText(" ")
            widths = FloatArray(to - from) { tp.measureText(words[from + it].text) }
            rows = wrap(lineStarts, b0, b1, words.size, widths, from, space, maxW)
            if (rows.size * size * rowFactor <= maxH || attempt == 9) break
            size *= 0.9f
        }
        val rowH = size * rowFactor
        val fm = tp.fontMetrics
        val centerY = if (vertical) h * 0.5f else h * 0.42f
        val top = centerY - rows.size * rowH / 2f
        val px = FloatArray(to - from)
        val pb = FloatArray(to - from)
        rows.forEachIndexed { r, row ->
            val rw = row.sumOf { widths[it - from].toDouble() }.toFloat() + space * (row.size - 1)
            var x = (w - rw) / 2f
            val base = top + r * rowH + rowH / 2f - (fm.ascent + fm.descent) / 2f
            for (i in row) {
                px[i - from] = x; pb[i - from] = base
                x += widths[i - from] + space
            }
        }

        val padX = size * 0.2f
        val padY = size * 0.1f
        fun rectOf(i: Int, out: RectF) {
            val k = i - from
            out.set(px[k] - padX, pb[k] + fm.ascent - padY, px[k] + widths[k] + padX, pb[k] + fm.descent + padY)
        }

        var hlCur = 0f
        var hlPrev = 0f
        var alpha = 0f
        val r1 = RectF()
        if (active in from until to) {
            val aw = words[active]
            val p = smooth(((t - aw.startMs) / 140f).coerceIn(0f, 1f))
            rectOf(active, r1)
            if (active - 1 >= from) {
                val r0 = RectF()
                rectOf(active - 1, r0)
                r1.set(
                    r0.left + (r1.left - r0.left) * p, r0.top + (r1.top - r0.top) * p,
                    r0.right + (r1.right - r0.right) * p, r0.bottom + (r1.bottom - r0.bottom) * p
                )
                hlCur = p; hlPrev = 1f - p; alpha = 1f
            } else {
                hlCur = 1f; alpha = p
            }
            alpha *= 1f - ((t - aw.endMs - 250) / 250f).coerceIn(0f, 1f)
        }

        if (alpha > 0.01f) {
            fill.color = Color.argb((70 * alpha).toInt(), 255, 214, 10)
            glowRect.set(r1)
            glowRect.inset(-size * 0.08f, -size * 0.08f)
            c.drawRoundRect(glowRect, size * 0.4f, size * 0.4f, fill)
            fill.color = Color.argb((255 * alpha).toInt(), 255, 214, 10)
            c.drawRoundRect(r1, size * 0.32f, size * 0.32f, fill)
        }
        for (i in from until to) {
            val k = i - from
            val hw = (if (i == active) hlCur else if (i == active - 1) hlPrev else 0f) * alpha
            drawWord(c, words[i], px[k], pb[k], size, hw, t)
        }
    }

    private fun drawWord(c: Canvas, w: Word, x: Float, base: Float, size: Float, hw: Float, t: Long) {
        if (hw <= 0.001f) {
            tp.color = Color.argb(110, 0, 0, 0)
            c.drawText(w.text, x, base + size * 0.05f, tp)
            tp.color = Color.WHITE
            c.drawText(w.text, x, base, tp)
            return
        }
        val starts = Timing.charStarts(w)
        for (k in w.text.indices) {
            val prog = smooth(((t - starts[k]) / 90f).coerceIn(0f, 1f))
            val b = prog * hw
            val cx = x + tp.measureText(w.text, 0, k)
            if (b < 0.3f) {
                tp.color = Color.argb(110, 0, 0, 0)
                c.drawText(w.text, k, k + 1, cx, base + size * 0.05f, tp)
            }
            tp.color = gray(b)
            c.drawText(w.text, k, k + 1, cx, base, tp)
        }
    }
}
