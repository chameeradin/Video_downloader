package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.MediaInspectionResult
import com.example.domain.model.MediaTrackOption
import com.example.ui.components.MediaThumbnail
import com.example.ui.components.MetadataChip
import com.example.ui.components.QualitySelectionSheet
import com.example.ui.components.SectionTitle
import com.example.ui.components.WavesFooter
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralError
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.TealSuccess
import com.example.ui.viewmodel.HomeViewModel
import com.example.util.FormatUtils

private data class SamplePublicMedia(
    val label: String,
    val tag: String,
    val url: String
)

private val samplePublicLinks = listOf(
    SamplePublicMedia(
        label = "Big Buck Bunny (MP4)",
        tag = "720p MP4",
        url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4"
    ),
    SamplePublicMedia(
        label = "Elephants Dream (MP4)",
        tag = "Direct Video",
        url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4"
    ),
    SamplePublicMedia(
        label = "Mux HLS Stream (M3U8)",
        tag = "Adaptive HLS",
        url = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8"
    )
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onNavigateToDownloads: () -> Unit,
    onNavigateToBrowser: (String?) -> Unit,
    onPreviewMedia: (url: String, title: String) -> Unit
) {
    val urlInput by viewModel.urlInput.collectAsStateWithLifecycle()
    val inspection by viewModel.inspectionResult.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val activeCount by viewModel.activeCount.collectAsStateWithLifecycle()
    val completedCount by viewModel.completedCount.collectAsStateWithLifecycle()
    val totalSavedBytes by viewModel.totalSavedBytes.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()

    val clipboard = LocalClipboardManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var showQualitySheet by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                HeroBannerCard(
                    activeCount = activeCount,
                    completedCount = completedCount,
                    totalSavedBytes = totalSavedBytes,
                    onViewQueue = onNavigateToDownloads
                )
            }

            item {
                AnimatedVisibility(visible = statusBanner != null) {
                    statusBanner?.let { msg ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = TealSuccess.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, TealSuccess.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = TealSuccess)
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = {
                                    viewModel.dismissBanner()
                                    onNavigateToDownloads()
                                }) {
                                    Text("Queue")
                                }
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SectionTitle(
                            title = stringResource(R.string.home_headline),
                            subtitle = stringResource(R.string.home_subtitle)
                        )

                        OutlinedTextField(
                            value = urlInput,
                            onValueChange = viewModel::updateUrlInput,
                            placeholder = { Text(stringResource(R.string.url_input_hint)) },
                            leadingIcon = {
                                Icon(Icons.Rounded.Link, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            },
                            trailingIcon = {
                                if (urlInput.isNotEmpty()) {
                                    IconButton(
                                        onClick = viewModel::clearInput,
                                        modifier = Modifier.testTag("clear_url_button")
                                    ) {
                                        Icon(Icons.Rounded.Clear, contentDescription = stringResource(R.string.action_clear))
                                    }
                                }
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Search
                            ),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    keyboard?.hide()
                                    viewModel.analyzeUrl()
                                }
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("url_input_field")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val clipText = clipboard.getText()?.text
                                    if (!clipText.isNullOrBlank()) {
                                        val url = FormatUtils.extractFirstUrl(clipText) ?: clipText
                                        viewModel.updateUrlInput(url)
                                        viewModel.analyzeUrl(url)
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("paste_url_button")
                            ) {
                                Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.action_paste))
                            }

                            Button(
                                onClick = {
                                    keyboard?.hide()
                                    viewModel.analyzeUrl()
                                },
                                enabled = urlInput.isNotBlank() && inspection !is MediaInspectionResult.Loading,
                                modifier = Modifier
                                    .weight(1.4f)
                                    .height(48.dp)
                                    .testTag("analyze_url_button")
                            ) {
                                Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.action_analyze))
                            }
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Quick-Try Public Streams",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(samplePublicLinks) { sample ->
                            AssistChip(
                                onClick = { viewModel.analyzeUrl(sample.url) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = CyanAccent
                                    )
                                },
                                label = { Text("${sample.label} • ${sample.tag}") }
                            )
                        }
                    }
                }
            }

            item {
                when (val state = inspection) {
                    is MediaInspectionResult.Idle -> {
                        IdleCapabilitiesCard(onOpenBrowser = { onNavigateToBrowser(null) })
                    }

                    is MediaInspectionResult.Loading -> {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(28.dp),
                                    strokeWidth = 3.dp
                                )
                                Spacer(Modifier.width(16.dp))
                                Column {
                                    Text("Inspecting Media Source…", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = state.url,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    is MediaInspectionResult.UnsupportedPlatform -> {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = AmberWarning.copy(alpha = 0.08f)),
                            border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.45f)),
                            modifier = Modifier.testTag("unsupported_platform_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Policy, contentDescription = null, tint = AmberWarning)
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "${state.platformName} • Restricted",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = AmberWarning
                                    )
                                }
                                Text(state.reason, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = state.recommendation,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    is MediaInspectionResult.Error -> {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = CoralError.copy(alpha = 0.08f)),
                            border = BorderStroke(1.dp, CoralError.copy(alpha = 0.45f)),
                            modifier = Modifier.testTag("inspection_error_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = CoralError)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Could Not Detect Media", style = MaterialTheme.typography.titleMedium, color = CoralError)
                                }
                                Text(state.message, style = MaterialTheme.typography.bodyMedium)
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedButton(onClick = { viewModel.analyzeUrl(state.url) }) {
                                        Text("Retry")
                                    }
                                    FilledTonalButton(onClick = { onNavigateToBrowser(state.url) }) {
                                        Text("Open In-App Browser")
                                    }
                                }
                            }
                        }
                    }

                    is MediaInspectionResult.Supported -> {
                        SupportedMediaResultCard(
                            result = state,
                            onPreview = { track -> onPreviewMedia(track.sourceUrl, state.title) },
                            onConfigureDownload = { showQualitySheet = true }
                        )
                    }
                }
            }

            item {
                WavesFooter()
            }
        }
    }

    val supportedState = inspection as? MediaInspectionResult.Supported
    if (showQualitySheet && supportedState != null) {
        QualitySelectionSheet(
            inspection = supportedState,
            userSettings = settings,
            onDismiss = { showQualitySheet = false },
            onPreviewTrack = { track ->
                showQualitySheet = false
                onPreviewMedia(track.sourceUrl, supportedState.title)
            },
            onStartDownload = { config ->
                showQualitySheet = false
                viewModel.startDownload(config)
            }
        )
    }
}

