package com.aikaraoke.studio.core

fun interface ProgressCb { fun onProgress(p: Int) }

object WhisperNative {
    init { System.loadLibrary("karaokenative") }
    external fun nativeLoad(path: String): Long
    external fun nativeFree(h: Long)
    external fun nativeCancel()
    external fun nativeRun(h: Long, audio: FloatArray, lang: String, threads: Int, cb: ProgressCb): Array<String>?
}
