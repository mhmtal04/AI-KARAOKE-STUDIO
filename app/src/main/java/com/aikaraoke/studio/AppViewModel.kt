package com.aikaraoke.studio

import android.app.Application
import android.content.ContentValues
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aikaraoke.studio.core.AnalyzeOptions
import com.aikaraoke.studio.core.Analyzer
import com.aikaraoke.studio.core.ExportOptions
import com.aikaraoke.studio.core.Project
import com.aikaraoke.studio.core.ProjectStore
import com.aikaraoke.studio.core.VideoExporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors

enum class ExportState { Idle, Running, Done, Error }

data class ExportUi(
    val state: ExportState = ExportState.Idle,
    val progress: Float = 0f,
    val etaSec: Long = 0,
    val path: String? = null,
    val error: String? = null,
    val galleryUri: Uri? = null
)

data class AnalysisUi(
    val state: ExportState = ExportState.Idle,
    val stage: Int = 0,
    val progress: Float = 0f,
    val etaSec: Long = 0,
    val detail: String = "",
    val error: String? = null,
    val wordCount: Int = 0
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = ProjectStore(app)
    private val io = Executors.newSingleThreadExecutor().asCoroutineDispatcher()

    var projects by mutableStateOf<List<Project>>(emptyList())
        private set
    var defaultBg by mutableIntStateOf(0)
    var message by mutableStateOf<String?>(null)
    var busy by mutableStateOf(false)
        private set
    var export by mutableStateOf(ExportUi())
        private set
    private var job: Job? = null
    var analysis by mutableStateOf(AnalysisUi())
        private set
    private var analysisJob: Job? = null

    init {
        viewModelScope.launch {
            val list = withContext(io) { store.list() }
            projects = list
        }
    }

    fun project(id: String) = projects.find { it.id == id }

    fun importAudio(uri: Uri, onDone: (String) -> Unit) {
        busy = true; message = null
        viewModelScope.launch {
            try {
                val p = withContext(io) { store.importAudio(uri, defaultBg) }
                projects = listOf(p) + projects
                onDone(p.id)
            } catch (e: Throwable) {
                message = "İçe aktarılamadı: ${e.message}"
            } finally { busy = false }
        }
    }

    fun importBackgroundVideo(id: String, uri: Uri) {
        viewModelScope.launch {
            try {
                val path = withContext(io) { store.importVideo(uri, id) }
                project(id)?.let { update(it.copy(bgVideoPath = path, bg = 7)) }
            } catch (e: Throwable) { message = "Video eklenemedi: ${e.message}" }
        }
    }

    fun resetAnalysis() { if (analysis.state != ExportState.Running) analysis = AnalysisUi() }
    fun cancelAnalysis() { analysisJob?.cancel() }

    fun startAnalysis(p: Project, o: AnalyzeOptions) {
        if (analysis.state == ExportState.Running) return
        analysis = AnalysisUi(ExportState.Running, detail = "Başlıyor…")
        val app = getApplication<Application>()
        JobService.start(app, "Analiz ediliyor")
        val t0 = System.currentTimeMillis()
        analysisJob = viewModelScope.launch(Dispatchers.Default) {
            try {
                val r = Analyzer(app).run(p, o, { pr, stage, detail ->
                    val el = (System.currentTimeMillis() - t0) / 1000.0
                    analysis = AnalysisUi(ExportState.Running, stage, pr, if (pr > 0.12f) (el / pr * (1 - pr)).toLong() else 0, detail)
                    JobService.update(app, detail, (pr * 100).toInt())
                }, { !isActive })
                val cur = project(p.id) ?: p
                update(cur.copy(words = r.words, vocalPath = r.vocalPath, instrumentalPath = r.instrumentalPath))
                analysis = AnalysisUi(ExportState.Done, 4, 1f, detail = r.warning ?: "", wordCount = r.words.size)
            } catch (e: CancellationException) {
                analysis = AnalysisUi()
                throw e
            } catch (e: Throwable) {
                analysis = AnalysisUi(ExportState.Error, error = e.message ?: e.javaClass.simpleName)
            } finally { JobService.stop(app) }
        }
    }

    fun importBackground(id: String, uri: Uri) {
        viewModelScope.launch {
            try {
                val path = withContext(io) { store.importImage(uri, id) }
                project(id)?.let { update(it.copy(bgImagePath = path, bg = 6)) }
            } catch (e: Throwable) { message = "Görsel eklenemedi: ${e.message}" }
        }
    }

    fun update(p: Project) {
        projects = projects.map { if (it.id == p.id) p else it }
        viewModelScope.launch(io) { store.save(p) }
    }

    fun delete(p: Project) {
        projects = projects.filter { it.id != p.id }
        viewModelScope.launch(io) { store.delete(p) }
    }

    fun resetExport() { if (export.state != ExportState.Running) export = ExportUi() }

    fun startExport(p: Project, o: ExportOptions) {
        if (export.state == ExportState.Running) return
        export = ExportUi(ExportState.Running)
        val t0 = System.currentTimeMillis()
        val app = getApplication<Application>()
        JobService.start(app, "Video oluşturuluyor")
        var lastPct = -1
        job = viewModelScope.launch(Dispatchers.Default) {
            try {
                val f = VideoExporter(app).export(p, o, { pr ->
                    val el = (System.currentTimeMillis() - t0) / 1000.0
                    export = ExportUi(ExportState.Running, pr, if (pr > 0.02f) (el / pr * (1 - pr)).toLong() else 0)
                    val pct = (pr * 100).toInt()
                    if (pct != lastPct) { lastPct = pct; JobService.update(app, "Video oluşturuluyor %$pct", pct) }
                }, { !isActive })
                export = ExportUi(ExportState.Done, 1f, 0, f.path)
            } catch (e: CancellationException) {
                export = ExportUi()
                throw e
            } catch (e: Throwable) {
                export = ExportUi(ExportState.Error, error = e.message ?: e.javaClass.simpleName)
            } finally { JobService.stop(app) }
        }
    }

    fun cancelExport() { job?.cancel() }

    fun saveToGallery() {
        val path = export.path ?: return
        viewModelScope.launch {
            try {
                val uri = withContext(Dispatchers.IO) {
                    val ctx = getApplication<Application>()
                    val f = File(path)
                    val v = ContentValues().apply {
                        put(MediaStore.Video.Media.DISPLAY_NAME, f.name)
                        put(MediaStore.Video.Media.MIME_TYPE, if (f.extension == "mov") "video/quicktime" else "video/mp4")
                        put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/AIKaraokeStudio")
                        put(MediaStore.Video.Media.IS_PENDING, 1)
                    }
                    val u = ctx.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v) ?: error("Galeri kaydı oluşturulamadı")
                    ctx.contentResolver.openOutputStream(u)?.use { out -> f.inputStream().use { it.copyTo(out) } }
                    v.clear(); v.put(MediaStore.Video.Media.IS_PENDING, 0)
                    ctx.contentResolver.update(u, v, null, null)
                    u
                }
                export = export.copy(galleryUri = uri)
                message = "Galeriye kaydedildi (Movies/AIKaraokeStudio)"
            } catch (e: Throwable) { message = "Kaydedilemedi: ${e.message}" }
        }
    }
}
