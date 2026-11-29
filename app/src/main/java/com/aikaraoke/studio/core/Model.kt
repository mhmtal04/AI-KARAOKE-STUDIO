package com.aikaraoke.studio.core

/** newLine = bu kelime yeni bir şarkı sözü satırını başlatır. charStarts = harf başlangıçları (mutlak ms), null ise otomatik dağıtılır. */
data class Word(
    val text: String,
    val startMs: Long,
    val endMs: Long,
    val newLine: Boolean = false,
    val charStarts: List<Long>? = null
)

data class Project(
    val id: String,
    val title: String,
    val audioPath: String,
    val durationMs: Long,
    val words: List<Word> = emptyList(),
    val bg: Int = 0,
    val bgImagePath: String? = null,
    val dim: Float = 0.3f,
    val createdAt: Long = System.currentTimeMillis(),
    val archived: Boolean = false,
    val bgVideoPath: String? = null,
    val vocalPath: String? = null,
    val instrumentalPath: String? = null
)
