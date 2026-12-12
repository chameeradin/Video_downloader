package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.AudioMode
import com.example.domain.model.DownloadEngineMode
import com.example.domain.model.DownloadRequestConfig
import com.example.domain.model.MediaInspectionResult
import com.example.domain.model.MediaTrackOption
import com.example.domain.model.OutputContainerFormat
import com.example.domain.model.StorageLocationType
import com.example.domain.model.UserSettings
import com.example.util.FormatUtils

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QualitySelectionSheet(
    inspection: MediaInspectionResult.Supported,
    userSettings: UserSettings,
    onDismiss: () -> Unit,
    onPreviewTrack: (MediaTrackOption) -> Unit,
    onStartDownload: (DownloadRequestConfig) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTrack by remember(inspection) { mutableStateOf(inspection.tracks.first()) }
    var customTitle by remember(inspection) { mutableStateOf(inspection.title) }
    var audioMode by remember(selectedTrack) {
        mutableStateOf(if (selectedTrack.isAudioOnly) AudioMode.AUDIO_ONLY else AudioMode.STANDARD)
    }
    var selectedFormat by remember(selectedTrack, audioMode) {
        mutableStateOf(
            when (audioMode) {
                AudioMode.AUDIO_ONLY -> {
                    if (selectedTrack.extension == "mp3") OutputContainerFormat.MP3
                    else OutputContainerFormat.M4A
                }
                AudioMode.MUTED -> OutputContainerFormat.MP4
                AudioMode.STANDARD -> OutputContainerFormat.ORIGINAL
            }
        )
    }
    var engineMode by remember { mutableStateOf(userSettings.preferredEngine) }
    var storageType by remember { mutableStateOf(userSettings.storageLocationType) }

    val availableFormats = remember(selectedTrack, audioMode) {
        when (audioMode) {
            AudioMode.AUDIO_ONLY -> {
                if (selectedTrack.extension == "mp3") {
                    listOf(OutputContainerFormat.MP3, OutputContainerFormat.M4A)
                } else if (selectedTrack.extension == "aac") {
                    listOf(OutputContainerFormat.AAC, OutputContainerFormat.M4A)
                } else {
                    listOf(OutputContainerFormat.M4A)
                }
            }
            AudioMode.MUTED -> listOf(OutputContainerFormat.MP4)
            AudioMode.STANDARD -> {
                val nativeFmt = OutputContainerFormat.entries.firstOrNull {
                    it.extension.equals(selectedTrack.extension, ignoreCase = true)
                }
                buildList {
                    add(OutputContainerFormat.ORIGINAL)
                    if (nativeFmt != null && nativeFmt != OutputContainerFormat.ORIGINAL) {
                        add(nativeFmt)
                    }
                    if (!selectedTrack.isAudioOnly) {
                        if (OutputContainerFormat.MP4 !in this) add(OutputContainerFormat.MP4)
                        if (OutputContainerFormat.WEBM !in this) add(OutputContainerFormat.WEBM)
                    }
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Configure Download",
                style = MaterialTheme.typography.headlineSmall
            )

            OutlinedTextField(
                value = customTitle,
                onValueChange = { customTitle = it },
                label = { Text("File Title") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sheet_title_input")
            )

            SectionTitle(
                title = "Detected Quality & Streams",
                subtitle = "Select available resolution, frame rate, or stream variant"
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                inspection.tracks.forEach { track ->
                    val isSelected = track.id == selectedTrack.id
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedTrack = track },
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = track.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    MetadataChip(track.resolutionLabel, MaterialTheme.colorScheme.primary)
                                    FormatUtils.formatFrameRate(track.frameRate)?.let {
                                        MetadataChip(it, MaterialTheme.colorScheme.secondary)
                                    }
                                    track.contentLengthBytes?.let {
                                        MetadataChip(FormatUtils.formatBytes(it), MaterialTheme.colorScheme.tertiary)
                                    }
                                    FormatUtils.formatBitrate(track.bitrateBps)?.let {
                                        MetadataChip(it, MaterialTheme.colorScheme.secondary)
                                    }
                                    MetadataChip(track.extension.uppercase(), MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }

            SectionTitle(title = "Audio & Processing Mode")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AudioMode.entries.forEach { mode ->
                    if (!selectedTrack.isAudioOnly || mode == AudioMode.AUDIO_ONLY) {
                        FilterChip(
                            selected = audioMode == mode,
                            onClick = { audioMode = mode },
                            label = { Text(mode.label) }
                        )
                    }
                }
            }

            SectionTitle(
                title = "Output Container",
                subtitle = if (audioMode == AudioMode.AUDIO_ONLY) {
                    "Extracted on-device via Jetpack Media3 Transformer"
                } else {
                    "Native container or Media3 transcoding"
                }
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                availableFormats.forEach { fmt ->
                    FilterChip(
                        selected = selectedFormat == fmt,
                        onClick = { selectedFormat = fmt },
                        label = { Text(fmt.label) }
                    )
                }
            }

            SectionTitle(title = "Download Engine")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DownloadEngineMode.entries.forEach { mode ->
                    val enabled = !(mode == DownloadEngineMode.ANDROID_DOWNLOAD_MANAGER &&
                        (selectedTrack.isAdaptiveStream || audioMode != AudioMode.STANDARD))
                    FilterChip(
                        selected = engineMode == mode && enabled,
                        enabled = enabled,
                        onClick = { engineMode = mode },
                        label = { Text(mode.label) }
                    )
                }
            }

            SectionTitle(title = "Save Destination")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StorageLocationType.entries.forEach { loc ->
                    val enabled = loc != StorageLocationType.CUSTOM_SAF_FOLDER || !userSettings.customFolderUri.isNullOrBlank()
                    FilterChip(
                        selected = storageType == loc,
                        enabled = enabled,
                        onClick = { storageType = loc },
                        label = { Text(loc.label) }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = { onPreviewTrack(selectedTrack) },
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("sheet_preview_button")
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Preview")
                }
                Button(
                    onClick = {
                        onStartDownload(
                            DownloadRequestConfig(
                                title = customTitle.ifBlank { inspection.title },
                                sourceUrl = selectedTrack.sourceUrl,
                                pageUrl = inspection.pageUrl,
                                thumbnailUrl = inspection.thumbnailUrl,
                                track = selectedTrack,
                                audioMode = audioMode,
                                targetFormat = selectedFormat,
                                engineMode = engineMode,
                                storageLocationType = storageType
                            )
                        )
                    },
                    modifier = Modifier
                        .weight(1.4f)
                        .height(50.dp)
                        .testTag("sheet_start_download_button")
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Download")
                }
            }

            WavesFooter()
        }
    }
}
