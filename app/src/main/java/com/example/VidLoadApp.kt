package com.example

import android.app.Application
import com.example.data.download.DownloadCoordinator
import com.example.data.download.DownloadNotificationHelper
import com.example.data.local.SettingsRepository
import com.example.data.local.VidLoadDatabase
import com.example.data.media.MediaProcessingService
import com.example.data.media.StorageExporter
import com.example.data.network.MediaInspector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class VidLoadApp : Application() {

    lateinit var database: VidLoadDatabase
        private set
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var mediaInspector: MediaInspector
        private set
    lateinit var mediaProcessingService: MediaProcessingService
        private set
    lateinit var storageExporter: StorageExporter
        private set
    lateinit var notificationHelper: DownloadNotificationHelper
        private set
    lateinit var downloadCoordinator: DownloadCoordinator
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        database = VidLoadDatabase.getInstance(this)
        settingsRepository = SettingsRepository(this)
        mediaInspector = MediaInspector()
        mediaProcessingService = MediaProcessingService(this)
        storageExporter = StorageExporter(this)
        notificationHelper = DownloadNotificationHelper(this).apply { ensureChannel() }
        downloadCoordinator = DownloadCoordinator(
            context = this,
            downloadDao = database.downloadDao(),
            settingsRepository = settingsRepository,
            mediaProcessingService = mediaProcessingService,
            storageExporter = storageExporter
        )

        appScope.launch {
            database.bookmarkDao().insertAllIgnore(VidLoadDatabase.defaultBookmarks)
        }
    }
}
