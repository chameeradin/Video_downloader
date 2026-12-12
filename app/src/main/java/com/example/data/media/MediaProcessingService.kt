package com.example.data.media

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.example.domain.model.AudioMode
import com.example.domain.model.OutputContainerFormat
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

@OptIn(UnstableApi::class)
class MediaProcessingService(private val context: Context) {

    suspend fun transformMedia(
        inputUri: Uri,
        outputFile: File,
        audioMode: AudioMode,
        targetFormat: OutputContainerFormat,
        onProgress: (Int) -> Unit
    ): File = withContext(Dispatchers.Main) {
        if (outputFile.exists()) outputFile.delete()
        outputFile.parentFile?.mkdirs()

        val mediaItem = MediaItem.fromUri(inputUri)
        val editedBuilder = EditedMediaItem.Builder(mediaItem)
        when (audioMode) {
            AudioMode.AUDIO_ONLY -> editedBuilder.setRemoveVideo(true)
            AudioMode.MUTED -> editedBuilder.setRemoveAudio(true)
            AudioMode.STANDARD -> Unit
        }
        val editedMediaItem = editedBuilder.build()

        val transformerBuilder = Transformer.Builder(context)
        if (audioMode == AudioMode.AUDIO_ONLY || targetFormat.isAudioOnly) {
            transformerBuilder.setAudioMimeType(MimeTypes.AUDIO_AAC)
        } else if (targetFormat == OutputContainerFormat.WEBM) {
            transformerBuilder.setVideoMimeType(MimeTypes.VIDEO_VP9)
            transformerBuilder.setAudioMimeType(MimeTypes.AUDIO_OPUS)
        }

        suspendCancellableCoroutine { cont: CancellableContinuation<File> ->
            var transformerRef: Transformer? = null
            val progressJob = kotlinx.coroutines.CoroutineScope(Dispatchers.Main).launch {
                val holder = ProgressHolder()
                while (isActive) {
                    val state = transformerRef?.getProgress(holder)
                    if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                        onProgress(holder.progress.coerceIn(0, 100))
                    }
                    delay(350L)
                }
            }

            val listener = object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    progressJob.cancel()
                    onProgress(100)
                    if (cont.isActive) cont.resume(outputFile)
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    progressJob.cancel()
                    if (cont.isActive) {
                        cont.resumeWithException(
                            IllegalStateException(
                                exportException.message ?: "Media3 processing failed (${exportException.errorCodeName})"
                            )
                        )
                    }
                }
            }

            val transformer = transformerBuilder
                .setLooper(Looper.getMainLooper())
                .addListener(listener)
                .build()
            transformerRef = transformer

            cont.invokeOnCancellation {
                progressJob.cancel()
                Handler(Looper.getMainLooper()).post {
                    runCatching { transformer.cancel() }
                }
            }

            transformer.start(editedMediaItem, outputFile.absolutePath)
        }
    }

    suspend fun extractThumbnail(
        sourceUri: Uri?,
        sourceFilePath: String?,
        downloadId: String
    ): String? = withContext(Dispatchers.IO) {
        val thumbsDir = File(context.filesDir, "thumbnails").apply { mkdirs() }
        val outFile = File(thumbsDir, "thumb_$downloadId.jpg")
        val retriever = MediaMetadataRetriever()
        try {
            when {
                !sourceFilePath.isNullOrBlank() && File(sourceFilePath).exists() ->
                    retriever.setDataSource(sourceFilePath)
                sourceUri != null ->
                    retriever.setDataSource(context, sourceUri)
                else -> return@withContext null
            }
            val bitmap: Bitmap = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
                ?: return@withContext null
            FileOutputStream(outFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 82, fos)
            }
            bitmap.recycle()
            outFile.absolutePath
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }
}
