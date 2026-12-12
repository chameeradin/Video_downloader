package com.example.data.media

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.example.data.local.DownloadEntity
import com.example.data.network.UrlSecurityValidator
import com.example.domain.model.StorageLocationType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

data class StoredMediaDestination(
    val contentUri: String?,
    val filePath: String?,
    val savedToMediaStore: Boolean
)

class StorageExporter(private val context: Context) {

    suspend fun saveCompletedFile(
        sourceFile: File,
        fileName: String,
        mimeType: String,
        isAudio: Boolean,
        storageLocationType: StorageLocationType,
        customTreeUri: String?
    ): StoredMediaDestination = withContext(Dispatchers.IO) {
        when (storageLocationType) {
            StorageLocationType.CUSTOM_SAF_FOLDER -> {
                if (!customTreeUri.isNullOrBlank()) {
                    val treeUri = Uri.parse(customTreeUri)
                    val dir = DocumentFile.fromTreeUri(context, treeUri)
                    val doc = dir?.createFile(mimeType, fileName)
                    if (doc != null) {
                        context.contentResolver.openOutputStream(doc.uri)?.use { out ->
                            FileInputStream(sourceFile).use { input -> input.copyTo(out) }
                        }
                        return@withContext StoredMediaDestination(
                            contentUri = doc.uri.toString(),
                            filePath = null,
                            savedToMediaStore = false
                        )
                    }
                }
                saveToAppPrivate(sourceFile, fileName, isAudio)
            }

            StorageLocationType.MEDIA_STORE_MOVIES,
            StorageLocationType.MEDIA_STORE_DOWNLOADS -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val useDownloads = storageLocationType == StorageLocationType.MEDIA_STORE_DOWNLOADS
                    val collection = when {
                        useDownloads -> MediaStore.Downloads.EXTERNAL_CONTENT_URI
                        isAudio -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                        else -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    }
                    val relativePath = when {
                        useDownloads -> "${Environment.DIRECTORY_DOWNLOADS}/VidLoad"
                        isAudio -> "${Environment.DIRECTORY_MUSIC}/VidLoad"
                        else -> "${Environment.DIRECTORY_MOVIES}/VidLoad"
                    }

                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                        put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                        put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                        put(MediaStore.MediaColumns.IS_PENDING, 1)
                    }

                    val insertedUri = context.contentResolver.insert(collection, values)
                    if (insertedUri != null) {
                        context.contentResolver.openOutputStream(insertedUri)?.use { out ->
                            FileInputStream(sourceFile).use { input -> input.copyTo(out) }
                        }
                        val publishValues = ContentValues().apply {
                            put(MediaStore.MediaColumns.IS_PENDING, 0)
                        }
                        context.contentResolver.update(insertedUri, publishValues, null, null)
                        return@withContext StoredMediaDestination(
                            contentUri = insertedUri.toString(),
                            filePath = null,
                            savedToMediaStore = true
                        )
                    }
                }
                saveToAppPrivate(sourceFile, fileName, isAudio)
            }

            StorageLocationType.APP_PRIVATE -> saveToAppPrivate(sourceFile, fileName, isAudio)
        }
    }

    private fun saveToAppPrivate(
        sourceFile: File,
        fileName: String,
        isAudio: Boolean
    ): StoredMediaDestination {
        val base = context.getExternalFilesDir(
            if (isAudio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES
        ) ?: File(context.filesDir, "media")
        val targetDir = File(base, "VidLoad").apply { mkdirs() }
        val targetFile = UrlSecurityValidator.resolveInsideDirectory(targetDir, fileName)
        sourceFile.copyTo(targetFile, overwrite = true)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", targetFile)
        return StoredMediaDestination(
            contentUri = uri.toString(),
            filePath = targetFile.absolutePath,
            savedToMediaStore = false
        )
    }

    fun deleteStoredMedia(entity: DownloadEntity) {
        entity.outputFilePath?.let { path ->
            runCatching { File(path).delete() }
        }
        entity.localThumbnailPath?.let { path ->
            runCatching { File(path).delete() }
        }
        entity.outputUri?.let { uriStr ->
            val uri = Uri.parse(uriStr)
            if (uri.scheme == "content" && !uriStr.contains(".fileprovider")) {
                runCatching { context.contentResolver.delete(uri, null, null) }
            }
        }
        // Clean partial file if any
        val partialFile = File(File(context.filesDir, "partial"), "${entity.id}.part")
        if (partialFile.exists()) partialFile.delete()
    }

    fun resolvePlayableUri(entity: DownloadEntity): Uri? {
        val path = entity.outputFilePath
        if (!path.isNullOrBlank()) {
            val file = File(path)
            if (file.exists()) return Uri.fromFile(file)
        }
        return entity.outputUri?.let { Uri.parse(it) }
    }

    fun createShareIntent(entity: DownloadEntity): Intent? {
        val shareUri = resolveShareableUri(entity) ?: return null
        return Intent(Intent.ACTION_SEND).apply {
            type = entity.mimeType
            putExtra(Intent.EXTRA_STREAM, shareUri)
            putExtra(Intent.EXTRA_SUBJECT, entity.title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun createOpenWithIntent(entity: DownloadEntity): Intent? {
        val shareUri = resolveShareableUri(entity) ?: return null
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(shareUri, entity.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun resolveShareableUri(entity: DownloadEntity): Uri? {
        val path = entity.outputFilePath
        if (!path.isNullOrBlank()) {
            val file = File(path)
            if (file.exists()) {
                return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            }
        }
        return entity.outputUri?.let { Uri.parse(it) }
    }
}
