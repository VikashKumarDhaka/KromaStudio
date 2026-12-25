package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.ProjectKind
import com.example.model.StudioDestination
import com.example.model.StudioProject
import com.example.model.WorkspaceMode
import com.example.ui.components.StudioBadge
import com.example.ui.components.WorkspaceModeToggle
import com.example.ui.theme.TrackVideoBlue

@Composable
fun HomeScreen(
    projects: List<StudioProject>,
    workspaceMode: WorkspaceMode,
    crashRecoveryProject: StudioProject?,
    onWorkspaceModeChange: (WorkspaceMode) -> Unit,
    onImportPhotoClick: () -> Unit,
    onImportVideoClick: () -> Unit,
    onNavigateStudio: (StudioDestination) -> Unit,
    onOpenSamplePhoto: (drawableName: String, title: String) -> Unit,
    onOpenProject: (StudioProject) -> Unit,
    onOpenProjectsTab: () -> Unit,
    onRestoreRecovery: () -> Unit,
    onDismissRecovery: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).testTag("home_scroll"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Image(painterResource(R.drawable.ic_kroma_studio_fg), contentDescription = null,
                    modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)))
                Text("KromaStudio", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            }
        }

        if (crashRecoveryProject != null) {
            item {
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.large) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Default.Restore, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                            Column(Modifier.weight(1f)) {
                                Text("Continue unsaved draft", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                Text(crashRecoveryProject.title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            }
                        }
                        Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = onDismissRecovery) { Text("Dismiss") }
                            Button(onClick = onRestoreRecovery, modifier = Modifier.testTag("restore_recovery_button")) { Text("Resume") }
                        }
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Create", style = MaterialTheme.typography.titleLarge)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CreateTile("Photo editor", "Edit a photo", Icons.Default.PhotoLibrary, onImportPhotoClick,
                        Modifier.weight(1f).testTag("home_import_photo_card"), true)
                    CreateTile("Video editor", "Edit a video", Icons.Default.MovieCreation, onImportVideoClick,
                        Modifier.weight(1f).testTag("home_import_video_card"), false)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Editing workspace", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f))
                    WorkspaceModeToggle(mode = workspaceMode, onModeChange = onWorkspaceModeChange)
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Recent projects", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    TextButton(onClick = onOpenProjectsTab) { Text("View all") }
                }
                if (projects.isEmpty()) {
                    Text("Your saved edits will appear here.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(projects.sortedByDescending { it.updatedAtMs }.take(8), key = { it.id }) {
                            RecentProjectCard(it) { onOpenProject(it) }
                        }
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Photo & print", style = MaterialTheme.typography.titleLarge)
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
                    Column {
                        ToolRow("Passport & ID", "Document photo sizes", Icons.Default.Badge,
                            { onNavigateStudio(StudioDestination.PASSPORT_STUDIO) }, Modifier.testTag("home_passport_tile"))
                        ToolDivider()
                        ToolRow("Collage", "Arrange multiple photos", Icons.Default.GridView,
                            { onNavigateStudio(StudioDestination.COLLAGE_STUDIO) }, Modifier.testTag("home_collage_tile"))
                        ToolDivider()
                        ToolRow("Print & frame", "Paper, frame and PDF layouts", Icons.Default.Print,
                            { onNavigateStudio(StudioDestination.PRINT_STUDIO) }, Modifier.testTag("home_print_tile"))
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Play & convert", style = MaterialTheme.typography.titleLarge)
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
                    Column {
                        ToolRow("Media library", "Recent files, device media and folders", Icons.Outlined.FolderOpen,
                            { onNavigateStudio(StudioDestination.MEDIA_LIBRARY) }, Modifier.testTag("home_media_browser_tile"))
                        ToolDivider()
                        ToolRow("Video player", "Play and inspect video", Icons.Default.PlayCircle,
                            { onNavigateStudio(StudioDestination.VIDEO_PLAYER) }, Modifier.testTag("home_video_player_tile"))
                        ToolDivider()
                        ToolRow("Audio player", "Listen to local audio", Icons.Default.Headphones,
                            { onNavigateStudio(StudioDestination.AUDIO_PLAYER) }, Modifier.testTag("home_audio_player_tile"))
                        ToolDivider()
                        ToolRow("Extract audio", "Save audio from a video", Icons.Default.AudioFile,
                            { onNavigateStudio(StudioDestination.AUDIO_EXTRACTOR) }, Modifier.testTag("home_extractor_tile"))
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Try a sample", style = MaterialTheme.typography.titleLarge)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SamplePlateCard(R.drawable.img_sample_editorial, "Coastal", "Landscape",
                        { onOpenSamplePhoto("img_sample_editorial", "Coastal HDR Plate") }, Modifier.weight(1f).testTag("sample_coastal_card"))
                    SamplePlateCard(R.drawable.img_sample_portrait, "Portrait", "Retouch",
                        { onOpenSamplePhoto("img_sample_portrait", "Portrait Study Plate") }, Modifier.weight(1f).testTag("sample_portrait_card"))
                }
            }
        }
        item {
            ToolRow("Diagnostics", "Troubleshoot playback and editing", Icons.Default.Speed,
                { onNavigateStudio(StudioDestination.DIAGNOSTICS) }, Modifier.testTag("home_diagnostics_tile"))
        }
    }
}

@Composable
private fun CreateTile(title: String, action: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier, prominent: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick, modifier = modifier.heightIn(min = 120.dp), shape = MaterialTheme.shapes.large,
        color = if (prominent) colors.primaryContainer else colors.surfaceContainerHigh,
        contentColor = if (prominent) colors.onPrimaryContainer else colors.onSurface
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(28.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(action, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun ToolRow(title: String, detail: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().heightIn(min = 72.dp).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ToolDivider() {
    HorizontalDivider(modifier = Modifier.padding(start = 54.dp, end = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun SamplePlateCard(
    drawableRes: Int,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.aspectRatio(1.45f).clickable(onClick = onClick)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Image(painterResource(drawableRes), contentDescription = title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(modifier = Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)))))
            Column(modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = Color.White, maxLines = 1)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = Color(0xFFD0D0DC))
            }
        }
    }
}

@Composable
private fun RecentProjectCard(project: StudioProject, onClick: () -> Unit) {
    val context = LocalContext.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.width(152.dp).clickable(onClick = onClick)
    ) {
        Column {
            Box(modifier = Modifier.fillMaxWidth().height(88.dp).background(MaterialTheme.colorScheme.surfaceContainerLowest)) {
                val resId = project.sampleDrawableName?.let { context.resources.getIdentifier(it, "drawable", context.packageName) } ?: 0
                if (resId != 0) {
                    Image(painterResource(resId), contentDescription = project.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else if (project.sourceUri.isNotBlank()) {
                    AsyncImage(model = project.sourceUri, contentDescription = project.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Icon(if (project.kind == ProjectKind.VIDEO) Icons.Default.Videocam else Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.Center))
                }
                StudioBadge(
                    text = project.kind.label.uppercase(),
                    color = if (project.kind == ProjectKind.VIDEO) TrackVideoBlue else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                )
            }
            Column(modifier = Modifier.padding(8.dp)) {
                Text(project.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(project.formatTag, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

