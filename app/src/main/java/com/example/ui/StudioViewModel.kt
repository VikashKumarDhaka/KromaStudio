package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.speech.tts.TextToSpeech
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ExportLogEntity
import com.example.data.StudioDatabase
import com.example.data.StudioPreferences
import com.example.data.StudioRepository
import com.example.data.StudioSettings
import com.example.engine.DeviceCapabilityDetector
import com.example.engine.ExportOutcome
import com.example.engine.HistoryManager
import com.example.engine.MediaExportManager
import com.example.engine.PhotoRenderEngine
import com.example.engine.SrtCodec
import com.example.model.AspectRatioOption
import com.example.model.AudioTrackItem
import com.example.model.BlendModeOption
import com.example.model.ColorWheelValue
import com.example.model.CropTransformState
import com.example.model.CurveChannel
import com.example.model.CurvePoint
import com.example.model.DeviceCapabilities
import com.example.model.DrawStroke
import com.example.model.EditorLayer
import com.example.model.EqualizerState
import com.example.model.ExportConfig
import com.example.model.FrameStyleState
import com.example.model.HealSpot
import com.example.model.HistogramData
import com.example.model.HslChannel
import com.example.model.HslShift
import com.example.model.KeyframePoint
import com.example.model.LookPreset
import com.example.model.PhotoEditState
import com.example.model.ProjectKind
import com.example.model.SpeedRampPreset
import com.example.model.StudioDestination
import com.example.model.StudioPresets
import com.example.model.StudioProject
import com.example.model.SubtitleCue
import com.example.model.TextOverlayItem
import com.example.model.TransitionType
import com.example.model.VideoClipItem
import com.example.model.VideoColorGrade
import com.example.model.VideoProjectState
import com.example.model.WorkspaceMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID

data class ExportUiState(
    val isVisible: Boolean = false,
    val isExporting: Boolean = false,
    val progress: Float = 0f,
    val config: ExportConfig = ExportConfig(),
    val outcome: ExportOutcome? = null
)

data class StudioUiState(
    val destination: StudioDestination = StudioDestination.HOME,
    val workspaceMode: WorkspaceMode = WorkspaceMode.PRO,
    val activeProject: StudioProject? = null,
    val crashRecoveryProject: StudioProject? = null,
    val statusMessage: String? = null,

    // Photo Studio
    val photoState: PhotoEditState = PhotoEditState(),
    val photoOriginalBitmap: Bitmap? = null,
    val photoRenderedBitmap: Bitmap? = null,
    val isRenderingPhoto: Boolean = false,
    val photoHistogram: HistogramData = HistogramData(),
    val photoCanUndo: Boolean = false,
    val photoCanRedo: Boolean = false,
    val photoHistoryLabel: String = "Initial",
    val photoCompareActive: Boolean = false,
    val photoSplitCompare: Boolean = false,
    val photoSplitPosition: Float = 0.5f,

    // Video Studio
    val videoState: VideoProjectState = VideoProjectState(),
    val selectedClipId: String? = null,
    val selectedSubtitleId: String? = null,
    val playheadMs: Long = 0L,
    val videoSeekRevision: Long = 0L,
    val isPlaying: Boolean = false,
    val videoCanUndo: Boolean = false,
    val videoCanRedo: Boolean = false,
    val isRecordingVoiceover: Boolean = false,
    val videoPreviewFrame: Bitmap? = null,
    val videoHistogram: HistogramData = HistogramData(),

    // Capabilities & Export
    val capabilities: DeviceCapabilities = DeviceCapabilities(),
    val exportState: ExportUiState = ExportUiState()
)

class StudioViewModel(application: Application) : AndroidViewModel(application) {

    private val db = StudioDatabase.getInstance(application)
    val repository = StudioRepository(db.studioDao())
    val preferences = StudioPreferences(application)
    private val _playbackState = MutableStateFlow(com.example.engine.PlaybackUiState())
    val playbackState: StateFlow<com.example.engine.PlaybackUiState> = _playbackState.asStateFlow()

    private var playbackControllerInitialized = false
    val playbackController by lazy {
        playbackControllerInitialized = true
        com.example.engine.PlaybackRuntime.acquireUi(application).also { controller ->
            viewModelScope.launch {
                controller.state.collect { _playbackState.value = it }
            }
        }
    }

    fun clearPlaybackError() {
        if (playbackControllerInitialized) playbackController.clearError()
    }

    fun togglePlaybackPlayPause() {
        if (playbackControllerInitialized) playbackController.togglePlayPause()
    }

