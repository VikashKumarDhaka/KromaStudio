package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.DeviceCapabilities
import com.example.model.ProjectKind
import com.example.model.StudioDestination
import com.example.model.StudioProject
import com.example.model.WorkspaceMode
import com.example.ui.components.StudioBadge
import com.example.ui.components.WorkspaceModeToggle
import com.example.ui.theme.TrackAudioEmerald
import com.example.ui.theme.TrackCaptionViolet
import com.example.ui.theme.TrackOverlayCyan
import com.example.ui.theme.TrackVideoBlue

@Composable
fun HomeScreen(
    projects: List<StudioProject>,
    capabilities: DeviceCapabilities,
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
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Restrained, precision studio header bar
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_kroma_studio_fg),
                        contentDescription = stringResource(R.string.cd_app_logo),
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(6.dp))
                    )
                    Column {
                        Text("KROMA STUDIO", style = MaterialTheme.typography.titleMedium)
                        Text("Offline Multimedia Suite", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                WorkspaceModeToggle(mode = workspaceMode, onModeChange = onWorkspaceModeChange)
            }
        }

        // Crash Recovery Banner (only when dirty draft exists)
        if (crashRecoveryProject != null) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.Restore, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Recover Draft", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text(crashRecoveryProject.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f))
                        }
                        TextButton(onClick = onDismissRecovery) { Text("Dismiss") }
                        Button(onClick = onRestoreRecovery, modifier = Modifier.testTag("restore_recovery_button")) { Text("Resume") }
                    }
                }
            }
        }

        // Primary Editing Launchers (2-column compact precision tiles)
        item {
            Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Create & Edit", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StudioTile(
                        title = "Photo Studio",
                        subtitle = "RAW, Curves, HSL, Layers",
                        icon = Icons.Default.PhotoLibrary,
                        accent = MaterialTheme.colorScheme.primary,
                        onClick = onImportPhotoClick,
                        modifier = Modifier.weight(1f).testTag("home_import_photo_card")
                    )
                    StudioTile(
                        title = "Video Studio",
                        subtitle = "Timeline, LUT, SRT, EQ",
                        icon = Icons.Default.MovieCreation,
                        accent = TrackVideoBlue,
                        onClick = onImportVideoClick,
                        modifier = Modifier.weight(1f).testTag("home_import_video_card")
                    )
                }
            }
        }

        // Specialized Photo & Print Tools (3-column compact grid)
        item {
            Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Imaging & Print", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompactToolTile("Passport / ID", Icons.Default.Badge, MaterialTheme.colorScheme.primary, { onNavigateStudio(StudioDestination.PASSPORT_STUDIO) }, Modifier.weight(1f).testTag("home_passport_tile"))
                    CompactToolTile("Collage", Icons.Default.GridView, TrackOverlayCyan, { onNavigateStudio(StudioDestination.COLLAGE_STUDIO) }, Modifier.weight(1f).testTag("home_collage_tile"))
                    CompactToolTile("Print & PDF", Icons.Default.Print, TrackCaptionViolet, { onNavigateStudio(StudioDestination.PRINT_STUDIO) }, Modifier.weight(1f).testTag("home_print_tile"))
                }
            }
        }

        // Playback & Audio Conversion Tools (3-column compact grid)
        item {
            Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Players & Conversion", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompactToolTile("Video Player", Icons.Default.PlayCircle, TrackVideoBlue, { onNavigateStudio(StudioDestination.VIDEO_PLAYER) }, Modifier.weight(1f).testTag("home_video_player_tile"))
                    CompactToolTile("Audio Player", Icons.Default.Headphones, TrackAudioEmerald, { onNavigateStudio(StudioDestination.AUDIO_PLAYER) }, Modifier.weight(1f).testTag("home_audio_player_tile"))
                    CompactToolTile("Extract Audio", Icons.Default.AudioFile, MaterialTheme.colorScheme.primary, { onNavigateStudio(StudioDestination.AUDIO_EXTRACTOR) }, Modifier.weight(1f).testTag("home_extractor_tile"))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompactToolTile("Media Browser & Folders", Icons.Outlined.FolderOpen, MaterialTheme.colorScheme.secondary, { onNavigateStudio(StudioDestination.MEDIA_LIBRARY) }, Modifier.weight(1f).testTag("home_media_browser_tile"))
                    CompactToolTile("Diagnostics & Logs", Icons.Default.Speed, MaterialTheme.colorScheme.tertiary, { onNavigateStudio(StudioDestination.DIAGNOSTICS) }, Modifier.weight(1f).testTag("home_diagnostics_tile"))
                }
            }
        }

        // Quick Reference Plates
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Reference Plates", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SamplePlateCard(
                        drawableRes = R.drawable.img_sample_editorial,
                        title = "Coastal HDR",
                        subtitle = "Curves & LUTs",
                        onClick = { onOpenSamplePhoto("img_sample_editorial", "Coastal HDR Plate") },
                        modifier = Modifier.weight(1f).testTag("sample_coastal_card")
                    )
                    SamplePlateCard(
                        drawableRes = R.drawable.img_sample_portrait,
                        title = "Studio Portrait",
                        subtitle = "ID & Retouch",
                        onClick = { onOpenSamplePhoto("img_sample_portrait", "Portrait Study Plate") },
                        modifier = Modifier.weight(1f).testTag("sample_portrait_card")
                    )
                }
            }
        }

        // Recent Projects Strip
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Recent Projects", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = onOpenProjectsTab) {
                        Text("Library (${projects.size})")
                    }
                }
                if (projects.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Outlined.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("No saved projects yet", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(projects.take(8), key = { it.id }) { proj ->
                            RecentProjectCard(project = proj, onClick = { onOpenProject(proj) })
                        }
                    }
                }
            }
        }

        // Compact Hardware Diagnostics Strip
        item {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.Speed, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                        Text("Device Engine", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.weight(1f))
                        Icon(Icons.Outlined.VerifiedUser, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.tertiary)
                        Text("Offline · No Watermark", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        DiagnosticStat("Video Max", "${capabilities.maxVideoWidth}×${capabilities.maxVideoHeight}")
                        DiagnosticStat("Codecs", if (capabilities.supportsHevcEncode) (if (capabilities.supportsHdr) "HEVC HDR" else "HEVC / AVC") else "H.264")
                        DiagnosticStat("Free Space", "%.1f GB".format(capabilities.availableStorageGb))
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.42f)),
        modifier = modifier.height(92.dp).clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun CompactToolTile(
    title: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.height(74.dp).clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(8.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
            Spacer(Modifier.height(6.dp))
            Text(title, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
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

@Composable
private fun DiagnosticStat(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
    }
}
