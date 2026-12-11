package com.editsprocam

import android.app.Application
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.editsprocam.camera.*
import com.editsprocam.data.*
import com.editsprocam.editor.*
import com.editsprocam.net.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File

data class UiState(
    val timerSec: Int = 0,
    val recSpeed: Float = 1f,
    val grid: Boolean = false,
    val tpOn: Boolean = true,
    val formatOpen: Boolean = false,
    val proOpen: Boolean = false,
)

data class TpSettings(val speed: Float = 1f, val textSp: Int = 24, val opacity: Float = 0.6f, val mirror: Boolean = false)

sealed interface ExportUi {
    data object Idle : ExportUi
    data class Running(val progress: Float) : ExportUi
    data class Done(val uri: Uri?, val file: File) : ExportUi
    data class Failed(val msg: String) : ExportUi
}

@UnstableApi
class MainViewModel(private val app: Application) : AndroidViewModel(app) {
    private val db = AppDb.get(app)
    val engine = CameraEngine(app)
    private val prefs = app.getSharedPreferences("prefs", 0)

    val takesDir = File(app.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "takes").apply { mkdirs() }
    val exportsDir = File(app.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "exports").apply { mkdirs() }

    val settings = MutableStateFlow(CamSettings())
    val ui = MutableStateFlow(UiState())
    val tp = MutableStateFlow(TpSettings())
    val tpText = MutableStateFlow("Tap the pencil to write or sync your script.\n\nIt starts scrolling as soon as you hit record.")
    val tpPlaying = MutableStateFlow(false)
    val countdown = MutableStateFlow<Int?>(null)
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 8)

    val clips = db.clips().all().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val scripts = db.scripts().all().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val update = MutableStateFlow<UpdateInfo?>(null)
    val updateProgress = MutableStateFlow<Float?>(null)

    val transferUrl = MutableStateFlow<String?>(null)
    private val server = TransferServer(app, mapOf("takes" to takesDir, "exports" to exportsDir))

    private var countdownJob: Job? = null

    init {
        viewModelScope.launch(Dispatchers.IO) { db.projects().ensure(ProjectEntity()) }
        viewModelScope.launch { Updater.check()?.let { update.value = it } }
        viewModelScope.launch { engine.recordingFlow.collect { if (!it) tpPlaying.value = false } }
        engine.onTake = { file, ms -> viewModelScope.launch(Dispatchers.IO) { saveTake(file, ms) } }
    }

    // ---- camera -------------------------------------------------------------------------------

    fun edit(f: (CamSettings) -> CamSettings) = settings.update(f)
    fun editUi(f: (UiState) -> UiState) = ui.update(f)
    fun editTp(f: (TpSettings) -> TpSettings) = tp.update(f)

    suspend fun loadCaps(front: Boolean) {
        val c = engine.loadCaps(front) ?: return
        settings.update { it.coerce(c).copy(zoom = 1f, torch = if (front) false else it.torch) }
    }

    fun setZoom(z: Float) {
        val (mn, mx) = engine.zoomRange.value
        settings.update { it.copy(zoom = z.coerceIn(mn, mx)) }
    }

    fun toggleRecord() {
        if (engine.recordingFlow.value) { engine.stop(); tpPlaying.value = false; return }
        if (countdownJob?.isActive == true) { countdownJob?.cancel(); countdown.value = null; return }
        countdownJob = viewModelScope.launch {
            for (i in ui.value.timerSec downTo 1) { countdown.value = i; delay(1000) }
            countdown.value = null
            engine.applyMic(settings.value.mic)
            engine.start(File(takesDir, "take_${System.currentTimeMillis()}.mp4"))
            tpPlaying.value = ui.value.tpOn
        }
    }

    private suspend fun saveTake(file: File, ms: Long) {
        val (w, h) = probeSize(file)
        val s = settings.value
        db.clips().insert(ClipEntity(path = file.absolutePath, durationMs = ms, width = w, height = h, fps = s.fps, hdr = s.hdr, speed = ui.value.recSpeed))
    }

    private fun probeSize(f: File): Pair<Int, Int> {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(f.absolutePath)
            fun k(key: Int) = r.extractMetadata(key)?.toIntOrNull() ?: 0
            val w = k(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
            val h = k(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
            val rot = k(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
            if (rot == 90 || rot == 270) h to w else w to h
        } catch (_: Exception) { 1080 to 1920 } finally { r.release() }
    }

    fun deleteClip(c: ClipEntity) = viewModelScope.launch(Dispatchers.IO) { db.clips().delete(c) }
    fun restoreClip(c: ClipEntity) = viewModelScope.launch(Dispatchers.IO) { db.clips().insert(c.copy(id = 0)) }
    fun purgeFile(c: ClipEntity) = viewModelScope.launch(Dispatchers.IO) { File(c.path).delete() }

    fun saveTakeToGallery(c: ClipEntity) = viewModelScope.launch(Dispatchers.IO) {
        val ok = runCatching { MediaSaver.saveToGallery(app, File(c.path)) }.getOrNull() != null
        messages.emit(if (ok) "Saved to Movies/EditsProCam" else "Save failed")
    }

    // ---- teleprompter -------------------------------------------------------------------------

    fun saveScript(id: Long, title: String, body: String) = viewModelScope.launch(Dispatchers.IO) {
        val existing = scripts.value.firstOrNull { it.id == id }
        db.scripts().upsert((existing ?: ScriptEntity(title = title, body = body)).copy(title = title, body = body, updatedAt = System.currentTimeMillis()))
    }
    fun deleteScript(s: ScriptEntity) = viewModelScope.launch(Dispatchers.IO) { db.scripts().delete(s) }

    var portalPin: String
        get() = prefs.getString("pin", "") ?: ""
        set(v) { prefs.edit().putString("pin", v).apply() }

    fun syncScripts(pin: String) = viewModelScope.launch {
        portalPin = pin
        runCatching { ScriptSync.pull(pin) }.onSuccess { remote ->
            withContext(Dispatchers.IO) {
                remote.forEach { r ->
                    val local = db.scripts().byRemote(r.id)
                    db.scripts().upsert(ScriptEntity(id = local?.id ?: 0, remoteId = r.id, title = r.title, body = r.body, updatedAt = r.updatedAt))
                }
            }
            messages.emit("Synced ${remote.size} scripts")
        }.onFailure { messages.emit("Sync failed: ${it.message}") }
    }

    // ---- wifi server --------------------------------------------------------------------------

    fun toggleWifi() {
        if (transferUrl.value != null) { server.stop(); transferUrl.value = null; return }
        viewModelScope.launch(Dispatchers.IO) {
            val url = runCatching { server.start() }.getOrNull()
            if (url == null) messages.emit("Connect to Wi-Fi first") else transferUrl.value = url
        }
    }

    // ---- updater ------------------------------------------------------------------------------

    fun downloadUpdate() {
        val info = update.value ?: return
        viewModelScope.launch {
            updateProgress.value = 0f
            runCatching { Updater.download(app, info) { updateProgress.value = it } }
                .onSuccess { Updater.install(app, it); updateProgress.value = null }
                .onFailure { updateProgress.value = null; messages.emit("Download failed: ${it.message}") }
        }
    }
    fun dismissUpdate() { update.value = null }

    // ---- timeline -----------------------------------------------------------------------------

    val tl = MutableStateFlow<List<TClip>>(emptyList())
    val aspect = MutableStateFlow(Aspect.R916)
    val selected = MutableStateFlow<Long?>(null)
    val export = MutableStateFlow<ExportUi>(ExportUi.Idle)
    private var uid = 0L

    fun openTimeline() {
        tl.value = clips.value.map { TClip(++uid, it, 0, it.durationMs, 1f, it.speed) }
        selected.value = tl.value.firstOrNull()?.uid
        export.value = ExportUi.Idle
    }

    fun updateSelected(f: (TClip) -> TClip) = tl.update { l -> l.map { if (it.uid == selected.value) f(it) else it } }

    fun deleteSelected() {
        tl.update { l -> l.filter { it.uid != selected.value } }
        selected.value = tl.value.firstOrNull()?.uid
    }

    fun splitAt(globalMs: Float) {
        val l = tl.value
        if (l.isEmpty()) return
        val (i, local) = locate(l, globalMs)
        val c = l[i]
        val at = c.startMs + local
        if (at < c.startMs + 200 || at > c.endMs - 200) { messages.tryEmit("Move playhead inside a clip to split"); return }
        val a = c.copy(endMs = at)
        val b = c.copy(uid = ++uid, startMs = at)
        tl.value = l.toMutableList().apply { removeAt(i); add(i, b); add(i, a) }
        selected.value = b.uid
    }

    fun runExport() {
        val list = tl.value
        if (list.isEmpty() || export.value is ExportUi.Running) return
        export.value = ExportUi.Running(0f)
        viewModelScope.launch {
            val out = File(exportsDir, "EditsProCam_${System.currentTimeMillis()}.mp4")
            runCatching { Exporter.export(app, list, aspect.value, out) { export.value = ExportUi.Running(it) } }
                .onSuccess { f ->
                    val uri = withContext(Dispatchers.IO) { runCatching { MediaSaver.saveToGallery(app, f) }.getOrNull() }
                    export.value = ExportUi.Done(uri, f)
                }
                .onFailure { export.value = ExportUi.Failed(it.message ?: "export failed") }
        }
    }

    override fun onCleared() { server.stop(); super.onCleared() }
}
