package com.hadaf.core.database.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.hadaf.core.database.HadafDatabase
import com.hadaf.core.database.HadafMigrations
import com.hadaf.core.database.backup.TransactionalBackupManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideHadafDatabase(
        @ApplicationContext context: Context
    ): HadafDatabase {
        return Room.databaseBuilder(
            context,
            HadafDatabase::class.java,
            HadafDatabase.DATABASE_NAME
        )
            .addMigrations(HadafMigrations.MIGRATION_1_2)
            .addCallback(object : RoomDatabase.Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    super.onCreate(db)
                    HadafDatabase.installAppendOnlyLedgerTriggers(db)
                }

                override fun onOpen(db: SupportSQLiteDatabase) {
                    super.onOpen(db)
                    HadafDatabase.installAppendOnlyLedgerTriggers(db)
                }
            })
            .build()
    }

    @Provides
    @Singleton
    fun provideTransactionalBackupManager(
        database: HadafDatabase
    ): TransactionalBackupManager = TransactionalBackupManager(database)
}
