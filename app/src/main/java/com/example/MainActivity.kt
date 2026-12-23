package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MovieCreation
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.ProjectKind
import com.example.model.StudioDestination
import com.example.ui.StudioViewModel
import com.example.ui.components.ExportSheet
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.PhotoEditorScreen
import com.example.ui.screens.ProjectsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VideoEditorScreen
import com.example.ui.theme.KromaStudioTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: StudioViewModel = viewModel()
            val settings by vm.settings.collectAsStateWithLifecycle()
            KromaStudioTheme(darkTheme = settings.darkTheme) {
                KromaStudioApp(vm)
            }
        }
    }
}

@Composable
private fun KromaStudioApp(vm: StudioViewModel) {
    val uiState by vm.uiState.collectAsStateWithLifecycle()
    val projects by vm.projects.collectAsStateWithLifecycle()
    val customPresets by vm.customPresets.collectAsStateWithLifecycle()
    val exportLogs by vm.exportLogs.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            vm.clearStatusMessage()
        }
    }

    // Zero-permission Android Photo Picker launchers (Play Policy compliant)
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.importPhotoUri(uri)
    }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.importVideoUri(uri)
    }
    val appendClipPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.appendVideoClipUri(uri)
    }

    val isFullScreenEditor = uiState.destination == StudioDestination.PHOTO_EDITOR ||
        uiState.destination == StudioDestination.VIDEO_EDITOR

    val navItems = listOf(
        Triple(StudioDestination.HOME, "Studio", Pair(Icons.Filled.Home, Icons.Outlined.Home)),
        Triple(StudioDestination.PROJECTS, "Library", Pair(Icons.Filled.Folder, Icons.Outlined.Folder)),
        Triple(StudioDestination.SETTINGS, "Settings", Pair(Icons.Filled.Settings, Icons.Outlined.Settings))
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp && !isFullScreenEditor

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!isFullScreenEditor && !useNavRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp
                    ) {
                        navItems.forEach { (dest, label, icons) ->
                            val selected = uiState.destination == dest
                            NavigationBarItem(
                                selected = selected,
                                onClick = { vm.navigateTo(dest) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) icons.first else icons.second,
                                        contentDescription = label
                                    )
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag("nav_${dest.name.lowercase()}")
                            )
                        }
                        NavigationBarItem(
                            selected = false,
                            onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            icon = { Icon(Icons.Outlined.PhotoLibrary, contentDescription = "Open Photo") },
                            label = { Text("Photo") },
                            modifier = Modifier.testTag("nav_import_photo")
                        )
                        NavigationBarItem(
                            selected = false,
                            onClick = { videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                            icon = { Icon(Icons.Outlined.MovieCreation, contentDescription = "Open Video") },
                            label = { Text("Video") },
                            modifier = Modifier.testTag("nav_import_video")
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        navItems.forEach { (dest, label, icons) ->
                            val selected = uiState.destination == dest
                            NavigationRailItem(
                                selected = selected,
                                onClick = { vm.navigateTo(dest) },
                                icon = { Icon(if (selected) icons.first else icons.second, contentDescription = label) },
                                label = { Text(label) }
                            )
                        }
                        NavigationRailItem(
                            selected = false,
                            onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            icon = { Icon(Icons.Filled.PhotoLibrary, contentDescription = "Photo") },
                            label = { Text("Photo") }
                        )
                        NavigationRailItem(
                            selected = false,
                            onClick = { videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                            icon = { Icon(Icons.Filled.MovieCreation, contentDescription = "Video") },
                            label = { Text("Video") }
                        )
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (uiState.destination) {
                        StudioDestination.HOME -> HomeScreen(
                            projects = projects,
                            capabilities = uiState.capabilities,
                            workspaceMode = uiState.workspaceMode,
                            crashRecoveryProject = uiState.crashRecoveryProject,
                            onWorkspaceModeChange = vm::setWorkspaceMode,
                            onImportPhotoClick = {
                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            onImportVideoClick = {
                                videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                            },
                            onOpenSamplePhoto = vm::openSamplePhoto,
                            onOpenProject = vm::openProject,
                            onOpenProjectsTab = { vm.navigateTo(StudioDestination.PROJECTS) },
                            onRestoreRecovery = vm::restoreCrashRecovery,
                            onDismissRecovery = vm::dismissCrashRecovery
                        )

                        StudioDestination.PHOTO_EDITOR -> PhotoEditorScreen(
                            uiState = uiState,
                            customPresets = customPresets,
                            showCompositionGrid = settings.showCompositionGrid,
                            showLiveHistogram = settings.showLiveHistogram,
                            onBack = { vm.navigateTo(StudioDestination.HOME) },
                            onWorkspaceModeChange = vm::setWorkspaceMode,
                            onUpdatePhoto = { block, label -> vm.updatePhotoState(block, label) },
                            onApplyLook = vm::applyLookPreset,
                            onSaveCustomLook = vm::saveCurrentAsPreset,
                            onUpdateCurve = vm::updateCurvePoints,
                            onUpdateHsl = vm::updateHsl,
                            onUpdateWheel = vm::updateWheel,
                            onUpdateTransform = vm::updateTransform,
                            onUpdateLayer = vm::updateLayer,
                            onAddText = vm::addTextOverlay,
                            onRemoveText = vm::removeTextOverlay,
                            onAddStroke = vm::addDrawStroke,
                            onClearStrokes = vm::clearDrawStrokes,
                            onAddHealSpot = vm::addHealSpot,
                            onClearHeals = vm::clearHealSpots,
                            onUndo = vm::undoPhoto,
                            onRedo = vm::redoPhoto,
                            onReset = vm::resetPhotoEdits,
                            onSetCompare = vm::setPhotoCompare,
                            onToggleSplitCompare = vm::toggleSplitCompare,
                            onSplitPositionChange = vm::setSplitPosition,
                            onOpenExport = { vm.openExportSheet(isVideo = false) }
                        )

                        StudioDestination.VIDEO_EDITOR -> VideoEditorScreen(
                            uiState = uiState,
                            onBack = { vm.navigateTo(StudioDestination.HOME) },
                            onWorkspaceModeChange = vm::setWorkspaceMode,
                            onAddClipClick = {
                                appendClipPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                            },
                            onSelectClip = vm::selectClip,
                            onSeek = vm::seekPlayhead,
                            onTogglePlay = vm::togglePlayPause,
                            onSplitClip = vm::splitSelectedClipAtPlayhead,
                            onFreezeFrame = vm::insertFreezeFrameAtPlayhead,
                            onDuplicateClip = vm::duplicateSelectedClip,
                            onDeleteClip = vm::deleteSelectedClip,
                            onUpdateSelectedClip = vm::updateSelectedClip,
                            onAddPip = vm::addPipOverlayFromSelected,
                            onToggleKeyframe = { vm.toggleKeyframeAtPlayhead() },
                            onUpdateColorGrade = vm::updateVideoColorGrade,
                            onUpdateEqualizer = vm::updateEqualizer,
                            onAddSubtitle = vm::addSubtitleCue,
                            onDeleteSubtitle = vm::deleteSubtitleCue,
                            onImportSrt = vm::importSrtText,
                            onExportSrt = vm::exportSrtOnly,
                            onSpeakTts = vm::speakCaptionTts,
                            onToggleVoiceover = vm::toggleVoiceoverRecording,
                            onExtractFrame = vm::extractCurrentFrame,
                            onUndo = vm::undoVideo,
                            onRedo = vm::redoVideo,
                            onOpenExport = { vm.openExportSheet(isVideo = true) },
                            onStatusMessage = vm::postMessage
                        )

                        StudioDestination.PROJECTS -> ProjectsScreen(
                            projects = projects,
                            customPresets = customPresets,
                            exportLogs = exportLogs,
                            onOpenProject = vm::openProject,
                            onRenameProject = vm::renameProject,
                            onDuplicateProject = vm::duplicateProject,
                            onDeleteProject = vm::deleteProject,
                            onBackupProject = vm::exportProjectBackup,
                            onDeletePreset = vm::deleteCustomPreset
                        )

                        StudioDestination.SETTINGS -> SettingsScreen(
                            settings = settings,
                            capabilities = uiState.capabilities,
                            onDarkThemeChange = vm::setDarkTheme,
                            onDefaultModeChange = vm::setWorkspaceMode,
                            onAutosaveChange = vm::setAutosave,
                            onShowGridChange = vm::setShowGrid,
                            onShowHistogramChange = vm::setShowHistogram,
                            onHapticsChange = vm::setHaptics
                        )
                    }
                }
            }
        }
    }

    ExportSheet(
        exportState = uiState.exportState,
        capabilities = uiState.capabilities,
        onConfigChange = vm::updateExportConfig,
        onRunExport = vm::runExport,
        onExportSrt = vm::exportSrtOnly,
        onDismiss = vm::closeExportSheet
    )
}
