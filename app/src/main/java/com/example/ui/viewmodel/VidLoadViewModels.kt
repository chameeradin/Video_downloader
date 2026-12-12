package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.VidLoadApp
import com.example.data.local.BrowserBookmarkEntity
import com.example.data.local.DownloadEntity
import com.example.data.network.PlatformPolicyDetector
import com.example.data.network.UrlSecurityValidator
import com.example.data.network.UrlValidationResult
import com.example.domain.model.AudioMode
import com.example.domain.model.DownloadEngineMode
import com.example.domain.model.DownloadRequestConfig
import com.example.domain.model.DownloadStatus
import com.example.domain.model.MediaInspectionResult
import com.example.domain.model.MediaTrackOption
import com.example.domain.model.StorageLocationType
import com.example.domain.model.ThemeMode
import com.example.domain.model.UserSettings
import com.example.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.net.URI
import java.util.UUID

enum class DownloadFilter(val label: String) {
    ALL("All"),
    ACTIVE("Active"),
    COMPLETED("Completed"),
    AUDIO("Audio"),
    FAILED("Failed")
}

class HomeViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as VidLoadApp
    private val inspector = app.mediaInspector
    private val coordinator = app.downloadCoordinator
    private val dao = app.database.downloadDao()

    private val _urlInput = MutableStateFlow("")
    val urlInput: StateFlow<String> = _urlInput.asStateFlow()

    private val _inspectionResult = MutableStateFlow<MediaInspectionResult>(MediaInspectionResult.Idle)
    val inspectionResult: StateFlow<MediaInspectionResult> = _inspectionResult.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    val settings: StateFlow<UserSettings> = app.settingsRepository.settings.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        UserSettings()
    )

    val activeCount: StateFlow<Int> = dao.observeAll().map { list ->
        list.count {
            it.downloadStatus == DownloadStatus.QUEUED ||
                it.downloadStatus == DownloadStatus.DOWNLOADING ||
                it.downloadStatus == DownloadStatus.PROCESSING
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val completedCount: StateFlow<Int> = dao.observeAll().map { list ->
        list.count { it.downloadStatus == DownloadStatus.COMPLETED }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val totalSavedBytes: StateFlow<Long> = dao.observeAll().map { list ->
        list.filter { it.downloadStatus == DownloadStatus.COMPLETED && it.totalBytes > 0L }
            .sumOf { it.totalBytes }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    fun updateUrlInput(value: String) {
        _urlInput.value = value
    }

    fun clearInput() {
        _urlInput.value = ""
        _inspectionResult.value = MediaInspectionResult.Idle
    }

    fun dismissBanner() {
        _statusBanner.value = null
    }

    fun analyzeUrl(raw: String = _urlInput.value) {
        val extracted = FormatUtils.extractFirstUrl(raw) ?: raw.trim()
        _urlInput.value = extracted
        _inspectionResult.value = MediaInspectionResult.Loading(extracted)
        viewModelScope.launch {
            _inspectionResult.value = inspector.inspectUrl(extracted)
        }
    }

    fun startDownload(config: DownloadRequestConfig) {
        viewModelScope.launch {
            val created = coordinator.enqueueDownload(config)
            _statusBanner.value = "Added \"${created.title}\" to download queue"
        }
    }
}

class DownloadsViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as VidLoadApp
    private val dao = app.database.downloadDao()
    private val coordinator = app.downloadCoordinator
    val storageExporter = app.storageExporter

    private val _filter = MutableStateFlow(DownloadFilter.ALL)
    val filter: StateFlow<DownloadFilter> = _filter.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val items: StateFlow<List<DownloadEntity>> = combine(
        dao.observeAll(),
        _filter,
        _searchQuery
    ) { all, activeFilter, query ->
        all.filter { entity ->
            val matchesFilter = when (activeFilter) {
                DownloadFilter.ALL -> true
                DownloadFilter.ACTIVE -> entity.downloadStatus in setOf(
                    DownloadStatus.QUEUED,
                    DownloadStatus.DOWNLOADING,
                    DownloadStatus.PROCESSING,
                    DownloadStatus.PAUSED
                )
                DownloadFilter.COMPLETED -> entity.downloadStatus == DownloadStatus.COMPLETED
                DownloadFilter.AUDIO -> entity.audioModeEnum == AudioMode.AUDIO_ONLY ||
                    entity.formatExtension in setOf("mp3", "m4a", "aac")
                DownloadFilter.FAILED -> entity.downloadStatus in setOf(
                    DownloadStatus.FAILED,
                    DownloadStatus.CANCELLED
                )
            }
            val matchesQuery = query.isBlank() ||
                entity.title.contains(query, ignoreCase = true) ||
                entity.fileName.contains(query, ignoreCase = true)
            matchesFilter && matchesQuery
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setFilter(filter: DownloadFilter) {
        _filter.value = filter
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun pause(id: String) = coordinator.pauseDownload(id)
    fun resumeOrRetry(id: String) = coordinator.resumeOrRetry(id)
    fun cancel(id: String) = coordinator.cancelDownload(id)
    fun delete(entity: DownloadEntity) = coordinator.deleteDownload(entity)
    fun clearHistory() = coordinator.clearHistory()
    fun extractAudio(entity: DownloadEntity) = coordinator.convertLocalMedia(entity, AudioMode.AUDIO_ONLY)
    fun muteVideo(entity: DownloadEntity) = coordinator.convertLocalMedia(entity, AudioMode.MUTED)
}

class BrowserViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as VidLoadApp
    private val bookmarkDao = app.database.bookmarkDao()
    private val coordinator = app.downloadCoordinator

    private val _currentUrl = MutableStateFlow("https://archive.org/details/movies")
    val currentUrl: StateFlow<String> = _currentUrl.asStateFlow()

    private val _addressInput = MutableStateFlow("https://archive.org/details/movies")
    val addressInput: StateFlow<String> = _addressInput.asStateFlow()

    private val _pageTitle = MutableStateFlow("Internet Archive Movies")
    val pageTitle: StateFlow<String> = _pageTitle.asStateFlow()

    private val _loadProgress = MutableStateFlow(0)
    val loadProgress: StateFlow<Int> = _loadProgress.asStateFlow()

    private val _sniffedTracks = MutableStateFlow<List<MediaTrackOption>>(emptyList())
    val sniffedTracks: StateFlow<List<MediaTrackOption>> = _sniffedTracks.asStateFlow()

    private val _restrictedNotice = MutableStateFlow<MediaInspectionResult.UnsupportedPlatform?>(null)
    val restrictedNotice: StateFlow<MediaInspectionResult.UnsupportedPlatform?> = _restrictedNotice.asStateFlow()

    val bookmarks: StateFlow<List<BrowserBookmarkEntity>> = bookmarkDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<UserSettings> = app.settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    fun onAddressInputChanged(input: String) {
        _addressInput.value = input
    }

    fun navigateTo(rawInput: String): String {
        val trimmed = rawInput.trim()
        val url = when {
            trimmed.startsWith("https://", true) || trimmed.startsWith("http://", true) -> trimmed
            trimmed.contains('.') && !trimmed.contains(' ') -> "https://$trimmed"
            else -> "https://duckduckgo.com/?q=${Uri.encode(trimmed)}"
        }
        if (UrlSecurityValidator.isSafeWebViewNavigation(url)) {
            _currentUrl.value = url
            _addressInput.value = url
            _sniffedTracks.value = emptyList()
            checkRestrictedHost(url)
        }
        return _currentUrl.value
    }

    fun onPageStarted(url: String) {
        _currentUrl.value = url
        _addressInput.value = url
        _sniffedTracks.value = emptyList()
        checkRestrictedHost(url)
    }

    fun onPageTitleChanged(title: String) {
        if (title.isNotBlank()) _pageTitle.value = title
    }

    fun onProgressChanged(progress: Int) {
        _loadProgress.value = progress
    }

    private fun checkRestrictedHost(url: String) {
        val host = runCatching { URI(url).host?.lowercase().orEmpty() }.getOrDefault("")
        _restrictedNotice.value = PlatformPolicyDetector.checkRestrictedDomain(host, url)
    }

    fun onMediaSniffed(mediaUrl: String, mimeHint: String? = null) {
        if (_restrictedNotice.value != null) return
        if (UrlSecurityValidator.validateInputSyntax(mediaUrl) !is UrlValidationResult.Valid) return

        val fullLower = mediaUrl.lowercase()
        val pathLower = fullLower.substringBefore('?')
        val pathExt = pathLower.substringAfterLast('.', "").takeIf {
            it in setOf("mp4", "mov", "mkv", "webm", "3gp", "m3u8", "mpd", "mp3", "m4a", "aac")
        }
        val inferredExt = pathExt ?: when {
            fullLower.contains("mime_type=video_mp4") || fullLower.contains("video/mp4") || mimeHint?.contains("video/mp4", true) == true -> "mp4"
            fullLower.contains("video/webm") || mimeHint?.contains("video/webm", true) == true -> "webm"
            fullLower.contains("application/vnd.apple.mpegurl") || fullLower.contains(".m3u8") -> "m3u8"
            fullLower.contains("audio/mp4") || fullLower.contains("mime_type=audio_mp4") -> "m4a"
            fullLower.contains("audio/mpeg") -> "mp3"
            else -> null
        } ?: return

        val ext = inferredExt
        val isAdaptive = ext in setOf("m3u8", "mpd")
        val isAudio = ext in setOf("mp3", "m4a", "aac")
        val filename = FormatUtils.sanitizeFileName(
            mediaUrl.substringBefore('?').substringAfterLast('/'),
            if (isAdaptive) "mp4" else ext
        )
        val track = MediaTrackOption(
            id = UUID.randomUUID().toString(),
            title = filename,
            sourceUrl = mediaUrl,
            mimeType = mimeHint ?: if (isAudio) "audio/$ext" else "video/mp4",
            extension = if (isAdaptive) "mp4" else ext,
            resolutionLabel = when {
                isAudio -> "Audio"
                isAdaptive -> ext.uppercase()
                else -> ext.uppercase()
            },
            isAdaptiveStream = isAdaptive,
            isAudioOnly = isAudio
        )
        _sniffedTracks.update { current ->
            (current + track)
                .distinctBy { it.sourceUrl }
                .takeLast(12)
        }
    }

    fun toggleBookmark() {
        viewModelScope.launch {
            val url = _currentUrl.value
            val isSaved = bookmarks.value.any { it.url == url }
            if (isSaved) {
                bookmarkDao.deleteByUrl(url)
            } else {
                bookmarkDao.upsert(
                    BrowserBookmarkEntity(
                        url = url,
                        title = _pageTitle.value.take(40),
                        category = "Saved"
                    )
                )
            }
        }
    }

    fun enqueueSniffedDownload(config: DownloadRequestConfig) {
        viewModelScope.launch {
            coordinator.enqueueDownload(config)
        }
    }
}

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as VidLoadApp
    private val repo = app.settingsRepository

    val settings: StateFlow<UserSettings> = repo.settings.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        UserSettings()
    )

    private val _cacheSizeBytes = MutableStateFlow(0L)
    val cacheSizeBytes: StateFlow<Long> = _cacheSizeBytes.asStateFlow()

    init {
        refreshCacheSize()
    }

    fun refreshCacheSize() {
        viewModelScope.launch(Dispatchers.IO) {
            val partialSize = File(app.filesDir, "partial").walkTopDown().filter { it.isFile }.sumOf { it.length() }
            val cacheSize = app.cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            _cacheSizeBytes.value = partialSize + cacheSize
        }
    }

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { repo.setThemeMode(mode) }
    fun setMaxSimultaneous(count: Int) = viewModelScope.launch { repo.setMaxSimultaneousDownloads(count) }
    fun setWifiOnly(enabled: Boolean) = viewModelScope.launch { repo.setWifiOnly(enabled) }
    fun setNotificationsEnabled(enabled: Boolean) = viewModelScope.launch { repo.setNotificationsEnabled(enabled) }
    fun setStorageLocation(type: StorageLocationType) = viewModelScope.launch { repo.setStorageLocation(type) }
    fun setCustomFolder(uri: String?, label: String?) = viewModelScope.launch { repo.setCustomFolder(uri, label) }
    fun setPreferredEngine(engine: DownloadEngineMode) = viewModelScope.launch { repo.setPreferredEngine(engine) }
    fun setBrowserBlockPopups(enabled: Boolean) = viewModelScope.launch { repo.setBrowserBlockPopups(enabled) }

    fun clearCache() {
        viewModelScope.launch(Dispatchers.IO) {
            app.cacheDir.deleteRecursively()
            File(app.filesDir, "partial").deleteRecursively()
            refreshCacheSize()
        }
    }
}
