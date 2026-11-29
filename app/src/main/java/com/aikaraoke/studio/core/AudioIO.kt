package com.aikaraoke.studio.core

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min

/** 44.1 kHz stereo, 16 bit */
class Pcm(val l: ShortArray, val r: ShortArray) { val size get() = l.size }

object AudioIO {
    const val RATE = 44100

    fun decode(path: String, cancelled: () -> Boolean, onProgress: (Float) -> Unit): Pcm {
        val ex = MediaExtractor()
        ex.setDataSource(path)
        val idx = (0 until ex.trackCount).firstOrNull {
            ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: error("Ses parçası bulunamadı")
        val inFmt = ex.getTrackFormat(idx)
        ex.selectTrack(idx)
        val dec = MediaCodec.createDecoderByType(inFmt.getString(MediaFormat.KEY_MIME)!!)
        dec.configure(inFmt, null, null, 0)
        dec.start()
        val durUs = if (inFmt.containsKey(MediaFormat.KEY_DURATION)) inFmt.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(1) else 1L
        var sr = if (inFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) inFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else RATE
        var ch = if (inFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) inFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2
        var isFloat = false
        var l = ShortArray(((durUs / 1e6) * sr * 1.02 + sr).toInt())
        var r = ShortArray(l.size)
        var n = 0
        val info = MediaCodec.BufferInfo()
        var inDone = false
        var outDone = false
        try {
            while (!outDone) {
                if (cancelled()) throw CancellationException("İptal edildi")
                if (!inDone) {
                    val i = dec.dequeueInputBuffer(5000)
                    if (i >= 0) {
                        val b = dec.getInputBuffer(i)!!
                        val sz = ex.readSampleData(b, 0)
                        if (sz < 0) { dec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true }
                        else { dec.queueInputBuffer(i, 0, sz, ex.sampleTime, 0); ex.advance() }
                    }
                }
                val o = dec.dequeueOutputBuffer(info, 5000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val f = dec.outputFormat
                    sr = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    ch = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    isFloat = f.containsKey(MediaFormat.KEY_PCM_ENCODING) && f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                } else if (o >= 0) {
                    val buf = dec.getOutputBuffer(o)!!
                    buf.position(info.offset); buf.limit(info.offset + info.size)
                    buf.order(ByteOrder.nativeOrder())
                    val bytesPer = if (isFloat) 4 else 2
                    val frames = info.size / (bytesPer * ch)
                    if (n + frames > l.size) {
                        val ns = max(l.size * 3 / 2, n + frames)
                        l = l.copyOf(ns); r = r.copyOf(ns)
                    }
                    if (isFloat) {
                        val fb = buf.asFloatBuffer()
                        for (k in 0 until frames) {
                            val a = fb.get(k * ch); val b = if (ch > 1) fb.get(k * ch + 1) else a
                            l[n + k] = (a.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                            r[n + k] = (b.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                        }
                    } else {
                        val sb = buf.asShortBuffer()
                        for (k in 0 until frames) {
                            val a = sb.get(k * ch); val b = if (ch > 1) sb.get(k * ch + 1) else a
                            l[n + k] = a; r[n + k] = b
                        }
                    }
                    n += frames
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true
                    dec.releaseOutputBuffer(o, false)
                    onProgress((info.presentationTimeUs.toFloat() / durUs).coerceIn(0f, 1f))
                }
            }
        } finally {
            runCatching { dec.stop() }; runCatching { dec.release() }; runCatching { ex.release() }
        }
        var ll = l.copyOf(n)
        var rr = r.copyOf(n)
        if (sr != RATE) { ll = resample(ll, sr, RATE); rr = resample(rr, sr, RATE) }
        return Pcm(ll, rr)
    }

    fun resample(src: ShortArray, from: Int, to: Int): ShortArray {
        if (src.isEmpty()) return src
        val m = (src.size.toLong() * to / from).toInt()
        val out = ShortArray(m)
        val ratio = from.toDouble() / to
        for (i in 0 until m) {
            val pos = i * ratio
            val i0 = pos.toInt()
            val fr = (pos - i0).toFloat()
            val a = src[min(i0, src.size - 1)].toInt()
            val b = src[min(i0 + 1, src.size - 1)].toInt()
            out[i] = (a + (b - a) * fr).toInt().toShort()
        }
        return out
    }

    /** 44.1k stereo → 16k mono (kutu filtresiyle ortalama; Whisper girişi için) */
    fun toMono16k(l: ShortArray, r: ShortArray): FloatArray {
        val ratio = RATE / 16000.0
        val m = (l.size / ratio).toInt()
        val out = FloatArray(m)
        for (j in 0 until m) {
            val s = (j * ratio).toInt()
            val e = min(((j + 1) * ratio).toInt(), l.size).coerceAtLeast(s + 1)
            var acc = 0L
            for (i in s until e) acc += l[i] + r[i]
            out[j] = acc / (2f * (e - s)) / 32768f
        }
        return out
    }

    private fun header(dataBytes: Int, rate: Int, ch: Int): ByteArray {
        val b = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()); b.putInt(36 + dataBytes); b.put("WAVE".toByteArray())
        b.put("fmt ".toByteArray()); b.putInt(16); b.putShort(1); b.putShort(ch.toShort())
        b.putInt(rate); b.putInt(rate * ch * 2); b.putShort((ch * 2).toShort()); b.putShort(16)
        b.put("data".toByteArray()); b.putInt(dataBytes)
        return b.array()
    }

    fun writeWavMono16k(f: File, a: FloatArray) {
        FileOutputStream(f).use { o ->
            o.write(header(a.size * 2, 16000, 1))
            val bb = ByteBuffer.allocate(a.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            for (v in a) bb.putShort((v.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
            o.write(bb.array())
        }
    }

    fun readWavMono16k(f: File): FloatArray {
        RandomAccessFile(f, "r").use { raf ->
            val n = ((raf.length() - 44) / 2).toInt()
            raf.seek(44)
            val bytes = ByteArray(n * 2)
            raf.readFully(bytes)
            val sb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            return FloatArray(n) { sb.get(it) / 32768f }
        }
    }

    fun writeWavStereo(f: File, l: ShortArray, r: ShortArray, rate: Int) {
        FileOutputStream(f).use { o ->
            o.write(header(l.size * 4, rate, 2))
            val block = 65536
            val bb = ByteBuffer.allocate(block * 4).order(ByteOrder.LITTLE_ENDIAN)
            var i = 0
            while (i < l.size) {
                bb.clear()
                val e = min(i + block, l.size)
                for (k in i until e) { bb.putShort(l[k]); bb.putShort(r[k]) }
                o.write(bb.array(), 0, (e - i) * 4)
                i = e
            }
        }
    }
}
