package com.aikaraoke.studio.core

import android.content.Context
import kotlinx.coroutines.CancellationException
import java.io.File
import kotlin.math.min

data class AnalyzeOptions(val lang: String, val quality: Int, val separate: Boolean)
data class AnalyzeResult(val words: List<Word>, val vocalPath: String, val instrumentalPath: String?, val warning: String?)

/**
 * Hat: modeller → ses çözme → vokal ayırma → Whisper → zamanlama inceltme.
 * Her aşamanın çıktısı diske yazılır; işlem yarıda kesilirse (iptal, çökme) tekrar başlatınca biten aşamalar atlanır.
 */
class Analyzer(private val ctx: Context) {
    private val models = ModelManager(ctx)

    fun run(p: Project, o: AnalyzeOptions, report: (Float, Int, String) -> Unit, cancelled: () -> Boolean): AnalyzeResult {
        val dir = File(ctx.filesDir, "analysis/${p.id}").apply { mkdirs() }
        val instr = File(dir, "instrumental.wav")
        var tag = if (o.separate) "sep" else "mix"
        var warning: String? = null
        fun chk() { if (cancelled()) throw CancellationException("İptal edildi") }

        val wm = if (o.quality == 1) Models.WHISPER_SMALL else Models.WHISPER_BASE
        var vocal = File(dir, "vocal16k_$tag.wav")
        val transcript = File(dir, "words_${tag}_${o.quality}_${o.lang}.txt")
        val needSep = o.separate && !(vocal.exists() && instr.exists())
        val needWhisper = !transcript.exists()

        // 0) Modeller
        val need = ArrayList<ModelInfo>()
        if (needSep) need.add(Models.MDX)
        if (needWhisper) need.add(wm)
        need.forEachIndexed { i, m ->
            chk()
            models.ensure(m, { f -> report(0.10f * (i + f) / need.size, 0, "${m.name} modeli indiriliyor %${(f * 100).toInt()}") }, cancelled)
        }

        // 1-2) Ses çözme + vokal ayırma
        if (!vocal.exists() || (o.separate && !instr.exists())) {
            chk()
            report(0.10f, 1, "Ses çözülüyor…")
            val pcm = AudioIO.decode(p.audioPath, cancelled) { report(0.10f + 0.05f * it, 1, "Ses çözülüyor…") }
            if (o.separate) {
                try {
                    val sep = MdxSeparator(models.file(Models.MDX).path)
                    val (vl, vr) = try {
                        sep.separate(pcm, { f ->
                            report(0.15f + 0.45f * f, 2, "Vokal ayrılıyor %${(f * 100).toInt()}")
                        }, cancelled)
                    } finally { sep.close() }
                    val inL = ShortArray(pcm.size); val inR = ShortArray(pcm.size)
                    for (i in 0 until pcm.size) {
                        inL[i] = (pcm.l[i] - vl[i]).coerceIn(-32768, 32767).toShort()
                        inR[i] = (pcm.r[i] - vr[i]).coerceIn(-32768, 32767).toShort()
                    }
                    val tmp = File(dir, "instrumental.wav.tmp")
                    AudioIO.writeWavStereo(tmp, inL, inR, AudioIO.RATE)
                    tmp.renameTo(instr)
                    AudioIO.writeWavMono16k(vocal, AudioIO.toMono16k(vl, vr))
                } catch (e: CancellationException) { throw e
                } catch (e: Throwable) {
                    warning = "Vokal ayırma başarısız oldu (${e.message}); orijinal ses üzerinden devam edildi."
                    tag = "mix"
                    vocal = File(dir, "vocal16k_mix.wav")
                    if (!vocal.exists()) AudioIO.writeWavMono16k(vocal, AudioIO.toMono16k(pcm.l, pcm.r))
                }
            } else {
                AudioIO.writeWavMono16k(vocal, AudioIO.toMono16k(pcm.l, pcm.r))
            }
        }
        val usedTranscript = if (tag == (if (o.separate) "sep" else "mix")) transcript else File(dir, "words_${tag}_${o.quality}_${o.lang}.txt")

        // 3) Whisper
        val audio = AudioIO.readWavMono16k(vocal)
        if (!usedTranscript.exists()) {
            chk()
            report(0.60f, 3, "Şarkı sözleri çıkarılıyor…")
            val lines = transcribe(models.file(wm), audio, o.lang, { f -> report(0.60f + 0.30f * f, 3, "Şarkı sözleri çıkarılıyor %${(f * 100).toInt()}") }, cancelled)
            usedTranscript.writeText(lines.joinToString("\n"))
        }

        // 4) Zamanlama
        chk()
        report(0.90f, 4, "Harf zamanları hesaplanıyor…")
        val words = Align.refine(Transcript.parse(usedTranscript.readLines()), audio)
        if (words.isEmpty()) error("Sözler algılanamadı. Başka dil/model seçmeyi veya vokal ayırmayı açmayı deneyin.")
        report(1f, 4, "Tamamlandı")
        return AnalyzeResult(words, vocal.path, if (instr.exists() && o.separate && warning == null) instr.path else null, warning)
    }

    private fun transcribe(model: File, audio: FloatArray, lang: String, report: (Float) -> Unit, cancelled: () -> Boolean): List<String> {
        val h = WhisperNative.nativeLoad(model.path)
        if (h == 0L) error("Whisper modeli yüklenemedi")
        var done = false
        val watcher = Thread {
            try {
                while (!done) {
                    if (cancelled()) { WhisperNative.nativeCancel(); break }
                    Thread.sleep(250)
                }
            } catch (e: InterruptedException) { }
        }
        watcher.start()
        try {
            val threads = min(4, Runtime.getRuntime().availableProcessors())
            val res = WhisperNative.nativeRun(h, audio, lang, threads, ProgressCb { report(it / 100f) })
            if (cancelled()) throw CancellationException("İptal edildi")
            return res?.toList() ?: error("Whisper çalışması başarısız oldu")
        } finally {
            done = true; watcher.interrupt()
            WhisperNative.nativeFree(h)
        }
    }
}
