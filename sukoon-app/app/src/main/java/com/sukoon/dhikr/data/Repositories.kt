package com.sukoon.dhikr.data

import com.sukoon.dhikr.data.db.DhikrDao
import com.sukoon.dhikr.data.db.GoalDao
import com.sukoon.dhikr.data.db.ReminderDao
import com.sukoon.dhikr.data.db.SessionDao
import com.sukoon.dhikr.data.db.toDomain
import com.sukoon.dhikr.data.db.toEntity
import com.sukoon.dhikr.domain.logic.SeedContent
import com.sukoon.dhikr.domain.model.Dhikr
import com.sukoon.dhikr.domain.model.Goal
import com.sukoon.dhikr.domain.model.GoalProgressEntry
import com.sukoon.dhikr.domain.model.Reminder
import com.sukoon.dhikr.domain.model.SessionRecord
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class DhikrRepository(private val dao: DhikrDao) {
    val all: Flow<List<Dhikr>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun byId(id: String): Dhikr? = dao.byId(id)?.toDomain()
    fun observeById(id: String): Flow<Dhikr?> = dao.observeById(id).map { it?.toDomain() }

    suspend fun upsert(dhikr: Dhikr) = dao.upsert(dhikr.toEntity())
    suspend fun setFavorite(id: String, favorite: Boolean, nowMs: Long) =
        dao.setFavorite(id, favorite, nowMs)

    suspend fun deleteCustom(id: String) = dao.deleteCustom(id)

    /** Idempotent first-run seeding of the curated library. */
    suspend fun seedIfEmpty() {
        if (dao.count() == 0) {
            dao.insertAll(SeedContent.dhikrs.map { it.toEntity() })
        }
    }

    suspend fun allNow(): List<Dhikr> = dao.all().map { it.toDomain() }
}

class SessionRepository(private val dao: SessionDao) {
    val all: Flow<List<SessionRecord>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun save(session: SessionRecord) = dao.insert(session.toEntity())
    suspend fun clearAll() = dao.clearAll()
    suspend fun allNow(): List<SessionRecord> = dao.all().map { it.toDomain() }
    suspend fun count(): Int = dao.count()
    suspend fun totalCount(): Int = dao.totalCount() ?: 0
}

class GoalRepository(private val dao: GoalDao) {
    val all: Flow<List<Goal>> = dao.observeAll().map { list -> list.map { it.toDomain() } }
    val progress: Flow<List<GoalProgressEntry>> =
        dao.observeAllProgress().map { list -> list.map { it.toDomain() } }

    suspend fun upsert(goal: Goal) = dao.upsert(goal.toEntity())
    suspend fun delete(id: String) {
        dao.deleteProgress(id)
        dao.delete(id)
    }

    suspend fun addProgress(goalId: String, epochDay: Long, count: Int) {
        val entity = GoalProgressEntry(goalId, epochDay, count).toEntity()
        dao.upsertProgress(entity)
    }

    suspend fun allProgressNow(): List<GoalProgressEntry> = dao.allProgress().map { it.toDomain() }
    suspend fun allNow(): List<Goal> = dao.all().map { it.toDomain() }

    suspend fun clearAll() {
        dao.clearProgress()
        dao.clearAll()
    }

    suspend fun importAll(goals: List<Goal>, progress: List<GoalProgressEntry>) {
        goals.forEach { dao.upsert(it.toEntity()) }
        progress.forEach { dao.upsertProgress(it.toEntity()) }
    }
}

class ReminderRepository(private val dao: ReminderDao) {
    val all: Flow<List<Reminder>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun upsert(reminder: Reminder) = dao.upsert(reminder.toEntity())
    suspend fun delete(id: String) = dao.delete(id)
    suspend fun allNow(): List<Reminder> = dao.all().map { it.toDomain() }
    suspend fun clearAll() = dao.clearAll()
}