    private val _uiState = MutableStateFlow(StudioUiState())
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    val projects: StateFlow<List<StudioProject>> = repository.projects
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val customPresets: StateFlow<List<LookPreset>> = repository.customPresets
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val exportLogs: StateFlow<List<ExportLogEntity>> = repository.exportLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<StudioSettings> = preferences.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StudioSettings())

    private val continuousPhotoLabels = setOf("Exposure", "Contrast", "Highlights", "Shadows", "Whites", "Blacks",
        "Temp", "Tint", "Vibrance", "Saturation", "Clarity", "Sharpen", "Denoise", "Grain", "Fade", "Vignette",
        "Straighten", "Perspective H", "Perspective V", "Portrait", "Deblur", "Frame Width", "Frame Radius",
        "Double Exposure", "BG Tolerance")
    private var photoHistory = HistoryManager(PhotoEditState())
    private var videoHistory = HistoryManager(VideoProjectState())
    private var photoRenderJob: Job? = null
    private var photoLoadJob: Job? = null
    private val photoRenderMutex = Mutex()
    private var autosaveJob: Job? = null
    private var voiceRecorder: MediaRecorder? = null
    private var voiceFile: File? = null
    private var voiceStartMs: Long = 0L
    private var voiceProjectId: String? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    init {
        com.example.engine.DiagnosticLogger.init(application)
        viewModelScope.launch {
            val prefs = preferences.settings.first()
            val caps = withContext(Dispatchers.IO) { DeviceCapabilityDetector.detect(application) }
            val recovery = withContext(Dispatchers.IO) { repository.findCrashRecovery() }
            _uiState.update {
                it.copy(
                    workspaceMode = prefs.defaultWorkspaceMode,
                    capabilities = caps,
                    crashRecoveryProject = recovery
                )
            }
            seedSampleProjectsIfEmpty()
        }
        initTts(application)
    }

    private fun initTts(app: Application) {
        try {
            tts = TextToSpeech(app) { status ->
                ttsReady = status == TextToSpeech.SUCCESS
                if (ttsReady) {
                    tts?.language = Locale.getDefault()
                }
            }
        } catch (_: Throwable) {
            ttsReady = false
        }
    }

    private suspend fun seedSampleProjectsIfEmpty() {
        val current = repository.projects.first()
        if (current.isEmpty()) {
            val now = System.currentTimeMillis()
            val landscapeState = PhotoEditState(
                activeLookId = "golden_dusk",
                exposure = 0.06f,
                contrast = 14f,
                highlights = -18f,
                shadows = 16f,
                vibrance = 18f,
                temperature = 14f
            )
            repository.saveProject(
                StudioProject(
                    id = "starter_coastal",
                    title = "Coastal Dusk RAW",
                    kind = ProjectKind.PHOTO,
                    sourceUri = "",
                    sampleDrawableName = "img_sample_editorial",
                    createdAtMs = now - 3600_000L,
                    updatedAtMs = now - 1800_000L,
                    isAutosaveDirty = false,
                    stateJson = repository.encodePhotoState(landscapeState),
                    formatTag = "DNG/RAW"
                )
            )
            repository.saveProject(
                StudioProject(
                    id = "starter_portrait",
                    title = "Loft Portrait Study",
                    kind = ProjectKind.PHOTO,
                    sourceUri = "",
                    sampleDrawableName = "img_sample_portrait",
                    createdAtMs = now - 7200_000L,
                    updatedAtMs = now - 5400_000L,
                    isAutosaveDirty = false,
                    stateJson = repository.encodePhotoState(PhotoEditState(activeLookId = "editorial_clean", contrast = 12f, shadows = 18f)),
                    formatTag = "JPEG"
                )
            )
            val sampleVideo = VideoProjectState(
                clips = listOf(
                    VideoClipItem(
                        id = "clip_1",
                        name = "Intro — Basalt Coast",
                        sourceUri = "",
                        sampleDrawableName = "img_sample_editorial",
                        sourceDurationMs = 6000L,
                        trimEndMs = 6000L,
                        transitionIn = TransitionType.CROSS_DISSOLVE
                    ),
                    VideoClipItem(
                        id = "clip_2",
                        name = "Cut — Studio Loft",
                        sourceUri = "",
                        sampleDrawableName = "img_sample_portrait",
                        sourceDurationMs = 5000L,
                        trimEndMs = 5000L,
                        transitionIn = TransitionType.SLIDE_LEFT
                    )
                ),
                subtitles = listOf(
                    SubtitleCue("sub_1", 1, 500L, 3200L, "Golden hour over basalt stacks"),
                    SubtitleCue("sub_2", 2, 6200L, 9400L, "Captured on natural window key light")
                ),
                audioTracks = listOf(
                    AudioTrackItem(
                        id = "aud_bed",
                        name = "Ambient Room Tone",
                        sourceUri = "",
                        startMs = 0L,
                        durationMs = 11000L,
                        volume = 0.6f,
                        autoDucking = true,
                        beatSyncMarkersMs = listOf(1000L, 2500L, 4000L, 6000L, 8000L, 9500L)
                    )
                ),
                aspectRatio = AspectRatioOption.R_16_9
            )
            repository.saveProject(
                StudioProject(
                    id = "starter_reel",
                    title = "Studio Showreel 16:9",
                    kind = ProjectKind.VIDEO,
                    sourceUri = "",
                    sampleDrawableName = "img_sample_editorial",
                    createdAtMs = now - 10800_000L,
                    updatedAtMs = now - 9000_000L,
                    isAutosaveDirty = false,
                    stateJson = repository.encodeVideoState(sampleVideo),
                    formatTag = "MP4/4K"
                )
            )
        }
    }

    // --- Navigation & Workspace Mode ---

    fun navigateTo(dest: StudioDestination) {
        if (dest != StudioDestination.VIDEO_EDITOR && _uiState.value.isRecordingVoiceover) stopVoiceoverRecording()
        _uiState.update { it.copy(destination = dest, isPlaying = false) }
    }

    fun setWorkspaceMode(mode: WorkspaceMode) {
        _uiState.update { it.copy(workspaceMode = mode) }
        viewModelScope.launch { preferences.setDefaultMode(mode) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun postMessage(msg: String) {
        _uiState.update { it.copy(statusMessage = msg) }
    }

    fun dismissCrashRecovery() {
        val rec = _uiState.value.crashRecoveryProject ?: return
        viewModelScope.launch { repository.clearRecoveryFlag(rec.id) }
        _uiState.update { it.copy(crashRecoveryProject = null) }
    }

    fun restoreCrashRecovery() {
        val rec = _uiState.value.crashRecoveryProject ?: return
        _uiState.update { it.copy(crashRecoveryProject = null) }
        openProject(rec)
    }

    // --- Importing Real Media (Zero-permission Photo Picker) ---

    fun importPhotoUri(uri: Uri) {
        val app = getApplication<Application>()
        val now = System.currentTimeMillis()
        val ext = app.contentResolver.getType(uri)?.substringAfter("/")?.uppercase() ?: "IMAGE"
        val project = StudioProject(
            id = "photo_${UUID.randomUUID().toString().take(8)}",
            title = "Photo Edit ${now % 10000}",
            kind = ProjectKind.PHOTO,
            sourceUri = uri.toString(),
            sampleDrawableName = null,
            createdAtMs = now,
            updatedAtMs = now,
            isAutosaveDirty = true,
            stateJson = repository.encodePhotoState(PhotoEditState()),
            formatTag = ext.take(8)
        )
        viewModelScope.launch {
            repository.saveProject(project)
            openProject(project)
        }
    }

    private var incomingIntentJob: Job? = null

    fun handleIncomingIntent(intent: android.content.Intent?) {
        if (intent == null || intent.action !in setOf(android.content.Intent.ACTION_VIEW, android.content.Intent.ACTION_EDIT,
                android.content.Intent.ACTION_SEND, android.content.Intent.ACTION_SEND_MULTIPLE)) return
        incomingIntentJob?.cancel()
        incomingIntentJob = viewModelScope.launch {
            val app = getApplication<Application>()
            val route = withContext(Dispatchers.IO) {
                com.example.engine.IntentRouter.parse(intent) { uri -> app.contentResolver.getType(uri) }
            }
            if (route == null) {
                postMessage("This shared file type or link is not supported.")
                return@launch
            }
            com.example.engine.DiagnosticLogger.info("Intent", "route", "Routed external intent: " + route.javaClass.simpleName)
            suspend fun makeItem(uri: Uri, kind: String): com.example.model.MediaTrackItem? = withContext(Dispatchers.IO) {
                try {
                    if (uri.scheme == "file") {
                        // Legacy file URLs must refer to public primary shared storage, not private app paths.
                        val path = File(uri.path ?: return@withContext null).canonicalFile
                        val root = android.os.Environment.getExternalStorageDirectory().canonicalFile
                        if (!path.path.startsWith(root.path + File.separator) ||
                            path.path.startsWith(File(root, "Android").path + File.separator)) return@withContext null
                    }
                    app.contentResolver.openAssetFileDescriptor(uri, "r")?.use { } ?: return@withContext null
                    if (uri.scheme == "content" &&
                        (intent.flags and android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION != 0)) {
                        runCatching {
                            app.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                    }
                    val name = runCatching {
                        app.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                            null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
                    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast("/") ?: "Shared media"
                    val mime = com.example.engine.IntentRouter.resolveMime(uri, intent.type) { app.contentResolver.getType(it) }
                    val item = com.example.model.MediaTrackItem(
                        id = uri.toString(), title = name.substringBeforeLast('.'), artist = "Shared",
                        uri = uri.toString(), isVideo = kind == "video", folderLabel = "External",
                        mimeType = mime.takeIf { it.startsWith("$kind/") } ?: "$kind/*"
                    )
                    com.example.engine.MediaLibraryEngine.registerExternalItem(app, item)
                    com.example.engine.MediaLibraryEngine.state.value.items.firstOrNull { it.uri == item.uri } ?: item
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    com.example.engine.DiagnosticLogger.warn("Intent", "readMedia", "Shared media unavailable: " + e.javaClass.simpleName)
                    null
                }
            }
            suspend fun queue(uris: List<Uri>, kind: String): List<com.example.model.MediaTrackItem> {
                val items = uris.mapNotNull { makeItem(it, kind) }
                if (items.size < uris.size) postMessage("${uris.size - items.size} shared file(s) could not be opened. Check file access.")
                return items
            }
            fun play(items: List<com.example.model.MediaTrackItem>, video: Boolean) {
                if (items.isEmpty()) return
                val mode = if (video) com.example.model.PlaybackMode.VIDEO else com.example.model.PlaybackMode.AUDIO_ONLY
                playbackController.setQueueAndPlay(items, 0, mode)
                navigateTo(if (video) StudioDestination.VIDEO_PLAYER else StudioDestination.AUDIO_PLAYER)
            }
            when (route) {
                is com.example.engine.IncomingMediaRoute.OpenPhoto -> {
                    if (queue(listOf(route.uri), "image").isNotEmpty()) importPhotoUri(route.uri)
                }
                is com.example.engine.IncomingMediaRoute.OpenVideo -> {
                    val items = queue(listOf(route.uri), "video")
                    if (items.isNotEmpty()) {
                        if (route.forEdit) importVideoUri(route.uri) else play(items, true)
                    }
                }
                is com.example.engine.IncomingMediaRoute.OpenAudio -> play(queue(listOf(route.uri), "audio"), false)
                is com.example.engine.IncomingMediaRoute.OpenMultipleVideos -> play(queue(route.uris, "video"), true)
                is com.example.engine.IncomingMediaRoute.OpenMultipleAudio -> play(queue(route.uris, "audio"), false)
                is com.example.engine.IncomingMediaRoute.OpenMultiplePhotos -> {
                    if (queue(route.uris, "image").isNotEmpty()) navigateTo(StudioDestination.MEDIA_LIBRARY)
                }
                is com.example.engine.IncomingMediaRoute.OpenMixed -> {
                    val count = queue(route.videos, "video").size + queue(route.audio, "audio").size + queue(route.photos, "image").size
                    if (count > 0) navigateTo(StudioDestination.MEDIA_LIBRARY)
                }
            }
        }
    }

    private suspend fun inspectVideo(uri: Uri): com.example.engine.VideoTimelineEngine.SourceInfo? {
        val app = getApplication<Application>()
        return try {
            withContext(Dispatchers.IO) {
                try { app.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: SecurityException) {}
                com.example.engine.VideoTimelineEngine.probe(app, uri).takeIf { it.hasVideo && it.durationMs > 0L }
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { null }
    }

    fun importVideoUri(uri: Uri) {
        viewModelScope.launch {
            val info = inspectVideo(uri)
            if (info == null) { postMessage("Cannot read this video or determine its duration."); return@launch }
            val now = System.currentTimeMillis()
            val clip = VideoClipItem(
                id = "clip_${UUID.randomUUID().toString().take(8)}",
                name = "Clip 1",
                sourceUri = uri.toString(),
                sourceDurationMs = info.durationMs,
                trimStartMs = 0L,
                trimEndMs = info.durationMs
            )
            val vState = VideoProjectState(clips = listOf(clip))
            val project = StudioProject(
                id = "video_${UUID.randomUUID().toString().take(8)}",
                title = "Video Cut ${now % 10000}",
                kind = ProjectKind.VIDEO,
                sourceUri = uri.toString(),
                sampleDrawableName = null,
                createdAtMs = now,
                updatedAtMs = now,
                isAutosaveDirty = true,
                stateJson = repository.encodeVideoState(vState),
                formatTag = "Video"
            )
            repository.saveProject(project)
            openProject(project)
        }
    }

    fun appendVideoClipUri(uri: Uri) {
        val projectId = _uiState.value.activeProject?.id ?: return
        viewModelScope.launch {
            val info = inspectVideo(uri)
            if (info == null) { postMessage("Cannot read this video or determine its duration."); return@launch }
            if (_uiState.value.activeProject?.id != projectId) return@launch
            val cur = _uiState.value.videoState
            val newClip = VideoClipItem(
                id = "clip_${UUID.randomUUID().toString().take(8)}",
                name = "Clip ${cur.clips.size + 1}",
                sourceUri = uri.toString(),
                sourceDurationMs = info.durationMs,
                trimStartMs = 0L,
                trimEndMs = info.durationMs,
                transitionIn = TransitionType.NONE
            )
            commitVideoState(cur.copy(clips = cur.clips + newClip), "Add Clip")
            _uiState.update { it.copy(selectedClipId = newClip.id) }
            postMessage("Added clip to timeline.")
        }
    }

    fun openSamplePhoto(drawableName: String, title: String) {
        val now = System.currentTimeMillis()
        val project = StudioProject(
            id = "sample_${drawableName}_${now % 1000}",
            title = title,
            kind = ProjectKind.PHOTO,
            sourceUri = "",
            sampleDrawableName = drawableName,
            createdAtMs = now,
            updatedAtMs = now,
            isAutosaveDirty = false,
            stateJson = repository.encodePhotoState(PhotoEditState()),
            formatTag = "SAMPLE"
        )
        viewModelScope.launch {
            repository.saveProject(project)
            openProject(project)
        }
    }

    fun openProject(project: StudioProject) {
        photoRenderJob?.cancel()
        photoLoadJob?.cancel()
        val app = getApplication<Application>()
        if (project.kind == ProjectKind.PHOTO) {
            val state = repository.decodePhotoState(project.stateJson) ?: PhotoEditState()
            photoHistory.reset(state, "Opened")
            _uiState.update {
                it.copy(
                    destination = StudioDestination.PHOTO_EDITOR,
                    activeProject = project,
                    photoState = state,
                    photoOriginalBitmap = null,
                    photoRenderedBitmap = null,
                    photoCanUndo = false,
                    photoCanRedo = false,
                    photoHistoryLabel = "Opened",
                    photoCompareActive = false,
                    photoSplitCompare = false,
                    isRenderingPhoto = true
                )
            }
            photoLoadJob = viewModelScope.launch {
                val bmp = withContext(Dispatchers.IO) {
                    MediaExportManager.loadWorkingBitmap(app, project.sourceUri, project.sampleDrawableName, 1080)
                }
                if (_uiState.value.activeProject?.id != project.id) { bmp?.recycle(); return@launch }
                if (bmp == null) {
                    _uiState.update { it.copy(isRenderingPhoto = false, statusMessage = "Could not load photo source.") }
                    return@launch
                }
                _uiState.update { it.copy(photoOriginalBitmap = bmp) }
                triggerPhotoRender(bmp, _uiState.value.photoState)
            }
        } else {
            val vState = repository.decodeVideoState(project.stateJson) ?: VideoProjectState()
            videoHistory.reset(vState, "Opened")
            _uiState.update {
                it.copy(
                    destination = StudioDestination.VIDEO_EDITOR,
                    activeProject = project,
                    videoState = vState,
                    selectedClipId = vState.clips.firstOrNull()?.id,
                    playheadMs = 0L,
                    videoSeekRevision = it.videoSeekRevision + 1L,
                    isPlaying = false,
                    videoCanUndo = false,
                    videoCanRedo = false
                )
            }
            }
    }

    fun renameProject(project: StudioProject, newTitle: String) {
        val clean = newTitle.trim().take(40).ifBlank { return }
        val updated = project.copy(title = clean, updatedAtMs = System.currentTimeMillis())
        viewModelScope.launch {
            repository.saveProject(updated)
            if (_uiState.value.activeProject?.id == project.id) {
                _uiState.update { it.copy(activeProject = updated) }
            }
        }
    }

    fun duplicateProject(project: StudioProject) {
        val now = System.currentTimeMillis()
        val copy = project.copy(
            id = "${project.kind.name.lowercase()}_${UUID.randomUUID().toString().take(8)}",
            title = "${project.title} Copy",
            createdAtMs = now,
            updatedAtMs = now,
            isAutosaveDirty = false
        )
        viewModelScope.launch {
            repository.saveProject(copy)
            postMessage("Duplicated '${project.title}'.")
        }
    }

    fun deleteProject(project: StudioProject) {
        viewModelScope.launch {
            repository.deleteProject(project.id)
            if (_uiState.value.activeProject?.id == project.id) {
                _uiState.update { it.copy(activeProject = null, destination = StudioDestination.PROJECTS) }
            }
            postMessage("Deleted '${project.title}'.")
        }
    }

    fun exportProjectBackup(project: StudioProject) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) {
                val dir = File(app.filesDir, "backups").apply { mkdirs() }
                val f = File(dir, "${project.title.replace(Regex("[^a-zA-Z0-9_-]"), "_")}.kroma.json")
                val payload = """{"id":"${project.id}","title":"${project.title}","kind":"${project.kind.name}","updatedAtMs":${project.updatedAtMs},"state":${project.stateJson.ifBlank { "{}" }}}"""
                f.writeText(payload, Charsets.UTF_8)
                f
            }
            try {
                MediaExportManager.shareFile(app, file, "application/json")
            } catch (_: Throwable) {
                postMessage("Saved backup to ${file.name}")
            }
        }
    }

    // --- Photo Editing Operations ---

    fun updatePhotoState(transform: (PhotoEditState) -> PhotoEditState, label: String = "Adjust", commitHistory: Boolean = true) {
        val before = _uiState.value.photoState
        val newState = transform(before)
        if (newState == before && (!commitHistory || photoHistory.current == newState)) return
        if (commitHistory) {
            val continuous = label in continuousPhotoLabels || label.startsWith("HSL ") || label.startsWith("Grade ") || label.endsWith(" Curve")
            photoHistory.push(newState, label, if (continuous) label else null)
        }
        _uiState.update {
            it.copy(
                photoState = newState,
                photoCanUndo = photoHistory.canUndo,
                photoCanRedo = photoHistory.canRedo,
                photoHistoryLabel = if (commitHistory) label else it.photoHistoryLabel
            )
        }
        _uiState.value.photoOriginalBitmap?.let { orig ->
            triggerPhotoRender(orig, newState)
        }
        scheduleAutosave()
    }

    private fun triggerPhotoRender(original: Bitmap, state: PhotoEditState) {
        photoRenderJob?.cancel()
        val projectId = _uiState.value.activeProject?.id
        photoRenderJob = viewModelScope.launch {
            _uiState.update { it.copy(isRenderingPhoto = true) }
            var unclaimed: Bitmap? = null
            try {
                delay(18)
                val result = withContext(Dispatchers.Default) {
                    photoRenderMutex.withLock {
                        currentCoroutineContext().ensureActive()
                        val bmp = PhotoRenderEngine.render(original, state, applyOverlays = true, isExport = false)
                        unclaimed = bmp
                        currentCoroutineContext().ensureActive()
                        bmp to PhotoRenderEngine.computeHistogram(bmp)
                    }
                }
                val current = _uiState.value
                if (current.activeProject?.id == projectId && current.photoOriginalBitmap === original && current.photoState == state) {
                    _uiState.update { it.copy(photoRenderedBitmap = result.first, photoHistogram = result.second, isRenderingPhoto = false) }
                    unclaimed = null
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (_uiState.value.activeProject?.id == projectId) {
                    _uiState.update { it.copy(isRenderingPhoto = false, statusMessage = "Photo preview could not be rendered.") }
                }
                com.example.engine.DiagnosticLogger.warn("Photo", "preview", "Preview failed: " + e.javaClass.simpleName)
            } finally {
                unclaimed?.takeIf { it !== original }?.recycle()
            }
        }
    }

    fun applyLookPreset(preset: LookPreset) {
        val cur = _uiState.value.photoState
        val patched = preset.photoPatch.copy(
            transform = cur.transform,
            layers = cur.layers,
            textOverlays = cur.textOverlays,
            drawStrokes = cur.drawStrokes,
            healSpots = cur.healSpots,
            frame = cur.frame,
            removeBackground = cur.removeBackground,
            bgTolerance = cur.bgTolerance,
            bgReplacementColorArgb = cur.bgReplacementColorArgb
        )
        updatePhotoState({ patched }, "Look: ${preset.name}")
    }

    fun saveCurrentAsPreset(name: String) {
        val cur = _uiState.value.photoState
        viewModelScope.launch {
            repository.saveCustomPreset(name, cur)
            postMessage("Saved custom look '$name'.")
        }
    }

    fun deleteCustomPreset(id: String) {
        viewModelScope.launch { repository.deleteCustomPreset(id) }
    }

    fun updateCurvePoints(channel: CurveChannel, points: List<CurvePoint>) {
        updatePhotoState({ s ->
            when (channel) {
                CurveChannel.LUMA -> s.copy(lumaCurve = points)
                CurveChannel.RED -> s.copy(redCurve = points)
                CurveChannel.GREEN -> s.copy(greenCurve = points)
                CurveChannel.BLUE -> s.copy(blueCurve = points)
            }
        }, "${channel.label} Curve")
    }

    fun updateHsl(channel: HslChannel, shift: HslShift) {
        updatePhotoState({ s ->
            val m = s.hslAdjustments.toMutableMap()
            m[channel.name] = shift
            s.copy(hslAdjustments = m)
        }, "HSL ${channel.label}")
    }

    fun updateWheel(zone: String, wheel: ColorWheelValue) {
        updatePhotoState({ s ->
            when (zone) {
                "Shadows" -> s.copy(shadowsWheel = wheel)
                "Midtones" -> s.copy(midtonesWheel = wheel)
                else -> s.copy(highlightsWheel = wheel)
            }
        }, "Grade $zone")
    }

    fun updateTransform(block: (CropTransformState) -> CropTransformState, label: String = "Transform") {
        updatePhotoState({ s -> s.copy(transform = block(s.transform)) }, label)
    }

    fun updateLayer(layerId: String, block: (EditorLayer) -> EditorLayer) {
        updatePhotoState({ s ->
            s.copy(layers = s.layers.map { if (it.id == layerId) block(it) else it })
        }, "Layer")
    }

    fun addTextOverlay(text: String, fontStyle: String = "Sans", colorArgb: Long = 0xFFFFFFFF) {
        if (text.isBlank()) return
        val item = TextOverlayItem(
            id = "txt_${UUID.randomUUID().toString().take(6)}",
            text = text.trim(),
            fontStyle = fontStyle,
            colorArgb = colorArgb
        )
        updatePhotoState({ s -> s.copy(textOverlays = s.textOverlays + item) }, "Add Text")
    }

    fun removeTextOverlay(id: String) {
        updatePhotoState({ s -> s.copy(textOverlays = s.textOverlays.filterNot { it.id == id }) }, "Remove Text")
    }

    fun addDrawStroke(stroke: DrawStroke) {
        updatePhotoState({ s -> s.copy(drawStrokes = s.drawStrokes + stroke) }, "Brush Stroke")
    }

    fun clearDrawStrokes() {
        updatePhotoState({ s -> s.copy(drawStrokes = emptyList()) }, "Clear Ink")
    }

    fun addHealSpot(x: Float, y: Float, radiusNorm: Float = 0.04f) {
        val spot = HealSpot(
            id = "heal_${UUID.randomUUID().toString().take(6)}",
            x = x.coerceIn(0f, 1f),
            y = y.coerceIn(0f, 1f),
            radiusNorm = radiusNorm
        )
        updatePhotoState({ s -> s.copy(healSpots = s.healSpots + spot) }, "Spot Heal")
    }

    fun clearHealSpots() {
        updatePhotoState({ s -> s.copy(healSpots = emptyList()) }, "Clear Heal")
    }

    fun undoPhoto() {
        val prev = photoHistory.undo() ?: return
        _uiState.update {
            it.copy(
                photoState = prev,
                photoCanUndo = photoHistory.canUndo,
                photoCanRedo = photoHistory.canRedo,
                photoHistoryLabel = photoHistory.currentLabel
            )
        }
        _uiState.value.photoOriginalBitmap?.let { triggerPhotoRender(it, prev) }
        scheduleAutosave()
    }

    fun redoPhoto() {
        val next = photoHistory.redo() ?: return
        _uiState.update {
            it.copy(
                photoState = next,
                photoCanUndo = photoHistory.canUndo,
                photoCanRedo = photoHistory.canRedo,
                photoHistoryLabel = photoHistory.currentLabel
            )
        }
        _uiState.value.photoOriginalBitmap?.let { triggerPhotoRender(it, next) }
        scheduleAutosave()
    }

    fun resetPhotoEdits() {
        updatePhotoState({ PhotoEditState() }, "Reset All")
        postMessage("Reset all non-destructive photo edits.")
    }

    fun setPhotoCompare(active: Boolean) {
        _uiState.update { it.copy(photoCompareActive = active) }
    }

    fun toggleSplitCompare() {
        _uiState.update { it.copy(photoSplitCompare = !it.photoSplitCompare, photoCompareActive = false) }
    }

    fun setSplitPosition(pos: Float) {
        _uiState.update { it.copy(photoSplitPosition = pos.coerceIn(0.05f, 0.95f)) }
    }

    // --- Video Editing Operations ---

    fun commitVideoState(newState: VideoProjectState, label: String = "Edit", continuousKey: String? = null) {
        if (newState == _uiState.value.videoState) return
        videoHistory.push(newState, label, continuousKey)
        _uiState.update {
            it.copy(
                videoState = newState,
                playheadMs = it.playheadMs.coerceIn(0L, newState.totalDurationMs),
                isPlaying = false,
                videoSeekRevision = it.videoSeekRevision + 1L,
                videoCanUndo = videoHistory.canUndo,
                videoCanRedo = videoHistory.canRedo
            )
        }
        scheduleAutosave()
    }

    fun selectClip(id: String) {
        val clips = _uiState.value.videoState.clips
        val index = clips.indexOfFirst { it.id == id }
        if (index < 0) return
        val start = clips.take(index).sumOf { it.effectiveDurationMs }
        _uiState.update { it.copy(selectedClipId = id) }
        if (_uiState.value.playheadMs !in (start until (start + clips[index].effectiveDurationMs))) seekPlayhead(start)
    }

    fun moveSelectedClip(delta: Int) {
        val state = _uiState.value.videoState
        val index = state.clips.indexOfFirst { it.id == _uiState.value.selectedClipId }
        if (index < 0) return
        val destination = (index + delta).coerceIn(0, state.clips.lastIndex)
        if (destination == index) return
        val clips = state.clips.toMutableList()
        val moved = clips.removeAt(index)
        clips.add(destination, moved)
        commitVideoState(state.copy(clips = clips), "Reorder Clip")
        selectClip(moved.id)
    }

    fun seekPlayhead(ms: Long) {
        val total = _uiState.value.videoState.totalDurationMs
        val clamped = ms.coerceIn(0L, total)
        _uiState.update { it.copy(playheadMs = clamped, videoSeekRevision = it.videoSeekRevision + 1L) }
    }

    fun updateVideoPreviewPosition(ms: Long) {
        _uiState.update { it.copy(playheadMs = ms.coerceIn(0L, it.videoState.totalDurationMs)) }
    }

    fun togglePlayPause() {
        if (_uiState.value.exportState.isExporting || _uiState.value.isRecordingVoiceover) return
        if (!_uiState.value.isPlaying && playbackControllerInitialized) playbackController.pause()
        _uiState.update { it.copy(isPlaying = !it.isPlaying) }
    }

    fun finishEditorBackground() {
        if (_uiState.value.isRecordingVoiceover) stopVoiceoverRecording()
        if (_uiState.value.isPlaying) setPlaying(false)
    }

    fun setPlaying(playing: Boolean) {
        _uiState.update { it.copy(isPlaying = playing) }
    }

    fun splitSelectedClipAtPlayhead() {
        val cur = _uiState.value.videoState
        val playhead = _uiState.value.playheadMs
        var acc = 0L
        val outClips = mutableListOf<VideoClipItem>()
        var splitDone = false
        for (clip in cur.clips) {
            val dur = clip.effectiveDurationMs
            if (!splitDone && !clip.isFreezeFrame && !clip.isReversed && clip.trimEndMs - clip.trimStartMs > 200L && playhead > acc + 250L && playhead < acc + dur - 250L) {
                val offsetEffective = playhead - acc
                val offsetSource = (offsetEffective * clip.speed).toLong()
                val splitPoint = (clip.trimStartMs + offsetSource).coerceIn(clip.trimStartMs + 100L, clip.trimEndMs - 100L)
                val first = clip.copy(trimEndMs = splitPoint)
                val second = clip.copy(
                    id = "clip_${UUID.randomUUID().toString().take(6)}",
                    name = "${clip.name} B",
                    trimStartMs = splitPoint,
                    transitionIn = TransitionType.NONE
                )
                outClips.add(first)
                outClips.add(second)
                _uiState.update { it.copy(selectedClipId = second.id) }
                splitDone = true
            } else {
                outClips.add(clip)
            }
            acc += dur
        }
        if (splitDone) {
            commitVideoState(cur.copy(clips = outClips), "Split Clip")
            postMessage("Split clip at ${com.example.model.formatTimecode(playhead)}.")
        } else {
            postMessage("Move playhead inside a clip to split.")
        }
    }

    fun insertFreezeFrameAtPlayhead() {
        val cur = _uiState.value.videoState
        val position = com.example.engine.VideoTimelinePolicy.position(cur.clips, _uiState.value.playheadMs) ?: return
        val selected = position.clip
        val freeze = selected.copy(
            id = "freeze_${UUID.randomUUID().toString().take(8)}",
            name = "Freeze frame",
            isFreezeFrame = true,
            freezeAtMs = position.sourceMs,
            isReversed = false,
            isMuted = true,
            speed = 1f,
            speedRamp = SpeedRampPreset.NORMAL,
            transitionIn = TransitionType.NONE,
            keyframes = emptyList()
        )
        val idx = cur.clips.indexOfFirst { it.id == selected.id }
        val list = cur.clips.toMutableList().apply { add(idx + 1, freeze) }
        commitVideoState(cur.copy(clips = list), "Freeze Frame")
        _uiState.update { it.copy(selectedClipId = freeze.id) }
        postMessage("Inserted 2s freeze frame.")
    }

    fun deleteSelectedClip() {
        val cur = _uiState.value.videoState
        val id = _uiState.value.selectedClipId ?: return
        if (cur.clips.size <= 1) {
            postMessage("Timeline needs at least one clip.")
            return
        }
        val filtered = cur.clips.filterNot { it.id == id }
        commitVideoState(cur.copy(clips = filtered), "Delete Clip")
        _uiState.update { it.copy(selectedClipId = filtered.firstOrNull()?.id) }
    }

    fun duplicateSelectedClip() {
        val cur = _uiState.value.videoState
        val target = cur.clips.firstOrNull { it.id == _uiState.value.selectedClipId } ?: return
        val dup = target.copy(id = "clip_${UUID.randomUUID().toString().take(6)}", name = "${target.name} Copy")
        val idx = cur.clips.indexOfFirst { it.id == target.id }
        val list = cur.clips.toMutableList().apply { add(idx + 1, dup) }
        commitVideoState(cur.copy(clips = list), "Duplicate Clip")
    }

    fun updateSelectedClip(block: (VideoClipItem) -> VideoClipItem, label: String = "Clip Edit") {
        val cur = _uiState.value.videoState
        val id = _uiState.value.selectedClipId ?: cur.clips.firstOrNull()?.id ?: return
        val updated = cur.clips.map { if (it.id == id) block(it) else it }
        commitVideoState(cur.copy(clips = updated), label,
            if (label in setOf("Trim In", "Trim Out", "Clip volume", "Speed", "Dip duration")) id + ":" + label else null)
    }

    fun addPipOverlayFromSelected() {
        val cur = _uiState.value.videoState
        val base = cur.clips.firstOrNull { it.id == _uiState.value.selectedClipId } ?: cur.clips.firstOrNull() ?: return
        val pip = base.copy(
            id = "pip_${UUID.randomUUID().toString().take(6)}",
            name = "PIP Overlay",
            trackIndex = 1,
            opacity = 0.85f
        )
        commitVideoState(cur.copy(overlayClips = cur.overlayClips + pip), "Add PIP")
        postMessage("Added Picture-in-Picture layer.")
    }

    fun toggleKeyframeAtPlayhead(scale: Float = 1.15f) {
        val playhead = _uiState.value.playheadMs
        updateSelectedClip({ clip ->
            val existing = clip.keyframes.firstOrNull { kotlin.math.abs(it.timeMs - playhead) < 250L }
            if (existing != null) {
                clip.copy(keyframes = clip.keyframes.filterNot { it.id == existing.id })
            } else {
                val kf = KeyframePoint(
                    id = "kf_${UUID.randomUUID().toString().take(5)}",
                    timeMs = playhead,
                    scale = scale,
                    opacity = 1f
                )
                clip.copy(keyframes = (clip.keyframes + kf).sortedBy { it.timeMs })
            }
        }, "Keyframe")
    }

    fun updateVideoColorGrade(block: (VideoColorGrade) -> VideoColorGrade) {
        val cur = _uiState.value.videoState
        val old = cur.colorGrade
        val next = block(old)
        val field = when {
            old.exposure != next.exposure -> "exposure"
            old.contrast != next.contrast -> "contrast"
            old.saturation != next.saturation -> "saturation"
            old.temperature != next.temperature -> "temperature"
            old.tint != next.tint -> "tint"
            old.highlights != next.highlights -> "highlights"
            old.shadows != next.shadows -> "shadows"
            old.vignette != next.vignette -> "vignette"
            else -> null
        }
        commitVideoState(cur.copy(colorGrade = next), "Color Grade", field?.let { "grade:" + it })
    }

    fun updateEqualizer(block: (EqualizerState) -> EqualizerState) {
        val cur = _uiState.value.videoState
        val old = cur.equalizer
        val next = block(old)
        val band = when {
            old.band60Hz != next.band60Hz -> "60"
            old.band230Hz != next.band230Hz -> "230"
            old.band910Hz != next.band910Hz -> "910"
            old.band3_6kHz != next.band3_6kHz -> "3600"
            old.band14kHz != next.band14kHz -> "14000"
            else -> null
        }
        commitVideoState(cur.copy(equalizer = next), "Audio EQ", band?.let { "eq:" + it })
    }

    fun updateVideoProject(block: (VideoProjectState) -> VideoProjectState, label: String) =
        commitVideoState(block(_uiState.value.videoState), label, if (label == "Master volume") label else null)

    fun appendAudioTrackUri(uri: Uri) {
        val projectId = _uiState.value.activeProject?.id ?: return
        val startMs = _uiState.value.playheadMs
        viewModelScope.launch {
            val app = getApplication<Application>()
            val info = try { withContext(Dispatchers.IO) {
                try { app.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: SecurityException) {}
                com.example.engine.VideoTimelineEngine.probe(app, uri)
            } } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
            if (info == null || !info.hasAudio || info.durationMs <= 0L) { postMessage("Cannot decode this audio file."); return@launch }
            if (_uiState.value.activeProject?.id != projectId) return@launch
            val current = _uiState.value.videoState
            val start = startMs.coerceIn(0L, (current.totalDurationMs - 1L).coerceAtLeast(0L))
            val duration = minOf(info.durationMs, current.totalDurationMs - start)
            val track = AudioTrackItem(
                id = "audio_${UUID.randomUUID().toString().take(8)}",
                name = "Audio ${current.audioTracks.size + 1}",
                sourceUri = uri.toString(), startMs = start, durationMs = duration, sourceDurationMs = info.durationMs,
                volume = .85f, fadeInMs = 0L, fadeOutMs = 0L
            )
            commitVideoState(current.copy(audioTracks = current.audioTracks + track), "Add Audio")
        }
    }

    fun updateAudioTrack(id: String, change: (AudioTrackItem) -> AudioTrackItem) {
        val current = _uiState.value.videoState
        val old = current.audioTracks.firstOrNull { it.id == id } ?: return
        val updated = change(old)
        val field = when {
            old.startMs != updated.startMs -> "timeline-start"
            old.sourceStartMs != updated.sourceStartMs -> "source-start"
            old.durationMs != updated.durationMs -> "duration"
            old.volume != updated.volume -> "volume"
            old.fadeInMs != updated.fadeInMs -> "fade-in"
            old.fadeOutMs != updated.fadeOutMs -> "fade-out"
            else -> null
        }
        val next = current.audioTracks.map { if (it.id == id) updated else it }
        commitVideoState(current.copy(audioTracks = next), "Audio Track", field?.let { id + ":" + it })
    }

    fun removeAudioTrack(id: String) {
        val current = _uiState.value.videoState
        commitVideoState(current.copy(audioTracks = current.audioTracks.filterNot { it.id == id }), "Remove Audio")
    }

    fun addSubtitleCue(text: String, durationMs: Long = 2800L, style: String = "Clean") {
        if (text.isBlank()) return
        val cur = _uiState.value.videoState
        val start = _uiState.value.playheadMs
        val cue = SubtitleCue(
            id = "sub_${UUID.randomUUID().toString().take(6)}",
            index = cur.subtitles.size + 1,
            startMs = start,
            endMs = (start + durationMs).coerceAtLeast(start + 500L),
            text = text.trim(),
            stylePreset = style
        )
        val sorted = (cur.subtitles + cue).sortedBy { it.startMs }.mapIndexed { i, c -> c.copy(index = i + 1) }
        commitVideoState(cur.copy(subtitles = sorted), "Add Caption")
    }

    fun deleteSubtitleCue(id: String) {
        val cur = _uiState.value.videoState
        commitVideoState(cur.copy(subtitles = cur.subtitles.filterNot { it.id == id }), "Delete Caption")
    }

    fun importSrtText(raw: String) {
        val parsed = SrtCodec.parse(raw)
        if (parsed.isEmpty()) {
            postMessage("No valid SRT cues found in text.")
            return
        }
        val cur = _uiState.value.videoState
        commitVideoState(cur.copy(subtitles = parsed), "Import SRT")
        postMessage("Imported ${parsed.size} SRT subtitle cues.")
    }

    fun speakCaptionTts(text: String) {
        if (text.isBlank()) return
        if (ttsReady) {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "kroma_tts")
            postMessage("Previewing offline TTS voiceover...")
        } else {
            postMessage("Device TTS engine is initializing or unavailable.")
        }
    }

    fun toggleVoiceoverRecording() {
        if (_uiState.value.isRecordingVoiceover) {
            stopVoiceoverRecording()
        } else {
            startVoiceoverRecording()
        }
    }

    private fun startVoiceoverRecording() {
        val snapshot = _uiState.value
        if (snapshot.activeProject?.kind != ProjectKind.VIDEO || snapshot.videoState.clips.isEmpty() || snapshot.exportState.isExporting) {
            postMessage("Open a video timeline before recording voiceover.")
            return
        }
        if (snapshot.playheadMs >= snapshot.videoState.totalDurationMs - 100L) {
            postMessage("Move the playhead earlier in the timeline to record voiceover.")
            return
        }
        setPlaying(false)
        if (playbackControllerInitialized) playbackController.pause()
        val app = getApplication<Application>()
        var pendingRecorder: MediaRecorder? = null
        var pendingFile: File? = null
        try {
            val dir = File(app.filesDir, "voiceovers").apply { mkdirs() }
            val out = File(dir, "vo_${UUID.randomUUID()}.m4a")
            pendingFile = out
            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(app)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            pendingRecorder = recorder
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            recorder.setAudioEncodingBitRate(128000)
            recorder.setAudioSamplingRate(44100)
            recorder.setOutputFile(out.absolutePath)
            recorder.prepare()
            recorder.start()
            voiceRecorder = recorder
            voiceFile = out
            pendingRecorder = null
            pendingFile = null
            voiceStartMs = _uiState.value.playheadMs
            voiceProjectId = _uiState.value.activeProject?.id
            _uiState.update { it.copy(isRecordingVoiceover = true, statusMessage = "Recording voiceover…") }
        } catch (t: Throwable) {
            try { pendingRecorder?.release() } catch (_: Exception) {}
            pendingFile?.delete()
            com.example.engine.DiagnosticLogger.warn("Editor", "recordVoiceover", "Recorder unavailable: " + t.javaClass.simpleName)
            _uiState.update { it.copy(isRecordingVoiceover = false, statusMessage = "Mic unavailable: " + (t.localizedMessage ?: "Recording failed")) }
        }
    }

    private fun stopVoiceoverRecording() {
        var stopped = false
        try {
            voiceRecorder?.stop()
            stopped = true
        } catch (_: Exception) {
        } finally {
            try { voiceRecorder?.release() } catch (_: Exception) {}
            voiceRecorder = null
        }
        val file = voiceFile
        val start = voiceStartMs
        val projectId = voiceProjectId
        voiceFile = null
        voiceProjectId = null
        _uiState.update { it.copy(isRecordingVoiceover = false) }
        if (!stopped || file == null || !file.isFile || file.length() <= 100) {
            file?.delete()
            postMessage("Voiceover was too short or could not be recorded.")
            return
        }
        viewModelScope.launch {
            val duration = withContext(Dispatchers.IO) {
                try { com.example.engine.VideoTimelineEngine.probe(getApplication<Application>(), Uri.fromFile(file)).durationMs }
                catch (_: Exception) { 0L }
            }
            if (duration <= 0L) { file.delete(); postMessage("Voiceover could not be decoded."); return@launch }
            if (_uiState.value.activeProject?.id != projectId) { postMessage("Voiceover saved, but the project changed."); return@launch }
            val cur = _uiState.value.videoState
            val length = minOf(duration, (cur.totalDurationMs - start).coerceAtLeast(0L))
            if (length <= 0L) { postMessage("Voiceover saved, but it no longer fits the timeline."); return@launch }
            val track = AudioTrackItem(
                id = "vo_${UUID.randomUUID().toString().take(8)}",
                name = "Voiceover ${cur.audioTracks.count { it.isVoiceover } + 1}",
                sourceUri = Uri.fromFile(file).toString(),
                isVoiceover = true,
                startMs = start,
                durationMs = length,
                sourceDurationMs = duration,
                volume = 1f,
                autoDucking = false
            )
            commitVideoState(cur.copy(audioTracks = cur.audioTracks + track), "Voiceover")
            postMessage("Voiceover added to timeline.")
        }
    }

    fun undoVideo() {
        val prev = videoHistory.undo() ?: return
        _uiState.update {
            it.copy(videoState = prev, isPlaying = false, playheadMs = it.playheadMs.coerceIn(0L, prev.totalDurationMs), videoSeekRevision = it.videoSeekRevision + 1L, videoCanUndo = videoHistory.canUndo, videoCanRedo = videoHistory.canRedo)
        }
        scheduleAutosave()
    }

    fun redoVideo() {
        val next = videoHistory.redo() ?: return
        _uiState.update {
            it.copy(videoState = next, isPlaying = false, playheadMs = it.playheadMs.coerceIn(0L, next.totalDurationMs), videoSeekRevision = it.videoSeekRevision + 1L, videoCanUndo = videoHistory.canUndo, videoCanRedo = videoHistory.canRedo)
        }
        scheduleAutosave()
    }

    fun extractCurrentFrame() {
        val app = getApplication<Application>()
        val proj = _uiState.value.activeProject ?: return
        val position = com.example.engine.VideoTimelinePolicy.position(_uiState.value.videoState.clips, _uiState.value.playheadMs) ?: return
        val clip = position.clip
        viewModelScope.launch {
            val out = withContext(Dispatchers.IO) {
                MediaExportManager.exportFrameSnapshot(app, proj.title, clip.sourceUri, clip.sampleDrawableName, position.sourceMs)
            }
            postMessage(out.message)
        }
    }

    // --- Export Sheet ---

    fun openExportSheet(isVideo: Boolean) {
        if (isVideo && _uiState.value.isRecordingVoiceover) {
            postMessage("Stop the voiceover recording before exporting.")
            return
        }
        if (_uiState.value.exportState.isExporting) {
            _uiState.update { it.copy(exportState = it.exportState.copy(isVisible = true)) }
            return
        }
        _uiState.update {
            it.copy(
                exportState = ExportUiState(
                    isVisible = true,
                    config = it.exportState.config.copy(
                        isVideo = isVideo,
                        colorSpace = if (!isVideo) com.example.model.ColorSpaceOption.SRGB else if (it.exportState.config.hdrEnabled) com.example.model.ColorSpaceOption.BT2020_HDR else com.example.model.ColorSpaceOption.BT709,
                        preserveTransparency = it.photoState.removeBackground && it.photoState.bgReplacementColorArgb == 0L
                    ),
                    outcome = null
                )
            )
        }
    }

    fun closeExportSheet() {
        _uiState.update { it.copy(exportState = it.exportState.copy(isVisible = false)) }
    }

    fun updateExportConfig(block: (ExportConfig) -> ExportConfig) {
        if (_uiState.value.exportState.isExporting) return
        _uiState.update {
            it.copy(exportState = it.exportState.copy(config = block(it.exportState.config), outcome = null))
        }
    }

    fun runExport() {
        val app = getApplication<Application>()
        val snapshot = _uiState.value
        val proj = snapshot.activeProject ?: return
        val cfg = snapshot.exportState.config
        if (snapshot.exportState.isExporting || snapshot.isRecordingVoiceover) return
        _uiState.update { it.copy(isPlaying = false, exportState = it.exportState.copy(isExporting = true, progress = 0.05f, outcome = null)) }

        viewModelScope.launch {
            var outcome: ExportOutcome? = null
            try {
                val completed = if (cfg.isVideo) {
                    MediaExportManager.exportVideo(app, proj.title, snapshot.videoState, cfg) { p ->
                        _uiState.update { st -> st.copy(exportState = st.exportState.copy(progress = p)) }
                    }
                } else {
                    MediaExportManager.exportPhoto(app, proj.title, proj.sourceUri, proj.sampleDrawableName, snapshot.photoState, cfg) { p ->
                        _uiState.update { st -> st.copy(exportState = st.exportState.copy(progress = p)) }
                    }
                }
                outcome = completed
                if (completed.success) {
                    try {
                        repository.recordExport(
                            projectId = proj.id,
                            projectTitle = proj.title,
                            formatLabel = completed.mimeType.ifBlank { completed.outputFile?.extension?.uppercase() ?: "Export" },
                            sizeBytes = completed.sizeBytes,
                            outputPath = completed.outputFile?.absolutePath ?: ""
                        )
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        com.example.engine.DiagnosticLogger.warn("Export", "record", "Export history update failed: " + e.javaClass.simpleName)
                    }
                } else {
                    com.example.engine.DiagnosticLogger.warn("Export", "render", "Export did not complete")
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                outcome = ExportOutcome(false, message = "Export failed: ${e.localizedMessage ?: "Unknown error"}")
                com.example.engine.DiagnosticLogger.warn("Export", "render", "Export failed: " + e.javaClass.simpleName)
            } finally {
                val result = outcome
                _uiState.update {
                    it.copy(exportState = it.exportState.copy(isExporting = false, progress = if (result?.success == true) 1f else 0f, outcome = result))
                }
            }
        }
    }

    fun exportSrtOnly() {
        val app = getApplication<Application>()
        val proj = _uiState.value.activeProject ?: return
        val out = MediaExportManager.exportSrt(app, proj.title, _uiState.value.videoState.subtitles)
        if (out.success && out.outputFile != null) {
            try {
                MediaExportManager.shareFile(app, out.outputFile, out.mimeType)
            } catch (_: Throwable) {
                postMessage(out.message)
            }
        } else {
            postMessage(out.message)
        }
    }

    // --- Settings ---

    fun setDarkTheme(enabled: Boolean) { viewModelScope.launch { preferences.setDarkTheme(enabled) } }
    fun setShowGrid(enabled: Boolean) { viewModelScope.launch { preferences.setShowGrid(enabled) } }
    fun setShowHistogram(enabled: Boolean) { viewModelScope.launch { preferences.setShowHistogram(enabled) } }
    fun setAutosave(enabled: Boolean) { viewModelScope.launch { preferences.setAutosave(enabled) } }
    fun setHaptics(enabled: Boolean) { viewModelScope.launch { preferences.setHaptics(enabled) } }

    // --- Autosave ---

    private fun scheduleAutosave() {
        if (!settings.value.autosaveEnabled) return
        val proj = _uiState.value.activeProject ?: return
        autosaveJob?.cancel()
        autosaveJob = viewModelScope.launch(Dispatchers.IO) {
            delay(650)
            val json = if (proj.kind == ProjectKind.PHOTO) {
                repository.encodePhotoState(_uiState.value.photoState)
            } else {
                repository.encodeVideoState(_uiState.value.videoState)
            }
            val updated = proj.copy(
                stateJson = json,
                updatedAtMs = System.currentTimeMillis(),
                isAutosaveDirty = true
            )
            repository.saveProject(updated)
            _uiState.update { it.copy(activeProject = updated) }
        }
    }

    override fun onCleared() {
        super.onCleared()
        if (playbackControllerInitialized) {
            com.example.engine.PlaybackRuntime.releaseUi()
        }
        try { tts?.shutdown() } catch (_: Throwable) {}
        try { voiceRecorder?.release() } catch (_: Throwable) {}
    }
}
