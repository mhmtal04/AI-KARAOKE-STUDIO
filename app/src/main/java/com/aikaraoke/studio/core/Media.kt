package com.aikaraoke.studio.core

import android.graphics.Bitmap
import android.graphics.BitmapFactory

object Media {
    fun decodeScaled(path: String, maxW: Int, maxH: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, o)
        var s = 1
        while (o.outWidth / (s * 2) >= maxW && o.outHeight / (s * 2) >= maxH) s *= 2
        return BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = s })
    }

    fun fmt(ms: Long): String {
        val t = ms.coerceAtLeast(0)
        val m = t / 60000
        val s = (t % 60000) / 1000
        val d = (t % 1000) / 100
        return "%d:%02d.%d".format(m, s, d)
    }
}
