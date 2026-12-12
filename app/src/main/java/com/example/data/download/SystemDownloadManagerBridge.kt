package com.example.data.download

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import com.example.data.local.DownloadDao
import com.example.data.local.DownloadEntity
import com.example.data.media.MediaProcessingService
import com.example.domain.model.DownloadStatus
import com.example.domain.model.StorageLocationType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class SystemDownloadManagerBridge(
    private val context: Context,
    private val downloadDao: DownloadDao,
    private val mediaProcessingService: MediaProcessingService
) {
    private val systemManager: DownloadManager?
        get() = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager

    private var pollingJob: Job? = null

    fun enqueue(entity: DownloadEntity, wifiOnly: Boolean, notificationsEnabled: Boolean): Long {
        val dm = systemManager ?: throw IllegalStateException("System DownloadManager unavailable")
        val uri = Uri.parse(entity.resolvedMediaUrl)
        val request = DownloadManager.Request(uri).apply {
            setTitle(entity.title)
            setDescription("Vid Load • Powered by Waves IT")
            setMimeType(entity.mimeType)
            setNotificationVisibility(
                if (notificationsEnabled) DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                else DownloadManager.Request.VISIBILITY_HIDDEN
            )
            if (wifiOnly) {
                setAllowedNetworkTypes(DownloadManager.Request.NETWORK_WIFI)
            } else {
                setAllowedNetworkTypes(DownloadManager.Request.NETWORK_WIFI or DownloadManager.Request.NETWORK_MOBILE)
            }
            val subDir = if (entity.storageLocationType == StorageLocationType.MEDIA_STORE_MOVIES.name) {
                Environment.DIRECTORY_MOVIES
            } else {
                Environment.DIRECTORY_DOWNLOADS
            }
            setDestinationInExternalFilesDir(context, subDir, "VidLoad/${entity.fileName}")
        }
        return dm.enqueue(request)
    }

    fun cancel(systemDownloadId: Long) {
        if (systemDownloadId > 0L) {
            runCatching { systemManager?.remove(systemDownloadId) }
        }
    }

    fun startPolling(scope: CoroutineScope) {
        if (pollingJob?.isActive == true) return
        pollingJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                val pending = downloadDao.getPendingSystemDownloads()
                if (pending.isNotEmpty()) {
                    pending.forEach { syncSingleItem(it) }
                    delay(1000L)
                } else {
                    delay(2500L)
                }
            }
        }
    }

    private suspend fun syncSingleItem(entity: DownloadEntity) {
        val dm = systemManager ?: return
        val query = DownloadManager.Query().setFilterById(entity.systemDownloadId)
        dm.query(query)?.use { cursor ->
            if (!cursor.moveToFirst()) return
            val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
            val downloadedIdx = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
            val totalIdx = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
            val uriIdx = cursor.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)
            val reasonIdx = cursor.getColumnIndex(DownloadManager.COLUMN_REASON)

            val dmStatus = if (statusIdx >= 0) cursor.getInt(statusIdx) else return
            val downloaded = if (downloadedIdx >= 0) cursor.getLong(downloadedIdx) else 0L
            val total = if (totalIdx >= 0) cursor.getLong(totalIdx) else -1L
            val localUri = if (uriIdx >= 0) cursor.getString(uriIdx) else null

            when (dmStatus) {
                DownloadManager.STATUS_PENDING, DownloadManager.STATUS_PAUSED -> {
                    downloadDao.updateProgress(entity.id, downloaded, total, 0L, -1L, DownloadStatus.QUEUED.name)
                }
                DownloadManager.STATUS_RUNNING -> {
                    val delta = (downloaded - entity.downloadedBytes).coerceAtLeast(0L)
                    val eta = if (total > downloaded && delta > 0L) (total - downloaded) / delta else -1L
                    downloadDao.updateProgress(entity.id, downloaded, total, delta, eta, DownloadStatus.DOWNLOADING.name)
                }
                DownloadManager.STATUS_SUCCESSFUL -> {
                    val filePath = localUri?.let { Uri.parse(it).path }
                    val thumb = mediaProcessingService.extractThumbnail(
                        sourceUri = localUri?.let { Uri.parse(it) },
                        sourceFilePath = filePath,
                        downloadId = entity.id
                    )
                    downloadDao.markCompleted(
                        id = entity.id,
                        finalBytes = total.takeIf { it > 0L } ?: downloaded,
                        outputUri = localUri,
                        outputPath = filePath,
                        thumbPath = thumb,
                        mimeType = entity.mimeType,
                        ext = entity.formatExtension,
                        fileName = entity.fileName
                    )
                }
                DownloadManager.STATUS_FAILED -> {
                    val reason = if (reasonIdx >= 0) cursor.getInt(reasonIdx) else -1
                    downloadDao.updateStatus(
                        entity.id,
                        DownloadStatus.FAILED.name,
                        "System DownloadManager error code $reason"
                    )
                }
            }
        }
    }
}
