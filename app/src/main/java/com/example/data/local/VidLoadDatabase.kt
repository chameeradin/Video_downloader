package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [DownloadEntity::class, BrowserBookmarkEntity::class],
    version = 1,
    exportSchema = false
)
abstract class VidLoadDatabase : RoomDatabase() {
    abstract fun downloadDao(): DownloadDao
    abstract fun bookmarkDao(): BookmarkDao

    companion object {
        @Volatile
        private var INSTANCE: VidLoadDatabase? = null

        fun getInstance(context: Context): VidLoadDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    VidLoadDatabase::class.java,
                    "vid_load_db"
                ).build().also { INSTANCE = it }
            }
        }

        val defaultBookmarks: List<BrowserBookmarkEntity> = listOf(
            BrowserBookmarkEntity(
                url = "https://archive.org/details/movies",
                title = "Internet Archive Movies",
                category = "Open Archive"
            ),
            BrowserBookmarkEntity(
                url = "https://commons.wikimedia.org/wiki/Category:Videos",
                title = "Wikimedia Commons Videos",
                category = "Creative Commons"
            ),
            BrowserBookmarkEntity(
                url = "https://www.blender.org/about/projects/",
                title = "Blender Open Movies",
                category = "Open Cinema"
            ),
            BrowserBookmarkEntity(
                url = "https://images.nasa.gov/",
                title = "NASA Image & Video Library",
                category = "Public Domain"
            )
        )
    }
}
