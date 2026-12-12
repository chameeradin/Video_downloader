package com.example.ui.screens

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.DownloadEntity
import com.example.domain.model.AudioMode
import com.example.domain.model.DownloadStatus
import com.example.ui.components.MediaThumbnail
import com.example.ui.components.MetadataChip
import com.example.ui.components.StatusPill
import com.example.ui.components.WavesFooter
import com.example.ui.theme.CoralError
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.ElectricBlue
import com.example.ui.viewmodel.DownloadFilter
import com.example.ui.viewmodel.DownloadsViewModel
import com.example.util.FormatUtils

@Composable
fun DownloadsScreen(
    viewModel: DownloadsViewModel,
    onPlayMedia: (downloadId: String) -> Unit
) {
    val items by viewModel.items.collectAsStateWithLifecycle()
    val activeFilter by viewModel.filter.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val context = LocalContext.current

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Downloads & History", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        text = "${items.size} item(s)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(
                    onClick = viewModel::clearHistory,
                    modifier = Modifier.testTag("clear_history_button")
                ) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Clear History")
                }
            }

            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = searchQuery,
                onValueChange = viewModel::setSearchQuery,
                placeholder = { Text("Search downloads…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("downloads_search_input")
            )

            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(DownloadFilter.entries) { filter ->
                    FilterChip(
                        selected = activeFilter == filter,
                        onClick = { viewModel.setFilter(filter) },
                        label = { Text(filter.label) }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            if (items.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DownloadDone,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(56.dp)
                        )
                        Text("No downloads in this view", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Paste a video URL on Home or browse open media sites to queue your first download.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(items, key = { it.id }) { entity ->
                        DownloadItemCard(
                            entity = entity,
                            onPlay = { onPlayMedia(entity.id) },
                            onPause = { viewModel.pause(entity.id) },
                            onResumeOrRetry = { viewModel.resumeOrRetry(entity.id) },
                            onCancel = { viewModel.cancel(entity.id) },
                            onDelete = { viewModel.delete(entity) },
                            onExtractAudio = { viewModel.extractAudio(entity) },
                            onMuteVideo = { viewModel.muteVideo(entity) },
                            onShare = {
                                val intent = viewModel.storageExporter.createShareIntent(entity)
                                if (intent != null) {
                                    context.startActivity(Intent.createChooser(intent, "Share Media"))
                                } else {
                                    Toast.makeText(context, "File unavailable to share", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onOpenExternal = {
                                val intent = viewModel.storageExporter.createOpenWithIntent(entity)
                                if (intent != null) {
                                    runCatching { context.startActivity(intent) }
                                        .onFailure {
                                            Toast.makeText(context, "No external app found for this format", Toast.LENGTH_SHORT).show()
                                        }
                                }
                            }
                        )
                    }
                    item { WavesFooter() }
                }
            }

            if (items.isEmpty()) {
                WavesFooter()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DownloadItemCard(
    entity: DownloadEntity,
    onPlay: () -> Unit,
    onPause: () -> Unit,
    onResumeOrRetry: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onExtractAudio: () -> Unit,
    onMuteVideo: () -> Unit,
    onShare: () -> Unit,
    onOpenExternal: () -> Unit
) {
    val status = entity.downloadStatus
    var menuExpanded by remember { mutableStateOf(false) }
    val isAudio = entity.audioModeEnum == AudioMode.AUDIO_ONLY ||
        entity.formatExtension in setOf("mp3", "m4a", "aac")

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("download_card_${entity.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MediaThumbnail(
                    localPath = entity.localThumbnailPath,
                    remoteUrl = entity.thumbnailUrl,
                    isAudio = isAudio,
                    modifier = Modifier.size(width = 86.dp, height = 58.dp)
                )

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = entity.title,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(6.dp))
                        StatusPill(status)
                    }
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        MetadataChip(entity.resolutionLabel, ElectricBlue)
                        FormatUtils.formatFrameRate(entity.frameRate)?.let {
                            MetadataChip(it, CyanAccent)
                        }
                        MetadataChip(entity.formatExtension.uppercase(), MaterialTheme.colorScheme.secondary)
                        if (entity.totalBytes > 0L) {
                            MetadataChip(FormatUtils.formatBytes(entity.totalBytes), MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            if (status == DownloadStatus.DOWNLOADING || status == DownloadStatus.PROCESSING || status == DownloadStatus.PAUSED || status == DownloadStatus.QUEUED) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (entity.totalBytes > 0L && status != DownloadStatus.QUEUED) {
                        LinearProgressIndicator(
                            progress = { entity.progressFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val sizeProgress = if (entity.totalBytes > 0L) {
                            "${FormatUtils.formatBytes(entity.downloadedBytes)} / ${FormatUtils.formatBytes(entity.totalBytes)}"
                        } else {
                            FormatUtils.formatBytes(entity.downloadedBytes)
                        }
                        Text(
                            text = sizeProgress,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val telemetry = when (status) {
                            DownloadStatus.DOWNLOADING -> "${FormatUtils.formatSpeed(entity.speedBytesPerSec)} • ETA ${FormatUtils.formatEta(entity.etaSeconds)}"
                            DownloadStatus.PROCESSING -> "Media3 Processing…"
                            DownloadStatus.PAUSED -> "Paused (Resumable)"
                            else -> "Waiting in Queue"
                        }
                        Text(
                            text = telemetry,
                            style = MaterialTheme.typography.labelSmall,
                            color = CyanAccent
                        )
                    }
                }
            }

            entity.errorMessage?.takeIf { status == DownloadStatus.FAILED }?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = CoralError
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (status) {
                    DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> {
                        OutlinedButton(onClick = onPause, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Pause")
                        }
                        OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Cancel")
                        }
                    }

                    DownloadStatus.PROCESSING -> {
                        OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Cancel Processing")
                        }
                    }

                    DownloadStatus.PAUSED, DownloadStatus.FAILED, DownloadStatus.CANCELLED -> {
                        OutlinedButton(onClick = onResumeOrRetry, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (status == DownloadStatus.PAUSED) "Resume" else "Retry")
                        }
                        IconButton(onClick = onDelete) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete item", tint = CoralError)
                        }
                    }

                    DownloadStatus.COMPLETED -> {
                        OutlinedButton(onClick = onPlay, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Play")
                        }
                        IconButton(onClick = onShare) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share media")
                        }
                        Box {
                            IconButton(onClick = { menuExpanded = true }) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = "More actions")
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Open With…") },
                                    leadingIcon = { Icon(Icons.Rounded.OpenInNew, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onOpenExternal()
                                    }
                                )
                                if (!isAudio) {
                                    DropdownMenuItem(
                                        text = { Text("Extract Audio (M4A)") },
                                        leadingIcon = { Icon(Icons.Rounded.Audiotrack, contentDescription = null) },
                                        onClick = {
                                            menuExpanded = false
                                            onExtractAudio()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Create Muted Copy") },
                                        leadingIcon = { Icon(Icons.Rounded.VolumeOff, contentDescription = null) },
                                        onClick = {
                                            menuExpanded = false
                                            onMuteVideo()
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Delete File", color = CoralError) },
                                    leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = CoralError) },
                                    onClick = {
                                        menuExpanded = false
                                        onDelete()
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
