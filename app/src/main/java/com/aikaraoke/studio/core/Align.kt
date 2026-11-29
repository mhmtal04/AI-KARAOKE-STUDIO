package com.aikaraoke.studio.core

import kotlin.math.max
import kotlin.math.sqrt

/** Whisper çıktısını (kelime + yaklaşık zaman) metin parçalarına böler. */
object Transcript {
    fun parse(lines: List<String>): List<Word> {
        class Piece(val s: Long, val e: Long, val t: String)
        val pieces = lines.mapNotNull { l ->
            val a = l.indexOf('|'); val b = l.indexOf('|', a + 1)
            if (a < 0 || b < 0) null else runCatching { Piece(l.substring(0, a).toLong(), l.substring(a + 1, b).toLong(), l.substring(b + 1)) }.getOrNull()
        }
        val words = ArrayList<Word>()
        var inLine = 0
        for (p in pieces) {
            val tt = p.t.trim()
            if (tt.isEmpty()) continue
            if ((tt.startsWith("[") && tt.endsWith("]")) || (tt.startsWith("(") && tt.endsWith(")")) || tt.contains("♪")) continue
            val startsWord = p.t.startsWith(" ") || words.isEmpty()
            if (!startsWord) {
                val last = words.last()
                words[words.size - 1] = last.copy(text = last.text + tt, endMs = max(last.endMs, p.e))
                continue
            }
            val prev = words.lastOrNull()
            val nl = prev == null || p.s - prev.endMs > 700 || inLine >= 8 ||
                (inLine >= 3 && prev.text.last() in ".,?!;:")
            if (nl) inLine = 0
            inLine++
            words.add(Word(tt, p.s, max(p.e, p.s + 80), nl))
        }
        return words
    }
}

/**
 * Zamanlama inceltme (CTC forced alignment DEĞİL): vokal kanalının enerji zarfına bakarak
 * kelime sonundaki sessizliği kırpar ve harf zamanlarını kelime içindeki vokal enerjisine göre dağıtır.
 */
object Align {
    fun refine(words: List<Word>, a: FloatArray): List<Word> {
        val hop = 160
        val nF = a.size / hop
        if (nF < 10) return words
        val raw = FloatArray(nF)
        for (f in 0 until nF) {
            var s = 0.0
            for (i in 0 until hop) { val v = a[f * hop + i]; s += v * v }
            raw[f] = sqrt(s / hop).toFloat()
        }
        val env = FloatArray(nF) { i -> (raw[maxOf(i - 1, 0)] + raw[i] + raw[minOf(i + 1, nF - 1)]) / 3f }

        return words.map { w ->
            val sF = (w.startMs / 10).toInt().coerceIn(0, nF - 2)
            val eF = (w.endMs / 10).toInt().coerceIn(sF + 2, nF)
            var peak = 0f
            for (i in sF until eF) peak = max(peak, env[i])
            if (peak < 1e-4f || w.text.isEmpty()) return@map w
            val thr = peak * 0.12f
            var e = eF
            while (e - 1 > sF + 12 && env[e - 1] < thr) e--
            var s = sF
            while (s < e - 12 && env[s] < thr && s - sF < 20) s++
            var mean = 0f
            for (i in s until e) mean += env[i]
            mean /= (e - s)
            val cum = FloatArray(e - s + 1)
            for (i in s until e) cum[i - s + 1] = cum[i - s] + env[i] + 0.05f * mean
            val total = cum[e - s]
            val wts = DoubleArray(w.text.length) { k ->
                val c = w.text[k]
                if (Timing.isVowel(c)) 1.6 else if (c.isLetterOrDigit()) 1.0 else 0.25
            }
            val wTotal = wts.sum()
            var accW = 0.0
            var ptr = 0
            val starts = ArrayList<Long>(w.text.length)
            for (k in w.text.indices) {
                val target = (accW / wTotal * total).toFloat()
                while (ptr < e - s - 1 && cum[ptr + 1] < target) ptr++
                val seg = cum[ptr + 1] - cum[ptr]
                val frac = if (seg > 0f) ((target - cum[ptr]) / seg).coerceIn(0f, 1f) else 0f
                starts.add(((s + ptr + frac) * 10f).toLong())
                accW += wts[k]
            }
            w.copy(startMs = s * 10L, endMs = e * 10L, charStarts = starts)
        }
    }
}
