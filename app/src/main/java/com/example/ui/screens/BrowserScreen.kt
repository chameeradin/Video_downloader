package com.example.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.network.UrlSecurityValidator
import com.example.domain.model.MediaInspectionResult
import com.example.domain.model.MediaTrackOption
import com.example.ui.components.MetadataChip
import com.example.ui.components.QualitySelectionSheet
import com.example.ui.components.WavesFooter
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.ElectricBlue
import com.example.ui.viewmodel.BrowserViewModel
import org.json.JSONArray
import org.json.JSONTokener

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen(
    viewModel: BrowserViewModel,
    onPreviewMedia: (url: String, title: String) -> Unit,
    onDownloadQueued: () -> Unit
) {
    val currentUrl by viewModel.currentUrl.collectAsStateWithLifecycle()
    val addressInput by viewModel.addressInput.collectAsStateWithLifecycle()
    val pageTitle by viewModel.pageTitle.collectAsStateWithLifecycle()
    val progress by viewModel.loadProgress.collectAsStateWithLifecycle()
    val sniffedTracks by viewModel.sniffedTracks.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val restrictedNotice by viewModel.restrictedNotice.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    var showDetectedSheet by remember { mutableStateOf(false) }
    var activeTrackConfig by remember { mutableStateOf<MediaTrackOption?>(null) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }

    val webView = remember {
        WebView(context).apply {
            this.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                setSupportMultipleWindows(!settings.browserBlockPopups)
                mediaPlaybackRequiresUserGesture = true
            }
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    viewModel.onProgressChanged(newProgress)
                }

                override fun onReceivedTitle(view: WebView?, title: String?) {
                    if (!title.isNullOrBlank()) viewModel.onPageTitleChanged(title)
                }
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val target = request?.url?.toString()
                    return !UrlSecurityValidator.isSafeWebViewNavigation(target)
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    if (!url.isNullOrBlank()) viewModel.onPageStarted(url)
                    canGoBack = view?.canGoBack() == true
                    canGoForward = view?.canGoForward() == true
                }

                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    val reqUrl = request?.url?.toString()
                    if (!reqUrl.isNullOrBlank()) {
                        viewModel.onMediaSniffed(reqUrl, request.requestHeaders["Accept"])
                    }
                    return super.shouldInterceptRequest(view, request)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    canGoBack = view?.canGoBack() == true
                    canGoForward = view?.canGoForward() == true
                    val script = """
                        (function() {
                            var urls = [];
                            document.querySelectorAll('video, video source, audio, audio source').forEach(function(el) {
                                var src = el.currentSrc || el.src;
                                if (src && src.startsWith('http')) urls.push(src);
                            });
                            return JSON.stringify(urls);
                        })();
                    """.trimIndent()
                    view?.evaluateJavascript(script) { rawJson ->
                        runCatching {
                            if (rawJson.isNullOrBlank() || rawJson == "null") return@runCatching
                            val parsed = JSONTokener(rawJson).nextValue()
                            val arr = when (parsed) {
                                is String -> JSONArray(parsed)
                                is JSONArray -> parsed
                                else -> return@runCatching
                            }
                            for (i in 0 until arr.length()) {
                                viewModel.onMediaSniffed(arr.getString(i))
                            }
                        }
                    }
                }
            }
            loadUrl(currentUrl)
        }
    }

    DisposableEffect(Unit) {
        onDispose { webView.destroy() }
    }

    androidx.compose.runtime.LaunchedEffect(currentUrl) {
        if (currentUrl.isNotBlank() && webView.url != currentUrl) {
            webView.loadUrl(currentUrl)
        }
    }

    BackHandler(enabled = canGoBack) {
        webView.goBack()
    }

    val isBookmarked = bookmarks.any { it.url == currentUrl }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Surface(color = MaterialTheme.colorScheme.surface) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = { if (webView.canGoBack()) webView.goBack() },
                            enabled = canGoBack
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                        IconButton(
                            onClick = { if (webView.canGoForward()) webView.goForward() },
                            enabled = canGoForward
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Forward")
                        }
                        OutlinedTextField(
                            value = addressInput,
                            onValueChange = viewModel::onAddressInputChanged,
                            singleLine = true,
                            placeholder = { Text("Enter URL or search…") },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(
                                onGo = {
                                    keyboard?.hide()
                                    val dest = viewModel.navigateTo(addressInput)
                                    webView.loadUrl(dest)
                                }
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("browser_address_input")
                        )
                        IconButton(onClick = { webView.reload() }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Reload page")
                        }
                        IconButton(onClick = viewModel::toggleBookmark) {
                            Icon(
                                imageVector = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                contentDescription = "Toggle bookmark",
                                tint = if (isBookmarked) ElectricBlue else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(bookmarks, key = { it.url }) { bookmark ->
                            AssistChip(
                                onClick = {
                                    val dest = viewModel.navigateTo(bookmark.url)
                                    webView.loadUrl(dest)
                                },
                                label = { Text(bookmark.title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                    }
                }
            }

            if (progress in 1..99) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            AnimatedVisibility(visible = restrictedNotice != null) {
                restrictedNotice?.let { notice ->
                    Surface(
                        color = AmberWarning.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Policy, contentDescription = null, tint = AmberWarning)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "${notice.platformName}: Media extraction is disabled to respect platform terms and DRM protections.",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            AndroidView(
                factory = { webView },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            )

            WavesFooter()
        }

        if (sniffedTracks.isNotEmpty() && restrictedNotice == null) {
            ExtendedFloatingActionButton(
                onClick = { showDetectedSheet = true },
                icon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                text = { Text("Detected Media (${sniffedTracks.size})") },
                containerColor = ElectricBlue,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 52.dp)
                    .testTag("detected_media_fab")
            )
        }
    }

    if (showDetectedSheet) {
        ModalBottomSheet(onDismissRequest = { showDetectedSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Detected Page Media", style = MaterialTheme.typography.headlineSmall)
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(sniffedTracks, key = { it.id }) { track ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showDetectedSheet = false
                                    activeTrackConfig = track
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(track.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Spacer(Modifier.height(4.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        MetadataChip(track.resolutionLabel, ElectricBlue)
                                        MetadataChip(track.extension.uppercase(), CyanAccent)
                                    }
                                }
                                IconButton(onClick = {
                                    showDetectedSheet = false
                                    onPreviewMedia(track.sourceUrl, track.title)
                                }) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Preview")
                                }
                                IconButton(onClick = {
                                    showDetectedSheet = false
                                    activeTrackConfig = track
                                }) {
                                    Icon(Icons.Rounded.Download, contentDescription = "Configure download", tint = ElectricBlue)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    activeTrackConfig?.let { chosenTrack ->
        QualitySelectionSheet(
            inspection = MediaInspectionResult.Supported(
                pageUrl = currentUrl,
                title = pageTitle,
                thumbnailUrl = null,
                tracks = listOf(chosenTrack)
            ),
            userSettings = settings,
            onDismiss = { activeTrackConfig = null },
            onPreviewTrack = {
                activeTrackConfig = null
                onPreviewMedia(it.sourceUrl, pageTitle)
            },
            onStartDownload = { config ->
                activeTrackConfig = null
                viewModel.enqueueSniffedDownload(config)
                onDownloadQueued()
            }
        )
    }
}
