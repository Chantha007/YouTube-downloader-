package com.chantha.tubevault.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [DownloadEntity::class, SearchHistoryEntity::class],
    version = 1,
    exportSchema = true
)
abstract class TubeVaultDatabase : RoomDatabase() {

    abstract fun downloadDao(): DownloadDao

    companion object {
        @Volatile
        private var instance: TubeVaultDatabase? = null

        fun getInstance(context: Context): TubeVaultDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    TubeVaultDatabase::class.java,
                    "tubevault.db"
                )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
        }
    }
}
