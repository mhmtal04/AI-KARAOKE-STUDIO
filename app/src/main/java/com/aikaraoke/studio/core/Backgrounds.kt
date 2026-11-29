package com.aikaraoke.studio.core

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Arka planlar canvas boyutuna göre çizilir (dikey/yatay için ayrı uyarlanır, siyah boşluk kalmaz). */
class BackgroundPainter {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    companion object {
        val names = listOf("Galaksi", "Mor neon", "Dağ ve göl", "Gün batımı", "Yağmurlu şehir", "Minimal siyah", "Kendi fotoğrafım", "Kendi videom")
    }

    private fun a(v: Long) = v.toInt()

    private fun vgrad(c: Canvas, w: Float, top: Float, bottom: Float, colors: IntArray) {
        p.shader = LinearGradient(0f, top, 0f, bottom, colors, null, Shader.TileMode.CLAMP)
        c.drawRect(0f, top, w, bottom, p)
        p.shader = null
    }

    private fun glow(c: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        p.shader = RadialGradient(cx, cy, r, color, color and 0x00FFFFFF, Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r, p)
        p.shader = null
    }

    fun draw(c: Canvas, w: Int, h: Int, index: Int, img: Bitmap?, t: Long, dim: Float) {
        val W = w.toFloat()
        val H = h.toFloat()
        val s = min(W, H) / 1080f
        p.style = Paint.Style.FILL
        when (index) {
            0 -> galaxy(c, W, H, s, t)
            1 -> neon(c, W, H, t)
            2 -> mountains(c, W, H, s, false)
            3 -> mountains(c, W, H, s, true)
            4 -> city(c, W, H, s, t)
            6, 7 -> if (img != null) cover(c, W, H, img) else c.drawColor(Color.BLACK)
            else -> c.drawColor(Color.BLACK)
        }
        val d = (dim.coerceIn(0f, 0.9f) * 255).toInt()
        if (d > 0) c.drawColor(Color.argb(d, 0, 0, 0))
    }

    private fun cover(c: Canvas, W: Float, H: Float, img: Bitmap) {
        val sc = max(W / img.width, H / img.height)
        val dw = img.width * sc
        val dh = img.height * sc
        val r = RectF((W - dw) / 2f, (H - dh) / 2f, (W + dw) / 2f, (H + dh) / 2f)
        c.drawBitmap(img, null, r, p)
    }

    private fun galaxy(c: Canvas, W: Float, H: Float, s: Float, t: Long) {
        vgrad(c, W, 0f, H, intArrayOf(a(0xFF05010F), a(0xFF160636), a(0xFF3B1170)))
        glow(c, W * 0.3f, H * 0.3f, max(W, H) * 0.6f, a(0x553B1FAA))
        glow(c, W * 0.8f, H * 0.7f, max(W, H) * 0.5f, a(0x44A020F0))
        val r = Random(7)
        repeat(160) { i ->
            val x = r.nextFloat() * W
            val y = r.nextFloat() * H
            val rad = (1f + r.nextFloat() * 2.2f) * max(s, 0.6f)
            p.color = Color.argb((140 + 115 * sin(t / 700.0 + i)).toInt().coerceIn(0, 255), 255, 255, 255)
            c.drawCircle(x, y, rad, p)
        }
    }

    private fun neon(c: Canvas, W: Float, H: Float, t: Long) {
        vgrad(c, W, 0f, H, intArrayOf(a(0xFF08020F), a(0xFF16043A), a(0xFF08020F)))
        val cols = intArrayOf(a(0x99A020F0), a(0x992D6BFF), a(0x99E040FF), a(0x996A2CFF))
        for (k in 0 until 4) {
            val cx = W * (0.15f + 0.23f * k + 0.05f * sin(t / 1500.0 + k).toFloat())
            val cy = H * (0.3f + 0.4f * ((k % 2).toFloat()) + 0.06f * cos(t / 1800.0 + k).toFloat())
            glow(c, cx, cy, max(W, H) * 0.35f, cols[k])
        }
    }

