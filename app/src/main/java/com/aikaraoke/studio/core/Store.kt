package com.aikaraoke.studio.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Projeler telefonda JSON olarak saklanır. Yazma atomiktir (tmp → rename), yarıda kesilirse eski kayıt bozulmaz. */
class ProjectStore(private val ctx: Context) {
    private val dir = File(ctx.filesDir, "projects").apply { mkdirs() }
    private val audioDir = File(ctx.filesDir, "audio").apply { mkdirs() }

    fun list(): List<Project> =
        (dir.listFiles { f -> f.extension == "json" } ?: emptyArray())
            .mapNotNull { runCatching { fromJson(JSONObject(it.readText())) }.getOrNull() }
            .sortedByDescending { it.createdAt }

    fun save(p: Project) {
        val tmp = File(dir, "${p.id}.json.tmp")
        tmp.writeText(toJson(p).toString())
        tmp.renameTo(File(dir, "${p.id}.json"))
    }

    fun delete(p: Project) {
        File(dir, "${p.id}.json").delete()
        File(p.audioPath).delete()
        p.bgImagePath?.let { File(it).delete() }
        p.bgVideoPath?.let { File(it).delete() }
        File(ctx.filesDir, "analysis/${p.id}").deleteRecursively()
    }

    fun importVideo(uri: Uri, id: String): String {
        val dir = File(ctx.filesDir, "bg").apply { mkdirs() }
        val f = File(dir, "${id}_${System.currentTimeMillis()}.mp4")
        ctx.contentResolver.openInputStream(uri)?.use { i -> f.outputStream().use { i.copyTo(it) } }
            ?: error("Video açılamadı")
        val ok = try {
            val r = MediaMetadataRetriever(); r.setDataSource(f.path)
            val d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull(); r.release(); d != null && d > 0
        } catch (e: Exception) { false }
        if (!ok) { f.delete(); error("Geçersiz video dosyası") }
        return f.path
    }

    fun importAudio(uri: Uri, defaultBg: Int): Project {
        var name = "Şarkı"
        ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (i >= 0 && c.moveToFirst()) name = c.getString(i) ?: name
        }
        val ext = name.substringAfterLast('.', "audio").lowercase().take(5)
        val id = UUID.randomUUID().toString()
        val f = File(audioDir, "$id.$ext")
        ctx.contentResolver.openInputStream(uri)?.use { i -> f.outputStream().use { i.copyTo(it) } }
            ?: error("Dosya açılamadı")
        val dur = try {
            val r = MediaMetadataRetriever()
            r.setDataSource(f.path)
            val d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            r.release()
            d
        } catch (e: Exception) { null }
        if (dur == null || dur <= 0) { f.delete(); error("Desteklenmeyen veya bozuk ses dosyası") }
        val p = Project(id, name.substringBeforeLast('.'), f.path, dur, bg = defaultBg)
        save(p)
        return p
    }

    fun importImage(uri: Uri, id: String): String {
        val dir = File(ctx.filesDir, "bg").apply { mkdirs() }
        val f = File(dir, "${id}_${System.currentTimeMillis()}.jpg")
        val tmp = File(ctx.cacheDir, "bgtmp")
        ctx.contentResolver.openInputStream(uri)?.use { i -> tmp.outputStream().use { i.copyTo(it) } }
            ?: error("Görsel açılamadı")
        var bmp: Bitmap = Media.decodeScaled(tmp.path, 2160, 2160) ?: error("Görsel okunamadı")
        val orient = ExifInterface(tmp.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        val deg = when (orient) { 6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f }
        if (deg != 0f) {
            val m = Matrix().apply { postRotate(deg) }
            bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        }
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        tmp.delete()
        return f.path
    }

    private fun toJson(p: Project) = JSONObject().apply {
        put("id", p.id); put("title", p.title); put("audio", p.audioPath); put("dur", p.durationMs)
        put("bg", p.bg); put("img", p.bgImagePath ?: JSONObject.NULL); put("dim", p.dim.toDouble())
        put("created", p.createdAt); put("archived", p.archived)
        put("vid", p.bgVideoPath ?: JSONObject.NULL); put("vocal", p.vocalPath ?: JSONObject.NULL); put("instr", p.instrumentalPath ?: JSONObject.NULL)
        put("words", JSONArray().apply {
            p.words.forEach { w ->
                put(JSONObject().apply {
                    put("t", w.text); put("s", w.startMs); put("e", w.endMs); put("n", w.newLine)
                    w.charStarts?.let { cs -> put("c", JSONArray(cs)) }
                })
            }
        })
    }

    private fun fromJson(o: JSONObject): Project {
        val arr = o.getJSONArray("words")
        val words = (0 until arr.length()).map { i ->
            val w = arr.getJSONObject(i)
            val cs = w.optJSONArray("c")?.let { a -> (0 until a.length()).map { a.getLong(it) } }
            Word(w.getString("t"), w.getLong("s"), w.getLong("e"), w.optBoolean("n"), cs)
        }
        return Project(
            o.getString("id"), o.getString("title"), o.getString("audio"), o.getLong("dur"), words,
            o.optInt("bg"), if (o.isNull("img")) null else o.optString("img"),
            o.optDouble("dim", 0.3).toFloat(), o.optLong("created"), o.optBoolean("archived"),
            if (o.isNull("vid")) null else o.optString("vid"),
            if (o.isNull("vocal")) null else o.optString("vocal"),
            if (o.isNull("instr")) null else o.optString("instr")
        )
    }
}
