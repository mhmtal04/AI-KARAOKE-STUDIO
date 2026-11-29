package com.aikaraoke.studio

import android.app.Application
import android.util.Log
import java.io.File

/** Çökme olursa hata metnini dosyaya yazar; uygulama sonraki açılışta bunu ekranda gösterir. */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { File(filesDir, "crash.txt").writeText("Thread: ${t.name}\n" + Log.getStackTraceString(e)) }
            prev?.uncaughtException(t, e)
        }
    }
}
