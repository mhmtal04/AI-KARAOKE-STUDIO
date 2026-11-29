package com.aikaraoke.studio.core

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build

/** Arka plan videosundan kare alır (süre bitince başa sarar). */
class VideoFrames(path: String) {
    private val r = MediaMetadataRetriever().apply { setDataSource(path) }
    private val durMs = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.coerceAtLeast(1) ?: 1000L
    private val vw: Int
    private val vh: Int

    init {
        var w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 1280
        var h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 720
        val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        if (rot == 90 || rot == 270) { val t = w; w = h; h = t }
        vw = w; vh = h
    }

    @Synchronized
    fun frame(tMs: Long, targetW: Int, targetH: Int): Bitmap? {
        val us = (tMs % durMs) * 1000
        return try {
            if (Build.VERSION.SDK_INT >= 27) {
                val k = minOf(1f, maxOf(targetW / vw.toFloat(), targetH / vh.toFloat()))
                r.getScaledFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST, (vw * k).toInt().coerceAtLeast(2), (vh * k).toInt().coerceAtLeast(2))
            } else r.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST)
        } catch (e: Exception) { null }
    }

    fun release() { runCatching { r.release() } }
}
