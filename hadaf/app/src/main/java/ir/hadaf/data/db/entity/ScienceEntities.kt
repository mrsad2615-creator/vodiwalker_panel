package ir.hadaf.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A scientific reference, stored locally so that the Scientific Library works in airplane mode.
 *
 * [doi] and [pmid] are the identifiers a reader needs to find the source. [verifiedOn] records the
 * date when a maintainer confirmed the reference exists. A reference without a verified date must
 * not be cited by an [EvidenceRecordEntity].
 */
@Entity(
    tableName = "scientific_reference",
    indices = [Index(value = ["reference_id"], unique = true), Index(value = ["doi"])],
)
data class ScientificReferenceEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    @ColumnInfo(name = "reference_id") val referenceId: String,
    @ColumnInfo(name = "authors") val authors: String,
    @ColumnInfo(name = "year") val year: Int,
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "source") val source: String,
    @ColumnInfo(name = "doi") val doi: String?,
    @ColumnInfo(name = "pmid") val pmid: String?,
    @ColumnInfo(name = "url") val url: String?,
    @ColumnInfo(name = "study_type") val studyType: String,
    @ColumnInfo(name = "verified_on") val verifiedOn: String?,
    @ColumnInfo(name = "access_note") val accessNote: String?,
)

/** The evidence link between an exercise outcome and one reference. */
@Entity(
    tableName = "evidence_record",
    indices = [
        Index(value = ["exercise_id"]),
        Index(value = ["reference_row_id"]),
    ],
    foreignKeys = [
        ForeignKey(
            entity = ScientificReferenceEntity::class,
            parentColumns = ["rowId"],
            childColumns = ["reference_row_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
)
data class EvidenceRecordEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "evidence_id") val evidenceId: Long = 0,
    @ColumnInfo(name = "exercise_id") val exerciseId: String,
    @ColumnInfo(name = "metric_id") val metricId: String,
    @ColumnInfo(name = "claim_type") val claimType: String,
    @ColumnInfo(name = "evidence_level") val evidenceLevel: String,
    @ColumnInfo(name = "statement_en") val statementEn: String,
    @ColumnInfo(name = "statement_fa") val statementFa: String,
    @ColumnInfo(name = "reference_row_id") val referenceRowId: Long,
)

/** A reading text, bundled with the application. */
@Entity(
    tableName = "reading_content",
    indices = [Index(value = ["content_id"], unique = true)],
)
data class ReadingContentEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    @ColumnInfo(name = "content_id") val contentId: String,
    @ColumnInfo(name = "language_tag") val languageTag: String,
    @ColumnInfo(name = "title_en") val titleEn: String,
    @ColumnInfo(name = "title_fa") val titleFa: String,
    @ColumnInfo(name = "body_en") val bodyEn: String,
    @ColumnInfo(name = "body_fa") val bodyFa: String,
    @ColumnInfo(name = "difficulty") val difficulty: Int,
    @ColumnInfo(name = "word_count") val wordCount: Int,
    @ColumnInfo(name = "source_en") val sourceEn: String,
    @ColumnInfo(name = "source_fa") val sourceFa: String,
    @ColumnInfo(name = "key_points") val keyPoints: String,
)

/** A comprehension question of a reading text. */
@Entity(
    tableName = "reading_question",
    indices = [Index(value = ["content_id"])],
    foreignKeys = [
        ForeignKey(
            entity = ReadingContentEntity::class,
            parentColumns = ["rowId"],
            childColumns = ["content_row_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class ReadingQuestionEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "question_id") val questionId: Long = 0,
    @ColumnInfo(name = "content_row_id") val contentRowId: Long,
    @ColumnInfo(name = "content_id") val contentId: String,
    @ColumnInfo(name = "order_index") val orderIndex: Int,
    @ColumnInfo(name = "prompt_en") val promptEn: String,
    @ColumnInfo(name = "prompt_fa") val promptFa: String,
    @ColumnInfo(name = "options_en") val optionsEn: String,
    @ColumnInfo(name = "options_fa") val optionsFa: String,
    @ColumnInfo(name = "correct_index") val correctIndex: Int,
    @ColumnInfo(name = "explanation_en") val explanationEn: String,
    @ColumnInfo(name = "explanation_fa") val explanationFa: String,
)
