package com.aikaraoke.studio.core

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * n = P * Q (Q ikinin kuvveti, P tek çarpan; örn. 7680 = 15 * 512) için karmaşık FFT.
 * Girdi, P adet Q-noktalı alt diziye ayrılır; Q-noktalı radix-2 FFT'ler sonra twiddle ile birleştirilir.
 */
class Fft(val n: Int) {
    private val q: Int
    private val p: Int
    private val cosT = FloatArray(n)
    private val sinT = FloatArray(n)
    private val rev: IntArray
    private val cq: FloatArray
    private val sq: FloatArray
    private val sr: Array<FloatArray>
    private val si: Array<FloatArray>

    init {
        var qq = n; var pp = 1
        while (qq % 2 == 0) { qq /= 2; pp *= 2 }
        p = qq; q = pp          // p = tek kısım, q = 2'nin kuvveti
        for (i in 0 until n) { cosT[i] = cos(2.0 * PI * i / n).toFloat(); sinT[i] = sin(2.0 * PI * i / n).toFloat() }
        var bits = 0
        while ((1 shl bits) < q) bits++
        rev = IntArray(q) { i -> var x = i; var r = 0; for (b in 0 until bits) { r = (r shl 1) or (x and 1); x = x shr 1 }; r }
        cq = FloatArray(maxOf(q / 2, 1)) { cos(2.0 * PI * it / q).toFloat() }
        sq = FloatArray(maxOf(q / 2, 1)) { sin(2.0 * PI * it / q).toFloat() }
        sr = Array(p) { FloatArray(q) }
        si = Array(p) { FloatArray(q) }
    }

    private fun fft2(re: FloatArray, im: FloatArray) {
        for (i in 0 until q) {
            val j = rev[i]
            if (j > i) { val tr = re[i]; re[i] = re[j]; re[j] = tr; val ti = im[i]; im[i] = im[j]; im[j] = ti }
        }
        var len = 2
        while (len <= q) {
            val half = len / 2
            val step = q / len
            var i = 0
            while (i < q) {
                var k = 0
                for (j in 0 until half) {
                    val wr = cq[k]; val wi = -sq[k]
                    val a = i + j; val b = a + half
                    val xr = re[b] * wr - im[b] * wi
                    val xi = re[b] * wi + im[b] * wr
                    re[b] = re[a] - xr; im[b] = im[a] - xi
                    re[a] += xr; im[a] += xi
                    k += step
                }
                i += len
            }
            len *= 2
        }
    }

    /** X[k] = sum x[n] e^{-2πi nk/N}. out dizileri n uzunlukta olmalı. */
    fun forward(inRe: FloatArray, inIm: FloatArray, outRe: FloatArray, outIm: FloatArray) {
        for (pi in 0 until p) {
            val a = sr[pi]; val b = si[pi]
            for (m in 0 until q) { a[m] = inRe[p * m + pi]; b[m] = inIm[p * m + pi] }
            fft2(a, b)
        }
        val mask = q - 1
        for (k in 0 until n) {
            val kq = k and mask
            var accR = 0f; var accI = 0f
            var idx = 0
            for (pi in 0 until p) {
                val wr = cosT[idx]; val wi = -sinT[idx]
                val xr = sr[pi][kq]; val xi = si[pi][kq]
                accR += xr * wr - xi * wi
                accI += xr * wi + xi * wr
                idx += k; if (idx >= n) idx -= n
            }
            outRe[k] = accR; outIm[k] = accI
        }
    }
}
