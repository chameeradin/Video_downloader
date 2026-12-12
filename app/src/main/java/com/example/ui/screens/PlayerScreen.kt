package com.example.ui.screens

import android.net.Uri
import android.view.LayoutInflater
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.VidLoadApp
import com.example.data.local.DownloadEntity
import com.example.ui.components.MetadataChip
import com.example.ui.components.WavesFooter
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.ElectricBlue
import com.example.util.FormatUtils

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    downloadId: String?,
    previewUrl: String?,
    previewTitle: String?,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as VidLoadApp
    var entity by remember { mutableStateOf<DownloadEntity?>(null) }
    var resolvedUri by remember { mutableStateOf<Uri?>(previewUrl?.let { Uri.parse(it) }) }
    var title by remember { mutableStateOf(previewTitle ?: "Media Player") }

    LaunchedEffect(downloadId, previewUrl) {
        if (!downloadId.isNullOrBlank()) {
            val loaded = app.database.downloadDao().getById(downloadId)
            entity = loaded
            if (loaded != null) {
                title = loaded.title
                resolvedUri = app.storageExporter.resolvePlayableUri(loaded)
            }
        }
    }

    var playbackError by remember { mutableStateOf<String?>(null) }
    var retryCounter by remember { mutableIntStateOf(0) }

    val exoPlayer = remember {
        ExoPlayer.Builder(context).build().apply {
            addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    val causeMsg = error.cause?.message.orEmpty()
                    playbackError = if (error.cause is java.net.UnknownHostException ||
                        causeMsg.contains("UnknownHostException", ignoreCase = true)
                    ) {
                        "No network connection or host unreachable. Connect to the internet to stream remote previews, or play saved files offline."
                    } else {
                        error.localizedMessage ?: "Unable to play this media stream."
                    }
                }
            })
        }
    }

    LaunchedEffect(resolvedUri, retryCounter) {
        val uri = resolvedUri ?: return@LaunchedEffect
        playbackError = null
        val isRemote = uri.scheme.equals("http", true) || uri.scheme.equals("https", true)
        if (isRemote) {
            val connected = com.example.util.NetworkUtils.isNetworkConnected(context)
            val resolvable = connected && com.example.util.NetworkUtils.canResolveHost(uri.host)
            if (!connected || !resolvable) {
                playbackError = "No internet connection detected. Connect to a network to stream this preview, or play downloaded videos offline."
                return@LaunchedEffect
            }
        }
        exoPlayer.setMediaItem(MediaItem.fromUri(uri))
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    DisposableEffect(Unit) {
        onDispose { exoPlayer.release() }
    }

    BackHandler(onBack = onBack)

    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var speedMenuOpen by remember { mutableStateOf(false) }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }

    Scaffold(
        containerColor = Color.Black,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xCC070B14),
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Text(
                        text = title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium
                    )
                },
                actions = {
                    Box {
                        IconButton(onClick = { speedMenuOpen = true }) {
                            Icon(Icons.Rounded.Speed, contentDescription = "Playback speed")
                        }
                        DropdownMenu(
                            expanded = speedMenuOpen,
                            onDismissRequest = { speedMenuOpen = false }
                        ) {
                            listOf(0.5f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speed ->
                                DropdownMenuItem(
                                    text = { Text("${speed}x") },
                                    onClick = {
                                        playbackSpeed = speed
                                        exoPlayer.playbackParameters = PlaybackParameters(speed)
                                        speedMenuOpen = false
                                    }
                                )
                            }
                        }
                    }
                    IconButton(onClick = {
                        resizeMode = when (resizeMode) {
                            AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                            AspectRatioFrameLayout.RESIZE_MODE_FILL -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                        }
                    }) {
                        Icon(Icons.Rounded.AspectRatio, contentDescription = "Toggle aspect ratio")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(Color.Black)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                if (playbackError != null) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Text(
                            text = playbackError ?: "Playback error",
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Button(onClick = {
                            playbackError = null
                            retryCounter++
                        }) {
                            Text("Retry Playback")
                        }
                    }
                } else if (resolvedUri != null) {
                    AndroidView(
                        factory = { ctx ->
                            (LayoutInflater.from(ctx).inflate(
                                R.layout.vidload_player_view,
                                null,
                                false
                            ) as PlayerView).apply {
                                player = exoPlayer
                                useController = true
                                this.resizeMode = resizeMode
                            }
                        },
                        update = { view ->
                            view.resizeMode = resizeMode
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text("Media file unavailable", color = Color.White)
                }
            }

            entity?.let { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF0B101D))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MetadataChip(item.resolutionLabel, ElectricBlue)
                    FormatUtils.formatFrameRate(item.frameRate)?.let { MetadataChip(it, CyanAccent) }
                    MetadataChip(item.formatExtension.uppercase(), CyanAccent)
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "${playbackSpeed}x",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White
                    )
                }
            }

            WavesFooter(modifier = Modifier.background(Color(0xFF070B14)))
        }
    }
}
