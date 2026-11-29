package com.aikaraoke.studio.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLExt
import android.opengl.GLES20
import android.opengl.GLUtils
import kotlinx.coroutines.CancellationException
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class ExportOptions(val vertical: Boolean, val hd: Boolean, val fps: Int, val high: Boolean, val mov: Boolean = false, val instrumental: Boolean = false)

/**
 * FFmpeg kullanmadan: kareler Canvas ile çizilir → OpenGL ile MediaCodec (H.264) yüzeyine yazılır
 * (her karenin zaman damgası tam kare numarasından hesaplanır, bu yüzden ses-görüntü kayması olmaz).
 * Ses MediaCodec ile AAC'ye çevrilir, sonra MP4'te birleştirilir.
 */
class VideoExporter(private val ctx: Context) {

    fun export(p: Project, o: ExportOptions, onProgress: (Float) -> Unit, cancelled: () -> Boolean): File {
        val (w, h) = if (o.vertical) (if (o.hd) 1080 to 1920 else 720 to 1280) else (if (o.hd) 1920 to 1080 else 1280 to 720)
        val tmpV = File(ctx.cacheDir, "v_${p.id}.mp4")
        val tmpA = File(ctx.cacheDir, "a_${p.id}.m4a")
        val ext = if (o.mov) "mov" else "mp4"
        val out = File(ctx.cacheDir, "karaoke_${p.id.take(8)}_${if (o.vertical) "dikey" else "yatay"}_${minOf(w, h)}p.$ext")
        val audioSrc = if (o.instrumental && p.instrumentalPath != null) p.instrumentalPath else p.audioPath
        out.delete()
        try {
            encodeVideo(p, o, w, h, tmpV, { onProgress(it * 0.85f) }, cancelled)
            encodeAudio(audioSrc, tmpA, { onProgress(0.85f + it * 0.1f) }, cancelled)
            mux(tmpV, tmpA, out)
            onProgress(1f)
        } catch (e: Throwable) {
            out.delete()
            throw e
        } finally {
            tmpV.delete(); tmpA.delete()
        }
        return out
    }