@Composable
private fun HeroBannerCard(
    activeCount: Int,
    completedCount: Int,
    totalSavedBytes: Long,
    onViewQueue: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Image(
                painter = painterResource(id = R.drawable.img_hero_banner),
                contentDescription = "Vid Load banner background",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                Color(0xEC070B14),
                                Color(0xCC0A1224),
                                Color(0x700B142B)
                            )
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White
                        )
                        Text(
                            text = "Direct, HLS & DASH Media Engine",
                            style = MaterialTheme.typography.bodySmall,
                            color = CyanAccent
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ElectricBlue.copy(alpha = 0.25f),
                        border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.4f)),
                        modifier = Modifier.clickable(onClick = onViewQueue)
                    ) {
                        Text(
                            text = if (activeCount > 0) "$activeCount Active" else "Queue Ready",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StatMiniPill("Active", activeCount.toString(), Modifier.weight(1f))
                    StatMiniPill("Saved", completedCount.toString(), Modifier.weight(1f))
                    StatMiniPill("Volume", FormatUtils.formatBytes(totalSavedBytes), Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun StatMiniPill(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = Color(0x990D162B),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.1f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = Color(0xFFA7B8DA))
            Text(value, style = MaterialTheme.typography.titleSmall, color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SupportedMediaResultCard(
    result: MediaInspectionResult.Supported,
    onPreview: (MediaTrackOption) -> Unit,
    onConfigureDownload: () -> Unit
) {
    val leadTrack = result.tracks.first()
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.5f)),
        modifier = Modifier.testTag("supported_media_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MediaThumbnail(
                    localPath = null,
                    remoteUrl = result.thumbnailUrl,
                    isAudio = leadTrack.isAudioOnly,
                    modifier = Modifier.size(width = 96.dp, height = 64.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = result.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        MetadataChip("${result.tracks.size} stream(s)", ElectricBlue)
                        MetadataChip(leadTrack.resolutionLabel, CyanAccent)
                        FormatUtils.formatFrameRate(leadTrack.frameRate)?.let {
                            MetadataChip(it, TealSuccess)
                        }
                        leadTrack.contentLengthBytes?.let {
                            MetadataChip(FormatUtils.formatBytes(it), TealSuccess)
                        }
                    }
                }
            }

            result.notice?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { onPreview(leadTrack) },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("preview_media_button")
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_preview))
                }
                Button(
                    onClick = onConfigureDownload,
                    modifier = Modifier
                        .weight(1.4f)
                        .height(48.dp)
                        .testTag("configure_download_button")
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_download))
                }
            }
        }
    }
}

@Composable
private fun IdleCapabilitiesCard(onOpenBrowser: () -> Unit) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Supported Sources & Media3 Engine", style = MaterialTheme.typography.titleSmall)
            Text(
                text = "• Public direct links (MP4, MOV, MKV, WEBM, 3GP, MP3, M4A, AAC)\n" +
                    "• Public social media posts, OpenGraph & HTML5 video pages\n" +
                    "• Unencrypted adaptive HLS (.m3u8) & MPEG-DASH (.mpd) manifests\n" +
                    "• In-app Browser stream detector & Android Share Sheet integration",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(
                onClick = onOpenBrowser,
                modifier = Modifier.clip(RoundedCornerShape(10.dp))
            ) {
                Text("Open In-App Browser →")
            }
        }
    }
}
