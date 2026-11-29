package com.aikaraoke.studio.core

import android.content.Context
import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class ModelInfo(val name: String, val file: String, val urls: List<String>, val minBytes: Long)

object Models {
    private const val HF = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/"
    val WHISPER_BASE = ModelInfo("Whisper base", "ggml-base-q5_1.bin", listOf(HF + "ggml-base-q5_1.bin"), 30_000_000)
    val WHISPER_SMALL = ModelInfo("Whisper small", "ggml-small-q5_1.bin", listOf(HF + "ggml-small-q5_1.bin"), 120_000_000)
    val MDX = ModelInfo(
        "MDX-Net vokal", "UVR-MDX-NET-Voc_FT.onnx",
        listOf(
            "https://github.com/TRvlvr/model_repo/releases/download/all_public_uvr_models/UVR-MDX-NET-Voc_FT.onnx",
            "https://huggingface.co/seanghay/uvr_models/resolve/main/UVR-MDX-NET-Voc_FT.onnx"
        ), 20_000_000
    )
    // MDX-Net parametreleri (UVR model verisine göre). Ses bozuk çıkarsa önce bunları kontrol edin.
    const val MDX_NFFT = 7680
    const val MDX_HOP = 1024
    const val MDX_COMPENSATE = 1.021f
}

/** Modeller ilk kullanımda indirilir (API anahtarı yok), sonra cihazda kalır. İndirme kaldığı yerden devam eder. */
class ModelManager(ctx: Context) {
    private val dir = File(ctx.filesDir, "models").apply { mkdirs() }

    fun file(m: ModelInfo) = File(dir, m.file)
    fun has(m: ModelInfo) = file(m).let { it.exists() && it.length() >= m.minBytes }

    fun ensure(m: ModelInfo, onProgress: (Float) -> Unit, cancelled: () -> Boolean): File {
        val dest = file(m)
        if (has(m)) return dest
        var last: Throwable? = null
        for (u in m.urls) {
            try {
                download(u, dest, onProgress, cancelled)
                if (dest.length() >= m.minBytes) return dest
                dest.delete()
            } catch (e: CancellationException) { throw e
            } catch (e: Throwable) { last = e }
        }
        error("${m.name} indirilemedi (internet bağlantısını kontrol edin): ${last?.message}")
    }

    private fun download(url: String, dest: File, onProgress: (Float) -> Unit, cancelled: () -> Boolean) {
        val part = File(dest.path + ".part")
        var existing = if (part.exists()) part.length() else 0L
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 20000; c.readTimeout = 30000; c.instanceFollowRedirects = true
        if (existing > 0) c.setRequestProperty("Range", "bytes=$existing-")
        c.connect()
        val code = c.responseCode
        if (code != 200 && code != 206) error("HTTP $code")
        val append = code == 206
        if (!append) existing = 0
        val len = c.contentLengthLong
        val total = if (len > 0) existing + len else -1L
        c.inputStream.use { ins ->
            FileOutputStream(part, append).use { out ->
                val buf = ByteArray(64 * 1024)
                var read = existing
                while (true) {
                    if (cancelled()) throw CancellationException("İptal edildi")
                    val n = ins.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    read += n
                    if (total > 0) onProgress(read.toFloat() / total)
                }
            }
        }
        dest.delete()
        part.renameTo(dest)
    }
}
