package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        CachedArticleEntity::class,
        WeatherCacheEntity::class,
        WorldClockEntity::class,
        DecisionEvaluationEntity::class,
        DailyNewsDigestEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class MeridianDatabase : RoomDatabase() {
    abstract fun meridianDao(): MeridianDao

    companion object {
        @Volatile
        private var INSTANCE: MeridianDatabase? = null

        fun getInstance(context: Context): MeridianDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MeridianDatabase::class.java,
                    "meridian_pulse_offline.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
