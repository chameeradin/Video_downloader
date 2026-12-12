package com.example.data.download

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.data.local.DownloadDao
import com.example.data.local.DownloadEntity
import com.example.data.local.SettingsRepository
import com.example.data.media.MediaProcessingService
import com.example.data.media.StorageExporter
import com.example.domain.model.AudioMode
import com.example.domain.model.DownloadEngineMode
import com.example.domain.model.DownloadRequestConfig
import com.example.domain.model.DownloadStatus
import com.example.domain.model.OutputContainerFormat
import com.example.util.FormatUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.UUID

class DownloadCoordinator(
    private val context: Context,
    private val downloadDao: DownloadDao,
    private val settingsRepository: SettingsRepository,
    private val mediaProcessingService: MediaProcessingService,
    private val storageExporter: StorageExporter
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val workManager = WorkManager.getInstance(context)
    private val systemBridge = SystemDownloadManagerBridge(context, downloadDao, mediaProcessingService)
    private val queueMutex = Mutex()
    private val dispatchedIds = mutableSetOf<String>()

    init {
        systemBridge.startPolling(scope)
        observeQueueSlots()
    }

    private fun observeQueueSlots() {
        scope.launch {
            combine(
                downloadDao.observeAll(),
                settingsRepository.settings
            ) { items, settings -> items to settings }
                .collect { (items, settings) ->
                    queueMutex.withLock {
                        val running = items.count {
                            it.downloadStatus == DownloadStatus.DOWNLOADING ||
                                it.downloadStatus == DownloadStatus.PROCESSING
                        }
                        val availableSlots = (settings.maxSimultaneousDownloads - running).coerceAtLeast(0)
                        if (availableSlots > 0) {
                            val nextCandidates = items
                                .filter { it.downloadStatus == DownloadStatus.QUEUED && it.id !in dispatchedIds }
                                .sortedBy { it.createdAt }
                                .take(availableSlots)

                            nextCandidates.forEach { entity ->
                                dispatchedIds += entity.id
                                dispatchDownload(entity, settings.wifiOnly, settings.notificationsEnabled)
                            }
                        }
                        val activeIds = items.filter {
                            it.downloadStatus == DownloadStatus.QUEUED ||
                                it.downloadStatus == DownloadStatus.DOWNLOADING ||
                                it.downloadStatus == DownloadStatus.PROCESSING
                        }.map { it.id }.toSet()
                        dispatchedIds.retainAll(activeIds)
                    }
                }
        }
    }

    suspend fun enqueueDownload(config: DownloadRequestConfig): DownloadEntity {
        val settings = settingsRepository.settings.first()
        val effectiveFormat = when {
            config.audioMode == AudioMode.AUDIO_ONLY && !config.targetFormat.isAudioOnly ->
                OutputContainerFormat.M4A
            config.targetFormat == OutputContainerFormat.ORIGINAL ->
                OutputContainerFormat.entries.firstOrNull {
                    it.extension.equals(config.track.extension, ignoreCase = true)
                } ?: OutputContainerFormat.MP4
            else -> config.targetFormat
        }

        val resolvedExt = when {
            config.audioMode == AudioMode.AUDIO_ONLY -> "m4a"
            config.audioMode == AudioMode.MUTED -> "mp4"
            effectiveFormat.extension.isNotBlank() -> effectiveFormat.extension
            else -> config.track.extension.ifBlank { "mp4" }
        }
        val resolvedMime = when {
            config.audioMode == AudioMode.AUDIO_ONLY -> "audio/mp4"
            config.audioMode == AudioMode.MUTED -> "video/mp4"
            else -> effectiveFormat.mimeType
        }

        val cleanFileName = FormatUtils.sanitizeFileName(config.title, resolvedExt)
        val useSystemDm = config.engineMode == DownloadEngineMode.ANDROID_DOWNLOAD_MANAGER &&
            !config.track.isAdaptiveStream &&
            config.audioMode == AudioMode.STANDARD

        val id = UUID.randomUUID().toString()
        val initialEntity = DownloadEntity(
            id = id,
            title = config.title.ifBlank { cleanFileName },
            sourceUrl = config.sourceUrl,
            pageUrl = config.pageUrl,
            resolvedMediaUrl = config.track.sourceUrl,
            thumbnailUrl = config.thumbnailUrl,
            fileName = cleanFileName,
            mimeType = resolvedMime,
            formatExtension = resolvedExt,
            resolutionLabel = if (config.audioMode == AudioMode.AUDIO_ONLY) "Audio" else config.track.resolutionLabel,
            frameRate = config.track.frameRate,
            totalBytes = config.track.contentLengthBytes ?: -1L,
            status = DownloadStatus.QUEUED.name,
            audioMode = config.audioMode.name,
            engineMode = if (useSystemDm) DownloadEngineMode.ANDROID_DOWNLOAD_MANAGER.name else DownloadEngineMode.WORK_MANAGER.name,
            storageLocationType = config.storageLocationType.name,
            isAdaptiveStream = config.track.isAdaptiveStream
        )

        downloadDao.upsert(initialEntity)
        return initialEntity
    }

    private suspend fun dispatchDownload(
        entity: DownloadEntity,
        wifiOnly: Boolean,
        notificationsEnabled: Boolean
    ) {
        if (entity.engineModeEnum == DownloadEngineMode.ANDROID_DOWNLOAD_MANAGER && !entity.isAdaptiveStream) {
            runCatching {
                val dmId = systemBridge.enqueue(entity, wifiOnly, notificationsEnabled)
                downloadDao.upsert(
                    entity.copy(
                        status = DownloadStatus.DOWNLOADING.name,
                        systemDownloadId = dmId
                    )
                )
            }.onFailure { err ->
                downloadDao.updateStatus(entity.id, DownloadStatus.FAILED.name, err.message)
            }
        } else {
            downloadDao.updateStatus(entity.id, DownloadStatus.DOWNLOADING.name)
            enqueueWorker(entity.id, wifiOnly)
        }
    }

    private fun enqueueWorker(downloadId: String, wifiOnly: Boolean) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf(DownloadWorker.KEY_DOWNLOAD_ID to downloadId))
            .setConstraints(constraints)
            .addTag("vidload_dl_$downloadId")
            .build()

        workManager.enqueueUniqueWork(
            "vidload_dl_$downloadId",
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun pauseDownload(id: String) {
        scope.launch {
            val entity = downloadDao.getById(id) ?: return@launch
            if (entity.engineModeEnum == DownloadEngineMode.ANDROID_DOWNLOAD_MANAGER) {
                systemBridge.cancel(entity.systemDownloadId)
            }
            dispatchedIds.remove(id)
            downloadDao.updateStatus(id, DownloadStatus.PAUSED.name)
            workManager.cancelUniqueWork("vidload_dl_$id")
        }
    }

    fun resumeOrRetry(id: String) {
        scope.launch {
            dispatchedIds.remove(id)
            downloadDao.updateStatus(id, DownloadStatus.QUEUED.name, null)
        }
    }

    fun cancelDownload(id: String) {
        scope.launch {
            val entity = downloadDao.getById(id) ?: return@launch
            if (entity.engineModeEnum == DownloadEngineMode.ANDROID_DOWNLOAD_MANAGER) {
                systemBridge.cancel(entity.systemDownloadId)
            }
            dispatchedIds.remove(id)
            downloadDao.updateStatus(id, DownloadStatus.CANCELLED.name)
            workManager.cancelUniqueWork("vidload_dl_$id")
            val partialFile = File(File(context.filesDir, "partial"), "$id.part")
            if (partialFile.exists()) partialFile.delete()
        }
    }

    fun deleteDownload(entity: DownloadEntity) {
        scope.launch {
            workManager.cancelUniqueWork("vidload_dl_${entity.id}")
            if (entity.engineModeEnum == DownloadEngineMode.ANDROID_DOWNLOAD_MANAGER) {
                systemBridge.cancel(entity.systemDownloadId)
            }
            dispatchedIds.remove(entity.id)
            storageExporter.deleteStoredMedia(entity)
            downloadDao.deleteById(entity.id)
        }
    }

    fun clearHistory() {
        scope.launch {
            downloadDao.clearHistory()
        }
    }

    fun convertLocalMedia(sourceEntity: DownloadEntity, targetAudioMode: AudioMode) {
        scope.launch {
            val playableUri = storageExporter.resolvePlayableUri(sourceEntity) ?: return@launch
            val settings = settingsRepository.settings.first()
            val outExt = if (targetAudioMode == AudioMode.AUDIO_ONLY) "m4a" else "mp4"
            val outMime = if (targetAudioMode == AudioMode.AUDIO_ONLY) "audio/mp4" else "video/mp4"
            val suffix = if (targetAudioMode == AudioMode.AUDIO_ONLY) "Audio" else "Muted"
            val newId = UUID.randomUUID().toString()
            val newTitle = "${sourceEntity.title} ($suffix)"
            val cleanName = FormatUtils.sanitizeFileName(newTitle, outExt)

            val jobEntity = DownloadEntity(
                id = newId,
                title = newTitle,
                sourceUrl = sourceEntity.sourceUrl,
                pageUrl = sourceEntity.pageUrl,
                resolvedMediaUrl = playableUri.toString(),
                thumbnailUrl = sourceEntity.thumbnailUrl,
                fileName = cleanName,
                mimeType = outMime,
                formatExtension = outExt,
                resolutionLabel = if (targetAudioMode == AudioMode.AUDIO_ONLY) "Audio" else sourceEntity.resolutionLabel,
                frameRate = sourceEntity.frameRate,
                status = DownloadStatus.PROCESSING.name,
                audioMode = targetAudioMode.name,
                engineMode = DownloadEngineMode.WORK_MANAGER.name,
                storageLocationType = settings.storageLocationType.name
            )
            downloadDao.upsert(jobEntity)

            val partialDir = File(context.filesDir, "partial").apply { mkdirs() }
            val tempOut = File(partialDir, "${newId}_conv.$outExt")
            try {
                mediaProcessingService.transformMedia(
                    inputUri = playableUri,
                    outputFile = tempOut,
                    audioMode = targetAudioMode,
                    targetFormat = if (targetAudioMode == AudioMode.AUDIO_ONLY) OutputContainerFormat.M4A else OutputContainerFormat.MP4
                ) { pct ->
                    scope.launch {
                        downloadDao.updateProgress(newId, pct.toLong(), 100L, 0L, -1L, DownloadStatus.PROCESSING.name)
                    }
                }
                val stored = storageExporter.saveCompletedFile(
                    sourceFile = tempOut,
                    fileName = cleanName,
                    mimeType = outMime,
                    isAudio = targetAudioMode == AudioMode.AUDIO_ONLY,
                    storageLocationType = settings.storageLocationType,
                    customTreeUri = settings.customFolderUri
                )
                val finalBytes = tempOut.length()
                val thumb = if (targetAudioMode != AudioMode.AUDIO_ONLY) {
                    mediaProcessingService.extractThumbnail(
                        stored.contentUri?.let { android.net.Uri.parse(it) },
                        stored.filePath,
                        newId
                    )
                } else null
                tempOut.delete()
                downloadDao.markCompleted(
                    id = newId,
                    finalBytes = finalBytes,
                    outputUri = stored.contentUri,
                    outputPath = stored.filePath,
                    thumbPath = thumb,
                    mimeType = outMime,
                    ext = outExt,
                    fileName = cleanName
                )
            } catch (t: Throwable) {
                tempOut.delete()
                downloadDao.updateStatus(newId, DownloadStatus.FAILED.name, t.message ?: "Conversion failed")
            }
        }
    }
}