    private fun mountains(c: Canvas, W: Float, H: Float, s: Float, sunset: Boolean) {
        val hz = H * 0.64f
        if (sunset) {
            vgrad(c, W, 0f, hz, intArrayOf(a(0xFF2A0A4A), a(0xFFD6336C), a(0xFFFF9E40)))
            glow(c, W * 0.5f, hz, min(W, H) * 0.45f, a(0xAAFFC060))
            p.color = a(0xFFFFE6A0)
            c.drawCircle(W * 0.5f, hz - 40f * s, min(W, H) * 0.1f, p)
        } else {
            vgrad(c, W, 0f, hz, intArrayOf(a(0xFF0B0620), a(0xFF3A1070), a(0xFFB04BD0)))
            glow(c, W * 0.8f, H * 0.13f, min(W, H) * 0.18f, a(0xCCE8D8FF))
            p.color = a(0xFFEADFFF)
            c.drawCircle(W * 0.8f, H * 0.13f, min(W, H) * 0.06f, p)
            val r = Random(11)
            p.color = a(0xCCFFFFFF)
            repeat(60) { c.drawCircle(r.nextFloat() * W, r.nextFloat() * hz * 0.6f, 1.5f * max(s, 0.6f), p) }
        }
        val layers = arrayOf(
            floatArrayOf(0.10f, 0.26f, 0.16f, 0.34f, 0.12f, 0.30f, 0.20f, 0.14f, 0.24f),
            floatArrayOf(0.05f, 0.14f, 0.08f, 0.18f, 0.10f, 0.16f, 0.07f, 0.15f, 0.06f)
        )
        val cols = if (sunset) intArrayOf(a(0xFF5A1A55), a(0xFF2A0A33)) else intArrayOf(a(0xFF3A1A6E), a(0xFF140828))
        for (l in 0..1) {
            path.reset()
            path.moveTo(0f, hz)
            val pts = layers[l]
            for (i in pts.indices) path.lineTo(W * i / (pts.size - 1), hz - H * pts[i])
            path.lineTo(W, hz)
            path.close()
            p.color = cols[l]
            c.drawPath(path, p)
        }
        vgrad(c, W, hz, H, if (sunset) intArrayOf(a(0xFF3A1250), a(0xFF0A0314)) else intArrayOf(a(0xFF1A0B3A), a(0xFF07030F)))
        p.color = if (sunset) a(0x55FFB060) else a(0x55C070FF)
        for (i in 0 until 8) c.drawRect(W * 0.2f + i * 7f * s, hz + 12f * s + i * 26f * s, W * 0.8f - i * 7f * s, hz + 16f * s + i * 26f * s, p)
    }

    private fun city(c: Canvas, W: Float, H: Float, s: Float, t: Long) {
        vgrad(c, W, 0f, H, intArrayOf(a(0xFF050A14), a(0xFF0F2038), a(0xFF1A3350)))
        val r = Random(3)
        var x = 0f
        while (x < W) {
            val bw = W * (0.06f + r.nextFloat() * 0.07f)
            val bh = H * (0.2f + r.nextFloat() * 0.3f)
            p.color = a(0xFF0A1424)
            c.drawRect(x, H - bh, x + bw, H, p)
            var wy = H - bh + 18f * s
            while (wy < H - 20f * s) {
                var wx = x + 10f * s
                while (wx < x + bw - 14f * s) {
                    if (r.nextFloat() < 0.35f) {
                        p.color = a(0x88FFD890)
                        c.drawRect(wx, wy, wx + 8f * s, wy + 12f * s, p)
                    }
                    wx += 22f * s
                }
                wy += 30f * s
            }
            x += bw + 4f * s
        }
        val rr = Random(5)
        p.strokeWidth = 2f * max(s, 0.6f)
        p.color = a(0x66CFE3FF)
        repeat(120) {
            val rx = rr.nextFloat() * W
            val sp = 0.6f + rr.nextFloat() * 0.8f
            val y = (rr.nextFloat() * H + t * sp * 0.9f) % H
            c.drawLine(rx, y, rx - 12f * s, y + 36f * s, p)
        }
    }
}
