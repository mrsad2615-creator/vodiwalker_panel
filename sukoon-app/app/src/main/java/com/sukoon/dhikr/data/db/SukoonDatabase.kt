package com.sukoon.dhikr.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        DhikrEntity::class,
        SessionEntity::class,
        GoalEntity::class,
        GoalProgressEntity::class,
        ReminderEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class SukoonDatabase : RoomDatabase() {
    abstract fun dhikrDao(): DhikrDao
    abstract fun sessionDao(): SessionDao
    abstract fun goalDao(): GoalDao
    abstract fun reminderDao(): ReminderDao

    companion object {
        const val NAME = "sukoon.db"

        @Volatile
        private var instance: SukoonDatabase? = null

        fun get(context: Context): SukoonDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    SukoonDatabase::class.java,
                    NAME,
                )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
    }
}
