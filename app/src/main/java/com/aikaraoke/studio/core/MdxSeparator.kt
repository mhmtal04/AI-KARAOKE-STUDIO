package com.aikaraoke.studio.core

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import kotlinx.coroutines.CancellationException
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min

/**
 * MDX-Net (UVR) vokal ayırma, cihaz üzerinde ONNX Runtime ile.
 * Ses, ~6 sn'lik parçalara bölünür (RAM sabit kalır, büyük dosyada çökmez); her parça STFT → model → ISTFT.
 */
class MdxSeparator(modelPath: String) {
    private val env = OrtEnvironment.getEnvironment()
    private val session: OrtSession
    private val inName: String
    private val F: Int
    private val T: Int
    private val N = Models.MDX_NFFT
    private val HOP = Models.MDX_HOP
    private val fft = Fft(N)
    private val window = FloatArray(N) { (0.5 - 0.5 * cos(2.0 * PI * it / N)).toFloat() }

    init {
        val o = OrtSession.SessionOptions()
        o.setIntraOpNumThreads(min(4, Runtime.getRuntime().availableProcessors()))
        session = env.createSession(modelPath, o)
        inName = session.inputNames.first()
        val shape = (session.inputInfo[inName]!!.info as TensorInfo).shape
        F = if (shape.size >= 4 && shape[2] > 0) shape[2].toInt() else 3072
        T = if (shape.size >= 4 && shape[3] > 0) shape[3].toInt() else 256
    }

    fun close() { runCatching { session.close() } }

    fun separate(pcm: Pcm, progress: (Float) -> Unit, cancelled: () -> Boolean): Pair<ShortArray, ShortArray> {
        val n = pcm.size
        val chunk = HOP * (T - 1)
        val trim = N / 2
        val gen = chunk - 2 * trim
        require(gen > 0) { "Model parametreleri uyumsuz" }
        val nChunks = (n + gen - 1) / gen
        val outL = ShortArray(n)
        val outR = ShortArray(n)
        val src = arrayOf(pcm.l, pcm.r)
        val input = FloatArray(4 * F * T)
        val output = FloatArray(4 * F * T)
        val wave = FloatArray(chunk)
        val padded = FloatArray(chunk + N)
        val re = FloatArray(N); val im = FloatArray(N)
        val oRe = FloatArray(N); val oIm = FloatArray(N)
        val buf = FloatArray(chunk + N)
        val wsum = FloatArray(chunk + N)
        for (f in 0 until T) for (i in 0 until N) wsum[f * HOP + i] += window[i] * window[i]

        for (ci in 0 until nChunks) {
            if (cancelled()) throw CancellationException("İptal edildi")
            val start = ci * gen - trim
            // --- STFT (her kanal) ---
            for (c in 0 until 2) {
                for (j in 0 until chunk) {
                    val idx = start + j
                    wave[j] = if (idx in 0 until n) src[c][idx] / 32768f else 0f
                }
                for (i in 0 until chunk + N) {
                    var j = i - N / 2
                    if (j < 0) j = -j
                    if (j >= chunk) j = 2 * (chunk - 1) - j
                    padded[i] = wave[j.coerceIn(0, chunk - 1)]
                }
                for (f in 0 until T) {
                    val off = f * HOP
                    for (i in 0 until N) { re[i] = padded[off + i] * window[i]; im[i] = 0f }
                    fft.forward(re, im, oRe, oIm)
                    for (b in 0 until F) {
                        input[((2 * c) * F + b) * T + f] = oRe[b]
                        input[((2 * c + 1) * F + b) * T + f] = oIm[b]
                    }
                }
            }
            // --- model ---
            OnnxTensor.createTensor(env, FloatBuffer.wrap(input), longArrayOf(1, 4, F.toLong(), T.toLong())).use { t ->
                session.run(mapOf(inName to t)).use { res ->
                    (res.get(0) as OnnxTensor).floatBuffer.get(output)
                }
            }
            // --- ISTFT ---
            for (c in 0 until 2) {
                java.util.Arrays.fill(buf, 0f)
                for (f in 0 until T) {
                    java.util.Arrays.fill(re, 0f); java.util.Arrays.fill(im, 0f)
                    for (b in 0 until F) {
                        // ters FFT için eşlenik girdi: conj(X) → forward → gerçek kısım / N
                        re[b] = output[((2 * c) * F + b) * T + f]
                        im[b] = -output[((2 * c + 1) * F + b) * T + f]
                        if (b in 1 until N / 2) { re[N - b] = re[b]; im[N - b] = -im[b] }
                    }
                    fft.forward(re, im, oRe, oIm)
                    val off = f * HOP
                    for (i in 0 until N) buf[off + i] += oRe[i] / N * window[i]
                }
                val dst = if (c == 0) outL else outR
                for (j in 0 until gen) {
                    val pos = ci * gen + j
                    if (pos >= n) break
                    val k = trim + j + N / 2
                    val w = wsum[k]
                    val v = if (w > 1e-6f) buf[k] / w else 0f
                    dst[pos] = (v * Models.MDX_COMPENSATE * 32767f).coerceIn(-32768f, 32767f).toInt().toShort()
                }
            }
            progress((ci + 1f) / nChunks)
        }
        return outL to outR
    }
}
