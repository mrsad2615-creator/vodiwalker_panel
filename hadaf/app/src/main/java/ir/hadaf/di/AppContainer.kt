package ir.hadaf.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import ir.hadaf.BuildInfo
import ir.hadaf.core.time.AndroidMonotonicClock
import ir.hadaf.core.time.MonotonicClock
import ir.hadaf.core.time.WallClock
import ir.hadaf.data.backup.BackupManager
import ir.hadaf.data.db.HadafDatabase
import ir.hadaf.data.prefs.SettingsRepository
import ir.hadaf.data.repo.SessionRepository
import ir.hadaf.science.ScienceSeeder

/**
 * The manual dependency container.
 *
 * HADAF uses manual injection instead of an annotation-processing framework. The reasons are
 * concrete:
 *
 *  - The graph has fewer than twenty objects. A code generator would add a plugin, a compiler pass,
 *    and a generated file to every build for a graph that fits in one readable file.
 *  - The build in this project is verified by hand, and a KSP-based framework cannot be verified
 *    without a full Gradle run. Manual injection can be read and checked.
 *  - A manual container makes the lifetime of every object explicit: one database, one settings
 *    store, one backup manager, for the whole process.
 *
 * Everything is created lazily so that the first frame of the splash screen does not wait for the
 * database to open.
 */
class AppContainer(private val context: Context) {

    private val monotonicClock: MonotonicClock by lazy { AndroidMonotonicClock() }

    val database: HadafDatabase by lazy {
        Room.databaseBuilder(context, HadafDatabase::class.java, HadafDatabase.NAME)
            .addMigrations(*ir.hadaf.data.db.Migrations.ALL)
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .build()
    }

    val settings: SettingsRepository by lazy { SettingsRepository(context) }

    val sessionRepository: SessionRepository by lazy {
        SessionRepository(
            database = database,
            clock = monotonicClock,
            appVersion = BuildInfo.VERSION_NAME,
            refreshHz = BuildInfo.maxRefreshRateHz(context),
            nowEpochMillis = { WallClock.nowEpochMillis() },
        )
    }

    val backupManager: BackupManager by lazy { BackupManager(database) }

    val scienceSeeder: ScienceSeeder by lazy { ScienceSeeder(context, database) }

    val clock: MonotonicClock get() = monotonicClock
}
