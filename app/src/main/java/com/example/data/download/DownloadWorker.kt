package com.example.data.download

import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.example.VidLoadApp
import com.example.data.local.DownloadEntity
import com.example.domain.model.AudioMode
import com.example.domain.model.DownloadStatus
import com.example.domain.model.OutputContainerFormat
import com.example.domain.model.StorageLocationType
import com.example.util.FormatUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

class DownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    private val app: VidLoadApp
        get() = applicationContext as VidLoadApp

    private val okHttp = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    override suspend fun doWork(): Result {
        val downloadId = inputData.getString(KEY_DOWNLOAD_ID) ?: return Result.failure()
        val dao = app.database.downloadDao()
        val settings = app.settingsRepository.settings.first()
        val entity = dao.getById(downloadId) ?: return Result.failure()

        if (entity.downloadStatus == DownloadStatus.PAUSED || entity.downloadStatus == DownloadStatus.CANCELLED) {
            return Result.success()
        }

        val notifHelper = app.notificationHelper
        val notifId = downloadId.hashCode()
        setForeground(createForegroundInfo(notifId, entity.title, "Starting download…", 0, true))

        val partialDir = File(applicationContext.filesDir, "partial").apply { mkdirs() }
        val stagingFile = File(partialDir, "${entity.id}.part")

        return try {
            val processedTempFile: File
            var finalMime = entity.mimeType
            var finalExt = entity.formatExtension
            var finalFileName = entity.fileName
            val isAudioResult = entity.audioModeEnum == AudioMode.AUDIO_ONLY ||
                entity.formatExtension in setOf("mp3", "m4a", "aac")

            if (entity.isAdaptiveStream) {
                dao.updateStatus(entity.id, DownloadStatus.PROCESSING.name)
                val outExt = if (isAudioResult) "m4a" else "mp4"
                finalExt = outExt
                finalMime = if (isAudioResult) "audio/mp4" else "video/mp4"
                finalFileName = FormatUtils.sanitizeFileName(
                    entity.title,
                    outExt
                )
                processedTempFile = File(partialDir, "${entity.id}_export.$outExt")
                app.mediaProcessingService.transformMedia(
                    inputUri = Uri.parse(entity.resolvedMediaUrl),
                    outputFile = processedTempFile,
                    audioMode = entity.audioModeEnum,
                    targetFormat = if (isAudioResult) OutputContainerFormat.M4A else OutputContainerFormat.MP4
                ) { pct ->
                    setProgressAsync(androidx.work.workDataOf("progress" to pct))
                    if (notifHelper.canPostNotifications()) {
                        val info = createForegroundInfo(
                            notifId,
                            entity.title,
                            "Exporting stream ($pct%)",
                            pct,
                            false
                        )
                        setForegroundAsync(info)
                    }
                }
            } else {
                downloadProgressiveWithResume(entity, stagingFile, notifId)

                val needsMedia3Transform = entity.audioModeEnum != AudioMode.STANDARD ||
                    (entity.formatExtension != entity.resolvedMediaUrl.substringBefore('?').substringAfterLast('.', entity.formatExtension).lowercase() &&
                        entity.formatExtension in setOf("mp4", "m4a", "webm"))

                if (needsMedia3Transform) {
                    dao.updateStatus(entity.id, DownloadStatus.PROCESSING.name)
                    val targetFmt = OutputContainerFormat.entries.firstOrNull {
                        it.extension.equals(entity.formatExtension, ignoreCase = true)
                    } ?: if (entity.audioModeEnum == AudioMode.AUDIO_ONLY) OutputContainerFormat.M4A else OutputContainerFormat.MP4

                    val outExt = when (entity.audioModeEnum) {
                        AudioMode.AUDIO_ONLY -> "m4a"
                        AudioMode.MUTED -> "mp4"
                        AudioMode.STANDARD -> targetFmt.extension.ifBlank { "mp4" }
                    }
                    finalExt = outExt
                    finalMime = if (outExt == "m4a") "audio/mp4" else "video/$outExt"
                    finalFileName = FormatUtils.sanitizeFileName(entity.title, outExt)
                    processedTempFile = File(partialDir, "${entity.id}_tx.$outExt")

                    app.mediaProcessingService.transformMedia(
                        inputUri = Uri.fromFile(stagingFile),
                        outputFile = processedTempFile,
                        audioMode = entity.audioModeEnum,
                        targetFormat = targetFmt
                    ) { pct ->
                        setForegroundAsync(
                            createForegroundInfo(notifId, entity.title, "Converting media ($pct%)", pct, false)
                        )
                    }
                    stagingFile.delete()
                } else {
                    processedTempFile = stagingFile
                }
            }

            val storageType = runCatching {
                StorageLocationType.valueOf(entity.storageLocationType)
            }.getOrDefault(settings.storageLocationType)

            val stored = app.storageExporter.saveCompletedFile(
                sourceFile = processedTempFile,
                fileName = finalFileName,
                mimeType = finalMime,
                isAudio = isAudioResult,
                storageLocationType = storageType,
                customTreeUri = settings.customFolderUri
            )

            val finalBytes = processedTempFile.length()
            val thumbPath = if (!isAudioResult) {
                app.mediaProcessingService.extractThumbnail(
                    sourceUri = stored.contentUri?.let { Uri.parse(it) },
                    sourceFilePath = stored.filePath,
                    downloadId = entity.id
                )
            } else null

            processedTempFile.delete()

            dao.markCompleted(
                id = entity.id,
                finalBytes = finalBytes,
                outputUri = stored.contentUri,
                outputPath = stored.filePath,
                thumbPath = thumbPath,
                mimeType = finalMime,
                ext = finalExt,
                fileName = finalFileName
            )

            notifHelper.notifyCompletion(
                downloadId = entity.id,
                title = entity.title,
                subtitle = "${FormatUtils.formatBytes(finalBytes)} • ${finalExt.uppercase()}",
                enabled = settings.notificationsEnabled
            )
            Result.success()
        } catch (ce: CancellationException) {
            val latest = dao.getById(entity.id)
            if (latest?.downloadStatus == DownloadStatus.CANCELLED) {
                stagingFile.delete()
            }
            throw ce
        } catch (t: Throwable) {
            val message = t.message ?: "Download failed unexpectedly."
            dao.updateStatus(entity.id, DownloadStatus.FAILED.name, message)
            notifHelper.notifyFailure(entity.id, entity.title, message, settings.notificationsEnabled)
            Result.failure()
        }
    }

    private suspend fun downloadProgressiveWithResume(
        entity: DownloadEntity,
        targetFile: File,
        notifId: Int
    ) {
        val dao = app.database.downloadDao()
        var existingBytes = if (targetFile.exists()) targetFile.length() else 0L

        val reqBuilder = Request.Builder()
            .url(entity.resolvedMediaUrl)
            .header("User-Agent", "VidLoad/1.0 (Android; Waves IT)")
        if (existingBytes > 0L) {
            reqBuilder.header("Range", "bytes=$existingBytes-")
        }

        okHttp.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 206) {
                if (resp.code == 416 && existingBytes > 0L) {
                    // Already downloaded completely
                    return
                }
                throw IllegalStateException("Server returned HTTP ${resp.code}")
            }

            val isResumed = resp.code == 206 && existingBytes > 0L
            if (!isResumed) {
                existingBytes = 0L
            }

            val body = resp.body ?: throw IllegalStateException("Empty response body")
            val bodyLen = body.contentLength()
            val totalBytes = when {
                isResumed && bodyLen > 0L -> existingBytes + bodyLen
                bodyLen > 0L -> bodyLen
                entity.totalBytes > 0L -> entity.totalBytes
                else -> -1L
            }

            var downloaded = existingBytes
            val buffer = ByteArray(16 * 1024)
            var lastTickTime = System.currentTimeMillis()
            var bytesSinceTick = 0L

            dao.updateProgress(
                id = entity.id,
                downloadedBytes = downloaded,
                totalBytes = totalBytes,
                speedBps = 0L,
                etaSeconds = -1L,
                status = DownloadStatus.DOWNLOADING.name
            )

            FileOutputStream(targetFile, isResumed).use { fos ->
                body.byteStream().use { input ->
                    while (true) {
                        if (isStopped) {
                            throw CancellationException("Download worker stopped")
                        }
                        val read = input.read(buffer)
                        if (read == -1) break
                        fos.write(buffer, 0, read)
                        downloaded += read
                        bytesSinceTick += read

                        val now = System.currentTimeMillis()
                        val elapsed = now - lastTickTime
                        if (elapsed >= 450L) {
                            val speedBps = (bytesSinceTick * 1000L) / elapsed.coerceAtLeast(1L)
                            val eta = if (totalBytes > downloaded && speedBps > 0L) {
                                (totalBytes - downloaded) / speedBps
                            } else -1L
                            dao.updateProgress(
                                id = entity.id,
                                downloadedBytes = downloaded,
                                totalBytes = totalBytes,
                                speedBps = speedBps,
                                etaSeconds = eta,
                                status = DownloadStatus.DOWNLOADING.name
                            )
                            val pct = if (totalBytes > 0L) ((downloaded * 100L) / totalBytes).toInt() else 0
                            val statusText = if (totalBytes > 0L) {
                                "$pct% • ${FormatUtils.formatSpeed(speedBps)} • ETA ${FormatUtils.formatEta(eta)}"
                            } else {
                                "${FormatUtils.formatBytes(downloaded)} • ${FormatUtils.formatSpeed(speedBps)}"
                            }
                            setForegroundAsync(
                                createForegroundInfo(notifId, entity.title, statusText, pct, totalBytes <= 0L)
                            )
                            lastTickTime = now
                            bytesSinceTick = 0L
                        }
                    }
                    fos.flush()
                }
            }
        }
    }

    private fun createForegroundInfo(
        notifId: Int,
        title: String,
        statusText: String,
        progress: Int,
        indeterminate: Boolean
    ): ForegroundInfo {
        val notification = app.notificationHelper.buildProgressNotification(
            title = title,
            statusText = statusText,
            progressPercent = progress,
            indeterminate = indeterminate
        )
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                notifId,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(notifId, notification)
        }
    }

    companion object {
        const val KEY_DOWNLOAD_ID = "download_id"
    }
}
