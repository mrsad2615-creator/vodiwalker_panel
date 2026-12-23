package com.sukoon.dhikr.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface DhikrDao {
    @Query("SELECT * FROM dhikrs ORDER BY isBuiltIn DESC, createdAtMs ASC")
    fun observeAll(): Flow<List<DhikrEntity>>

    @Query("SELECT * FROM dhikrs")
    suspend fun all(): List<DhikrEntity>

    @Query("SELECT * FROM dhikrs WHERE id = :id")
    suspend fun byId(id: String): DhikrEntity?

    @Query("SELECT * FROM dhikrs WHERE id = :id")
    fun observeById(id: String): Flow<DhikrEntity?>

    @Upsert
    suspend fun upsert(entity: DhikrEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(entities: List<DhikrEntity>)

    @Query("UPDATE dhikrs SET isFavorite = :favorite, updatedAtMs = :now WHERE id = :id")
    suspend fun setFavorite(id: String, favorite: Boolean, now: Long)

    @Query("DELETE FROM dhikrs WHERE id = :id AND isBuiltIn = 0")
    suspend fun deleteCustom(id: String)

    @Query("SELECT COUNT(*) FROM dhikrs")
    suspend fun count(): Int
}

@Dao
interface SessionDao {
    @Query("SELECT * FROM sessions ORDER BY startedAtMs DESC")
    fun observeAll(): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions ORDER BY startedAtMs DESC")
    suspend fun all(): List<SessionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: SessionEntity)

    @Query("DELETE FROM sessions")
    suspend fun clearAll()

    @Query("SELECT COUNT(*) FROM sessions")
    suspend fun count(): Int

    @Query("SELECT SUM(count) FROM sessions")
    suspend fun totalCount(): Int?
}

@Dao
interface GoalDao {
    @Query("SELECT * FROM goals ORDER BY createdAtMs ASC")
    fun observeAll(): Flow<List<GoalEntity>>

    @Query("SELECT * FROM goals")
    suspend fun all(): List<GoalEntity>

    @Upsert
    suspend fun upsert(entity: GoalEntity)

    @Query("DELETE FROM goals WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM goal_progress WHERE goalId = :id")
    suspend fun deleteProgress(id: String)

    @Query("SELECT * FROM goal_progress")
    suspend fun allProgress(): List<GoalProgressEntity>

    @Query("SELECT * FROM goal_progress")
    fun observeAllProgress(): Flow<List<GoalProgressEntity>>

    @Upsert
    suspend fun upsertProgress(entity: GoalProgressEntity)

    @Query("DELETE FROM goals")
    suspend fun clearAll()

    @Query("DELETE FROM goal_progress")
    suspend fun clearProgress()
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders ORDER BY hour ASC, minute ASC")
    fun observeAll(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders")
    suspend fun all(): List<ReminderEntity>

    @Upsert
    suspend fun upsert(entity: ReminderEntity)

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM reminders")
    suspend fun clearAll()
}
