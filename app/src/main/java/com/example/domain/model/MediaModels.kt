package com.example.domain.model

enum class ThemeMode(val label: String) {
    DARK("Dark"),
    LIGHT("Light"),
    SYSTEM("System")
}

enum class DownloadStatus(val label: String) {
    QUEUED("Queued"),
    DOWNLOADING("Downloading"),
    PROCESSING("Processing"),
    PAUSED("Paused"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    CANCELLED("Cancelled")
}

enum class DownloadEngineMode(val label: String, val subtitle: String) {
    WORK_MANAGER(
        label = "Vid Load Engine",
        subtitle = "Resumable WorkManager queue, live speed/ETA, HLS/DASH & Media3 processing"
    ),
    ANDROID_DOWNLOAD_MANAGER(
        label = "System DownloadManager",
        subtitle = "Delegates direct progressive files to Android's native DownloadManager"
    )
}

enum class StorageLocationType(val label: String, val subtitle: String) {
    MEDIA_STORE_MOVIES(
        label = "Shared Media (Movies / Music)",
        subtitle = "Visible in Gallery & system media apps (zero broad permissions)"
    ),
    MEDIA_STORE_DOWNLOADS(
        label = "Public Downloads/VidLoad",
        subtitle = "Saved in device Downloads folder via MediaStore"
    ),
    APP_PRIVATE(
        label = "App Private Vault",
        subtitle = "Stored inside Vid Load's isolated app storage"
    ),
    CUSTOM_SAF_FOLDER(
        label = "Custom Folder (SAF)",
        subtitle = "User-chosen directory via Storage Access Framework"
    )
}

enum class AudioMode(val label: String) {
    STANDARD("Video + Audio"),
    AUDIO_ONLY("Audio Only (M4A/AAC)"),
    MUTED("Muted Video (No Audio)")
}

enum class OutputContainerFormat(
    val extension: String,
    val mimeType: String,
    val label: String,
    val isAudioOnly: Boolean = false
) {
    ORIGINAL("", "application/octet-stream", "Original Format"),
    MP4("mp4", "video/mp4", "MP4 (H.264 / AAC)"),
    MOV("mov", "video/quicktime", "MOV (QuickTime)"),
    MKV("mkv", "video/x-matroska", "MKV (Matroska)"),
    WEBM("webm", "video/webm", "WEBM (VP8/VP9)"),
    THREE_GP("3gp", "video/3gpp", "3GP (Mobile)"),
    M4A("m4a", "audio/mp4", "M4A (AAC Audio)", isAudioOnly = true),
    AAC("aac", "audio/aac", "AAC (Audio Stream)", isAudioOnly = true),
    MP3("mp3", "audio/mpeg", "MP3 (Native Stream)", isAudioOnly = true)
}

data class MediaTrackOption(
    val id: String,
    val title: String,
    val sourceUrl: String,
    val mimeType: String,
    val extension: String,
    val resolutionLabel: String,
    val width: Int? = null,
    val height: Int? = null,
    val frameRate: Float? = null,
    val bitrateBps: Long? = null,
    val contentLengthBytes: Long? = null,
    val supportsByteRange: Boolean = false,
    val isAdaptiveStream: Boolean = false,
    val isAudioOnly: Boolean = false,
    val codecInfo: String? = null
)

sealed interface MediaInspectionResult {
    data object Idle : MediaInspectionResult
    data class Loading(val url: String) : MediaInspectionResult
    data class Supported(
        val pageUrl: String,
        val title: String,
        val thumbnailUrl: String?,
        val tracks: List<MediaTrackOption>,
        val notice: String? = null
    ) : MediaInspectionResult

    data class UnsupportedPlatform(
        val url: String,
        val platformName: String,
        val reason: String,
        val recommendation: String
    ) : MediaInspectionResult

    data class Error(
        val url: String,
        val message: String
    ) : MediaInspectionResult
}

data class DownloadRequestConfig(
    val title: String,
    val sourceUrl: String,
    val pageUrl: String,
    val thumbnailUrl: String?,
    val track: MediaTrackOption,
    val audioMode: AudioMode,
    val targetFormat: OutputContainerFormat,
    val engineMode: DownloadEngineMode,
    val storageLocationType: StorageLocationType
)

data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val maxSimultaneousDownloads: Int = 2,
    val wifiOnly: Boolean = false,
    val notificationsEnabled: Boolean = true,
    val storageLocationType: StorageLocationType = StorageLocationType.MEDIA_STORE_MOVIES,
    val customFolderUri: String? = null,
    val customFolderLabel: String? = null,
    val preferredEngine: DownloadEngineMode = DownloadEngineMode.WORK_MANAGER,
    val browserBlockPopups: Boolean = true
)
