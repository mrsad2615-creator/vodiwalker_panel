package ir.hadaf.science

import android.content.Context
import ir.hadaf.data.db.HadafDatabase
import ir.hadaf.data.db.entity.EvidenceRecordEntity
import ir.hadaf.data.db.entity.ReadingContentEntity
import ir.hadaf.data.db.entity.ReadingQuestionEntity
import ir.hadaf.data.db.entity.ScientificReferenceEntity
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Loads the bundled scientific registry and reading library into the database on first launch.
 *
 * The assets are the source of truth. The database is a read cache: the Scientific Library screen
 * reads from Room so that it works in airplane mode and so that a search query does not need to
 * parse JSON on every keystroke.
 *
 * Seeding is idempotent. A reference is inserted with `REPLACE` on its id, so running the seeder
 * twice does not duplicate anything, and a new release that fixes a reference year updates the row
 * instead of adding a second one.
 */
class ScienceSeeder(
    private val context: Context,
    private val database: HadafDatabase,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun seedIfEmpty() {
        val dao = database.scienceDao()
        if (dao.readingContentCount() == 0) seedReading()
        seedReferences()
    }

    private suspend fun seedReferences() {
        val raw = context.assets.open(REFERENCES_ASSET).bufferedReader().use { it.readText() }
        val payload = json.decodeFromString(ReferenceFile.serializer(), raw)
        val dao = database.scienceDao()

        val rows = payload.references.map { reference ->
            ScientificReferenceEntity(
                referenceId = reference.id,
                authors = reference.authors,
                year = reference.year,
                title = reference.title,
                source = reference.source,
                doi = reference.doi,
                pmid = reference.pmid,
                url = reference.url,
                studyType = reference.studyType,
                verifiedOn = reference.verifiedOn,
                accessNote = reference.accessNote,
            )
        }
        dao.insertReferences(rows)

        val rowIdByReference = rows.mapNotNull { row ->
            dao.reference(row.referenceId)?.let { it.referenceId to it.rowId }
        }.toMap()

        // Evidence records are derived from the catalogue claims, so a claim that names a reference
        // that does not exist becomes a missing row instead of a silent lie. The check below makes
        // that impossible to ship.
        val evidence = mutableListOf<EvidenceRecordEntity>()
        for (info in ExerciseCatalog.all()) {
            for (claim in info.claims) {
                for (referenceId in claim.referenceIds) {
                    val rowId = rowIdByReference[referenceId]
                        ?: error(
                            "Exercise ${info.id} cites $referenceId, which is not in references.json. " +
                                "Add the reference or remove the claim.",
                        )
                    evidence += EvidenceRecordEntity(
                        exerciseId = info.id,
                        metricId = claim.claimType.id,
                        claimType = claim.claimType.id,
                        evidenceLevel = claim.level.code,
                        statementEn = claim.statementEn,
                        statementFa = claim.statementFa,
                        referenceRowId = rowId,
                    )
                }
            }
        }
        dao.insertEvidence(evidence)
    }

    private suspend fun seedReading() {
        val raw = context.assets.open(READING_ASSET).bufferedReader().use { it.readText() }
        val payload = json.decodeFromString<ReadingFile>(raw)
        val dao = database.scienceDao()
        for (item in payload.items) {
            val keyPointsJson = json.encodeToString(
                kotlinx.serialization.builtins.ListSerializer(KeyPointDto.serializer()),
                item.keyPoints,
            )
            val contentRowId = dao.insertReadingContent(
                ReadingContentEntity(
                    contentId = item.id,
                    languageTag = item.language,
                    titleEn = item.titleEn,
                    titleFa = item.titleFa,
                    bodyEn = item.bodyEn,
                    bodyFa = item.bodyFa,
                    difficulty = item.difficulty,
                    wordCount = item.bodyEn.split(Regex("\\s+")).count { it.isNotBlank() },
                    sourceEn = item.sourceEn,
                    sourceFa = item.sourceFa,
                    keyPoints = keyPointsJson,
                ),
            )
            val questions = item.questions.mapIndexed { index, question ->
                ReadingQuestionEntity(
                    contentRowId = contentRowId,
                    contentId = item.id,
                    orderIndex = index,
                    promptEn = question.promptEn,
                    promptFa = question.promptFa,
                    optionsEn = json.encodeToString(
                        kotlinx.serialization.builtins.ListSerializer(
                            kotlinx.serialization.builtins.serializer<String>(),
                        ),
                        question.optionsEn,
                    ),
                    optionsFa = json.encodeToString(
                        kotlinx.serialization.builtins.ListSerializer(
                            kotlinx.serialization.builtins.serializer<String>(),
                        ),
                        question.optionsFa,
                    ),
                    correctIndex = question.correctIndex,
                    explanationEn = question.explanationEn,
                    explanationFa = question.explanationFa,
                )
            }
            dao.insertReadingQuestions(questions)
        }
    }

    companion object {
        const val REFERENCES_ASSET = "science/references.json"
        const val READING_ASSET = "science/reading.json"
    }
}

@Serializable
private data class ReferenceFile(val references: List<ReferenceDto>)

@Serializable
private data class ReferenceDto(
    val id: String,
    val authors: String,
    val year: Int,
    val title: String,
    val source: String,
    val doi: String? = null,
    val pmid: String? = null,
    val url: String? = null,
    val studyType: String,
    val verifiedOn: String? = null,
    val accessNote: String? = null,
    val verification: String? = null,
)

@Serializable
private data class ReadingFile(val items: List<ReadingItemDto>)

@Serializable
private data class ReadingItemDto(
    val id: String,
    val language: String,
    val titleEn: String,
    val titleFa: String,
    val bodyEn: String,
    val bodyFa: String,
    val difficulty: Int,
    val sourceEn: String,
    val sourceFa: String,
    val keyPoints: List<KeyPointDto>,
    val questions: List<QuestionDto>,
)

@Serializable
private data class KeyPointDto(
    val id: String,
    val ideaEn: String,
    val ideaFa: String,
    val keywords: List<String>,
)

@Serializable
private data class QuestionDto(
    val promptEn: String,
    val promptFa: String,
    val optionsEn: List<String>,
    val optionsFa: List<String>,
    /**
     * The asset uses camelCase. The annotation keeps the mapping explicit so that renaming a Kotlin
     * field does not silently break a shipped asset file.
     */
    @SerialName("correctIndex") val correctIndex: Int,
    val explanationEn: String,
    val explanationFa: String,
)
