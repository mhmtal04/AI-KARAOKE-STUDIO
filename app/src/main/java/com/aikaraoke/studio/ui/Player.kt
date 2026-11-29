package com.aikaraoke.studio.ui

import android.graphics.Bitmap
import android.media.MediaPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import com.aikaraoke.studio.core.BackgroundPainter
import com.aikaraoke.studio.core.KaraokeRenderer
import com.aikaraoke.studio.core.Media
import com.aikaraoke.studio.core.Project
import com.aikaraoke.studio.core.VideoFrames

class PlayerController(path: String) {
    private val mp = MediaPlayer().apply { setDataSource(path); prepare() }
    var posMs by mutableLongStateOf(0L)
        private set
    var playing by mutableStateOf(false)
        private set

    fun toggle() {
        if (mp.isPlaying) { mp.pause(); playing = false } else { mp.start(); playing = true }
    }
    fun playFrom(ms: Long) { mp.seekTo(ms.coerceAtLeast(0).toInt()); posMs = ms.coerceAtLeast(0); mp.start(); playing = true }
    fun seek(ms: Long) { mp.seekTo(ms.toInt()); posMs = ms }
    fun tick() {
        posMs = mp.currentPosition.toLong()
        if (playing && !mp.isPlaying) playing = false
    }
    fun release() { runCatching { mp.release() } }
}

@Composable
fun rememberPlayer(path: String): PlayerController {
    val pc = remember(path) { PlayerController(path) }
    DisposableEffect(pc) { onDispose { pc.release() } }
    LaunchedEffect(pc) { while (true) { withFrameNanos { }; pc.tick() } }
    return pc
}

/** Önizleme, video dışa aktarmayla aynı çizim kodunu kullanır. */
@Composable
fun PreviewCanvas(p: Project, posMs: Long, modifier: Modifier) {
    val renderer = remember { KaraokeRenderer() }
    val painter = remember { BackgroundPainter() }
    val img = remember(p.bgImagePath) { p.bgImagePath?.let { Media.decodeScaled(it, 1080, 1080) } }
    val vf = remember(p.bgVideoPath) { p.bgVideoPath?.let { runCatching { VideoFrames(it) }.getOrNull() } }
    DisposableEffect(vf) { onDispose { vf?.release() } }
    var vFrame by remember(p.bgVideoPath) { mutableStateOf<Bitmap?>(null) }
    val bucket = posMs / 150
    LaunchedEffect(bucket, vf) {
        if (vf != null && p.bg == 7) vFrame = withContext(Dispatchers.IO) { vf.frame(bucket * 150, 540, 540) } ?: vFrame
    }
    Canvas(modifier.clip(RoundedCornerShape(16.dp))) {
        val w = size.width.toInt()
        val h = size.height.toInt()
        drawIntoCanvas { cv ->
            painter.draw(cv.nativeCanvas, w, h, p.bg, if (p.bg == 7) vFrame else img, posMs, p.dim)
            renderer.draw(cv.nativeCanvas, w, h, p.words, posMs)
        }
    }
}
