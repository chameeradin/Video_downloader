package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.domain.model.AudioMode
import com.example.domain.model.DownloadEngineMode
import com.example.domain.model.DownloadStatus
import com.example.domain.model.StorageLocationType

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey val id: String,
    val title: String,
    val sourceUrl: String,
    val pageUrl: String,
    val resolvedMediaUrl: String,
    val thumbnailUrl: String? = null,
    val localThumbnailPath: String? = null,
    val fileName: String,
    val mimeType: String,
    val formatExtension: String,
    val resolutionLabel: String,
    val frameRate: Float? = null,
    val outputUri: String? = null,
    val outputFilePath: String? = null,
    val totalBytes: Long = -1L,
    val downloadedBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long = -1L,
    val status: String = DownloadStatus.QUEUED.name,
    val audioMode: String = AudioMode.STANDARD.name,
    val engineMode: String = DownloadEngineMode.WORK_MANAGER.name,
    val storageLocationType: String = StorageLocationType.MEDIA_STORE_MOVIES.name,
    val systemDownloadId: Long = -1L,
    val isAdaptiveStream: Boolean = false,
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val downloadStatus: DownloadStatus
        get() = runCatching { DownloadStatus.valueOf(status) }.getOrDefault(DownloadStatus.QUEUED)

    val audioModeEnum: AudioMode
        get() = runCatching { AudioMode.valueOf(audioMode) }.getOrDefault(AudioMode.STANDARD)

    val engineModeEnum: DownloadEngineMode
        get() = runCatching { DownloadEngineMode.valueOf(engineMode) }.getOrDefault(DownloadEngineMode.WORK_MANAGER)

    val progressFraction: Float
        get() = when {
            downloadStatus == DownloadStatus.COMPLETED -> 1f
            totalBytes > 0L -> (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }
}

@Entity(tableName = "bookmarks")
data class BrowserBookmarkEntity(
    @PrimaryKey val url: String,
    val title: String,
    val category: String,
    val createdAt: Long = System.currentTimeMillis()
)
