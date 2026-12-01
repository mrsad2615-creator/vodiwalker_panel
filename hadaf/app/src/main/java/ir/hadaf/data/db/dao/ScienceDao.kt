package ir.hadaf.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import ir.hadaf.data.db.entity.EvidenceRecordEntity
import ir.hadaf.data.db.entity.ReadingContentEntity
import ir.hadaf.data.db.entity.ReadingQuestionEntity
import ir.hadaf.data.db.entity.ScientificReferenceEntity
import kotlinx.coroutines.flow.Flow

/** The local scientific registry and the bundled reading library. */
@Dao
interface ScienceDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReferences(references: List<ScientificReferenceEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvidence(records: List<EvidenceRecordEntity>)

    @Query("SELECT * FROM scientific_reference ORDER BY year DESC, authors ASC")
    fun references(): Flow<List<ScientificReferenceEntity>>

    @Query("SELECT * FROM scientific_reference ORDER BY year DESC, authors ASC")
    suspend fun referencesOnce(): List<ScientificReferenceEntity>

    @Query("SELECT * FROM scientific_reference WHERE reference_id = :referenceId LIMIT 1")
    suspend fun reference(referenceId: String): ScientificReferenceEntity?

    @Query("SELECT * FROM evidence_record WHERE exercise_id = :exerciseId")
    fun evidenceFor(exerciseId: String): Flow<List<EvidenceRecordEntity>>

    @Query("SELECT * FROM evidence_record WHERE exercise_id = :exerciseId")
    suspend fun evidenceForOnce(exerciseId: String): List<EvidenceRecordEntity>

    @Query("SELECT * FROM evidence_record")
    suspend fun allEvidence(): List<EvidenceRecordEntity>

    @Query("SELECT COUNT(*) FROM scientific_reference")
    fun referenceCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReadingContent(content: ReadingContentEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReadingQuestions(questions: List<ReadingQuestionEntity>)

    @Transaction
    suspend fun insertReadingUnit(
        content: ReadingContentEntity,
        questions: List<ReadingQuestionEntity>,
    ) {
        val rowId = insertReadingContent(content)
        insertReadingQuestions(questions.map { it.copy(contentRowId = rowId) })
    }

    @Query("SELECT * FROM reading_content WHERE language_tag = :language ORDER BY difficulty ASC")
    fun readingContent(language: String): Flow<List<ReadingContentEntity>>

    @Query("SELECT * FROM reading_content WHERE content_id = :contentId LIMIT 1")
    suspend fun readingContentById(contentId: String): ReadingContentEntity?

    @Query("SELECT * FROM reading_content WHERE language_tag = :language ORDER BY difficulty ASC")
    suspend fun readingContentOnce(language: String): List<ReadingContentEntity>

    @Query("SELECT * FROM reading_question WHERE content_id = :contentId ORDER BY order_index")
    suspend fun questionsFor(contentId: String): List<ReadingQuestionEntity>

    @Query("SELECT COUNT(*) FROM reading_content")
    suspend fun readingContentCount(): Int
}
