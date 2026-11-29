package com.aikaraoke.studio.core

import kotlin.math.max

object Timing {
    private const val VOWELS = "aeıioöuüAEIİOÖUÜ"
    fun isVowel(c: Char) = VOWELS.indexOf(c) >= 0
    private fun syllables(w: String) = max(1, w.count { isVowel(it) })

    /** Her harfin mutlak başlangıç zamanı. Kayıtlı harf zamanı varsa onu, yoksa kelime süresini
     *  ünlü harflere daha fazla pay vererek dağıtan yaklaşık modeli kullanır. */
    fun charStarts(w: Word): LongArray {
        val n = w.text.length
        if (n == 0) return LongArray(0)
        val saved = w.charStarts
        if (saved != null && saved.size == n) return saved.toLongArray()
        val weights = DoubleArray(n) { i ->
            val c = w.text[i]
            if (isVowel(c)) 1.6 else if (c.isLetterOrDigit()) 1.0 else 0.25
        }
        val total = weights.sum()
        val dur = max(1L, w.endMs - w.startMs)
        var acc = 0.0
        return LongArray(n) { i ->
            val s = w.startMs + (acc / total * dur).toLong()
            acc += weights[i]
            s
        }
    }

    fun parse(text: String): List<Pair<String, Boolean>> {
        val out = ArrayList<Pair<String, Boolean>>()
        for (line in text.lines()) {
            val ws = line.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            ws.forEachIndexed { i, w -> out.add(w to (i == 0)) }
        }
        return out
    }

    fun toText(words: List<Word>): String {
        val sb = StringBuilder()
        words.forEachIndexed { i, w ->
            if (i > 0) sb.append(if (w.newLine) "\n" else " ")
            sb.append(w.text)
        }
        return sb.toString()
    }

    /** Sözleri verilen aralığa, hece sayısına göre orantılı dağıtır (yaklaşık zamanlama). */
    fun distribute(text: String, startMs: Long, endMs: Long): List<Word> {
        val toks = parse(text)
        if (toks.isEmpty()) return emptyList()
        val wordW = toks.map { syllables(it.first) + 0.3 }
        val gapW = toks.mapIndexed { i, t -> if (t.second && i > 0) 1.2 else 0.0 }
        val total = wordW.sum() + gapW.sum()
        val span = max(endMs - startMs, toks.size * 100L).toDouble()
        var cur = startMs.toDouble()
        return toks.mapIndexed { i, t ->
            val s = cur + gapW[i] / total * span
            val d = wordW[i] / total * span
            cur = s + d
            Word(t.first, s.toLong(), (s + d * 0.92).toLong(), t.second)
        }
    }

    /** Metin değişince: kelime sayısı aynıysa mevcut zamanları korur, değilse yeniden dağıtır. */
    fun retext(old: List<Word>, newText: String, redo: Boolean, startMs: Long, endMs: Long): List<Word> {
        val toks = parse(newText)
        if (redo || toks.size != old.size || old.isEmpty()) return distribute(newText, startMs, endMs)
        return toks.mapIndexed { i, t ->
            val o = old[i]
            o.copy(text = t.first, newLine = t.second, charStarts = if (o.text == t.first) o.charStarts else null)
        }
    }
}