    private fun shader(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src)
        GLES20.glCompileShader(s)
        return s
    }

    private fun encodeVideo(p: Project, o: ExportOptions, w: Int, h: Int, outFile: File, prog: (Float) -> Unit, cancelled: () -> Boolean) {
        val fps = o.fps
        val bitrate = (w.toLong() * h * fps * (if (o.high) 0.16 else 0.09)).toInt()
        val fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        enc.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val surface = enc.createInputSurface()
        enc.start()
        val muxer = MediaMuxer(outFile.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var track = -1
        var started = false
        val info = MediaCodec.BufferInfo()

        val dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        var eglCtx = EGL14.EGL_NO_CONTEXT
        var eglSurf = EGL14.EGL_NO_SURFACE
        var vf: VideoFrames? = null

        fun drain(end: Boolean) {
            while (true) {
                val i = enc.dequeueOutputBuffer(info, if (end) 10_000 else 0)
                if (i == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (!end) return
                } else if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = muxer.addTrack(enc.outputFormat)
                    muxer.start()
                    started = true
                } else if (i >= 0) {
                    val buf = enc.getOutputBuffer(i)!!
                    if ((info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) info.size = 0
                    if (info.size > 0 && started) {
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        muxer.writeSampleData(track, buf, info)
                    }
                    enc.releaseOutputBuffer(i, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return
                }
            }
        }

        try {
            val ver = IntArray(2)
            EGL14.eglInitialize(dpy, ver, 0, ver, 1)
            val cfgAttr = intArrayOf(
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, 0x3142, 1, EGL14.EGL_NONE
            )
            val cfgs = arrayOfNulls<EGLConfig>(1)
            val n = IntArray(1)
            EGL14.eglChooseConfig(dpy, cfgAttr, 0, cfgs, 0, 1, n, 0)
            eglCtx = EGL14.eglCreateContext(dpy, cfgs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
            eglSurf = EGL14.eglCreateWindowSurface(dpy, cfgs[0], surface, intArrayOf(EGL14.EGL_NONE), 0)
            EGL14.eglMakeCurrent(dpy, eglSurf, eglSurf, eglCtx)

            val vs = shader(GLES20.GL_VERTEX_SHADER, "attribute vec4 aPos;attribute vec2 aTex;varying vec2 vTex;void main(){gl_Position=aPos;vTex=aTex;}")
            val fs = shader(GLES20.GL_FRAGMENT_SHADER, "precision mediump float;varying vec2 vTex;uniform sampler2D uTex;void main(){gl_FragColor=texture2D(uTex,vTex);}")
            val prg = GLES20.glCreateProgram()
            GLES20.glAttachShader(prg, vs); GLES20.glAttachShader(prg, fs); GLES20.glLinkProgram(prg)
            GLES20.glUseProgram(prg)
            val verts = floatArrayOf(-1f, -1f, 0f, 1f, 1f, -1f, 1f, 1f, -1f, 1f, 0f, 0f, 1f, 1f, 1f, 0f)
            val vb = ByteBuffer.allocateDirect(verts.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(verts); position(0) }
            val aPos = GLES20.glGetAttribLocation(prg, "aPos")
            val aTex = GLES20.glGetAttribLocation(prg, "aTex")
            vb.position(0); GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 16, vb); GLES20.glEnableVertexAttribArray(aPos)
            vb.position(2); GLES20.glVertexAttribPointer(aTex, 2, GLES20.GL_FLOAT, false, 16, vb); GLES20.glEnableVertexAttribArray(aTex)
            val tex = IntArray(1)
            GLES20.glGenTextures(1, tex, 0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex[0])
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glViewport(0, 0, w, h)

            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val bgPainter = BackgroundPainter()
            val renderer = KaraokeRenderer()
            val bgImg = if (p.bg == 6) p.bgImagePath?.let { Media.decodeScaled(it, w, h) } else null
            vf = if (p.bg == 7) p.bgVideoPath?.let { VideoFrames(it) } else null
            var vFrame: android.graphics.Bitmap? = null
            var lastV = -1000L
            val total = (p.durationMs * fps / 1000).toInt().coerceAtLeast(1)

            for (f in 0 until total) {
                if (cancelled()) throw CancellationException("İptal edildi")
                val tMs = f * 1000L / fps
                val vfl = vf
                if (vfl != null && tMs - lastV >= 80) { vFrame = vfl.frame(tMs, w, h) ?: vFrame; lastV = tMs }
                bgPainter.draw(canvas, w, h, p.bg, if (vfl != null) vFrame else bgImg, tMs, p.dim)
                renderer.draw(canvas, w, h, p.words, tMs)
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                EGLExt.eglPresentationTimeANDROID(dpy, eglSurf, f * 1_000_000_000L / fps)
                EGL14.eglSwapBuffers(dpy, eglSurf)
                drain(false)
                if (f % 5 == 0) prog(f / total.toFloat())
            }
            enc.signalEndOfInputStream()
            drain(true)
            prog(1f)
        } finally {
            vf?.release()
            runCatching {
                EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (eglSurf != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(dpy, eglSurf)
                if (eglCtx != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(dpy, eglCtx)
                EGL14.eglTerminate(dpy)
            }
            runCatching { enc.stop() }
            runCatching { enc.release() }
            runCatching { surface.release() }
            if (started) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }

    private class AacSink(private val outFile: File) {
        private var enc: MediaCodec? = null
        private var muxer: MediaMuxer? = null
        private var track = -1
        private var started = false
        var sampleRate = 44100
        var channels = 2
        var pcmBytes = 0L
        var eos = false
        private val info = MediaCodec.BufferInfo()

        fun ensure(sr: Int, ch: Int) {
            if (enc != null) return
            sampleRate = sr; channels = ch
            val ef = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sr, ch).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 192_000)
            }
            val e = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            e.configure(ef, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            e.start()
            enc = e
            muxer = MediaMuxer(outFile.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        }

        fun drain(wait: Boolean) {
            val e = enc ?: return
            while (true) {
                val o = e.dequeueOutputBuffer(info, if (wait) 5000 else 0)
                if (o == MediaCodec.INFO_TRY_AGAIN_LATER) return
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = muxer!!.addTrack(e.outputFormat); muxer!!.start(); started = true
                } else if (o >= 0) {
                    val buf = e.getOutputBuffer(o)!!
                    if ((info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) info.size = 0
                    if (info.size > 0 && started) {
                        buf.position(info.offset); buf.limit(info.offset + info.size)
                        muxer!!.writeSampleData(track, buf, info)
                    }
                    e.releaseOutputBuffer(o, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) { eos = true; return }
                }
            }
        }

        private fun pts() = pcmBytes * 1_000_000L / (2L * channels * sampleRate)

        fun feed(buf: ByteBuffer, size: Int) {
            var left = size
            while (left > 0) {
                val e = enc!!
                val i = e.dequeueInputBuffer(5000)
                if (i < 0) { drain(false); continue }
                val ib = e.getInputBuffer(i)!!
                ib.clear()
                val n = minOf(ib.capacity(), left)
                val old = buf.limit()
                buf.limit(buf.position() + n)
                ib.put(buf)
                buf.limit(old)
                e.queueInputBuffer(i, 0, n, pts(), 0)
                pcmBytes += n; left -= n
            }
        }

        fun finish() {
            val e = enc!!
            while (true) {
                val i = e.dequeueInputBuffer(5000)
                if (i < 0) { drain(false); continue }
                e.queueInputBuffer(i, 0, 0, pts(), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                return
            }
        }

        fun seconds() = pcmBytes / (2f * channels * sampleRate)

        fun release() {
            runCatching { enc?.stop() }; runCatching { enc?.release() }
            if (started) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
        }
    }

    private fun encodeAudio(path: String, outFile: File, prog: (Float) -> Unit, cancelled: () -> Boolean) {
        val sink = AacSink(outFile)
        try {
            if (path.endsWith(".wav")) encodeWav(path, sink, prog, cancelled) else encodeDecoded(path, sink, prog, cancelled)
        } finally { sink.release() }
    }

    /** Kendi yazdığımız enstrümantal WAV (44 baytlık başlık + 16 bit PCM) */
    private fun encodeWav(path: String, sink: AacSink, prog: (Float) -> Unit, cancelled: () -> Boolean) {
        java.io.RandomAccessFile(path, "r").use { f ->
            val hdr = ByteArray(44); f.readFully(hdr)
            val hb = ByteBuffer.wrap(hdr).order(ByteOrder.LITTLE_ENDIAN)
            val ch = hb.getShort(22).toInt()
            val sr = hb.getInt(24)
            sink.ensure(sr, ch)
            val total = (f.length() - 44).coerceAtLeast(1)
            val bytes = ByteArray(16384)
            var read = 0L
            while (true) {
                if (cancelled()) throw CancellationException("İptal edildi")
                val n = f.read(bytes)
                if (n <= 0) break
                sink.feed(ByteBuffer.wrap(bytes, 0, n), n)
                sink.drain(false)
                read += n
                prog((read.toFloat() / total).coerceIn(0f, 1f))
            }
        }
        sink.finish()
        while (!sink.eos) { if (cancelled()) throw CancellationException("İptal edildi"); sink.drain(true) }
    }

    private fun encodeDecoded(path: String, sink: AacSink, prog: (Float) -> Unit, cancelled: () -> Boolean) {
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
        val dInfo = MediaCodec.BufferInfo()
        var inputDone = false
        var decDone = false
        try {
            while (!sink.eos) {
                if (cancelled()) throw CancellationException("İptal edildi")
                if (!inputDone) {
                    val i = dec.dequeueInputBuffer(5000)
                    if (i >= 0) {
                        val b = dec.getInputBuffer(i)!!
                        val n = ex.readSampleData(b, 0)
                        if (n < 0) { dec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true }
                        else { dec.queueInputBuffer(i, 0, n, ex.sampleTime, 0); ex.advance() }
                    }
                }
                if (!decDone) {
                    val o = dec.dequeueOutputBuffer(dInfo, 5000)
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val f = dec.outputFormat
                        sink.ensure(f.getInteger(MediaFormat.KEY_SAMPLE_RATE), f.getInteger(MediaFormat.KEY_CHANNEL_COUNT))
                    } else if (o >= 0) {
                        val f = dec.outputFormat
                        sink.ensure(f.getInteger(MediaFormat.KEY_SAMPLE_RATE), f.getInteger(MediaFormat.KEY_CHANNEL_COUNT))
                        val buf = dec.getOutputBuffer(o)!!
                        val last = (dInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        if (dInfo.size > 0) {
                            buf.position(dInfo.offset); buf.limit(dInfo.offset + dInfo.size)
                            sink.feed(buf, dInfo.size)
                        }
                        dec.releaseOutputBuffer(o, false)
                        if (last) { decDone = true; sink.finish() }
                    }
                }
                sink.drain(decDone)
                prog((sink.seconds() * 1_000_000f / durUs).coerceIn(0f, 1f))
            }
        } finally {
            runCatching { dec.stop() }; runCatching { dec.release() }; runCatching { ex.release() }
        }
    }

    private fun mux(v: File, a: File, out: File) {
        val exV = MediaExtractor().apply { setDataSource(v.path); selectTrack(0) }
        val exA = MediaExtractor().apply { setDataSource(a.path); selectTrack(0) }
        val mux = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val tv = mux.addTrack(exV.getTrackFormat(0))
        val ta = mux.addTrack(exA.getTrackFormat(0))
        mux.start()
        val buf = ByteBuffer.allocate(4 * 1024 * 1024)
        val info = MediaCodec.BufferInfo()
        var vDone = false
        var aDone = false
        try {
            while (!vDone || !aDone) {
                val useV = !vDone && (aDone || exV.sampleTime <= exA.sampleTime)
                val ex = if (useV) exV else exA
                val n = ex.readSampleData(buf, 0)
                if (n < 0) { if (useV) vDone = true else aDone = true; continue }
                info.set(0, n, ex.sampleTime, ex.sampleFlags)
                mux.writeSampleData(if (useV) tv else ta, buf, info)
                ex.advance()
            }
            mux.stop()
        } finally {
            runCatching { mux.release() }
            exV.release(); exA.release()
        }
    }
}
