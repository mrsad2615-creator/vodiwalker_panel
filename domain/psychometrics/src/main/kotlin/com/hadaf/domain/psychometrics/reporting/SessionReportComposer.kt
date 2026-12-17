package com.hadaf.domain.psychometrics.reporting

import com.hadaf.domain.psychometrics.composite.CompositeIndex
import com.hadaf.domain.psychometrics.measurement.ScoreBand
import com.hadaf.domain.psychometrics.measurement.StandardScoreScale
import com.hadaf.domain.psychometrics.model.BilingualText
import com.hadaf.domain.psychometrics.model.LaboratoryId
import com.hadaf.domain.psychometrics.quality.SessionQuality

/**
 * The written result: what the app is allowed to say after a session, in both languages, with the
 * caveats attached to the number rather than hidden under it.
 *
 * This exists as a domain object, not as Compose, because the language matters more here than the
 * layout: a training app's most common failure is a sentence that outruns its evidence. Every
 * sentence this composer can emit is fixed, reviewable, and says exactly what the numbers support.
 *
 * Rules
 * 1. A composite with fewer than two reliable components is named as one laboratory, not as an ability.
 * 2. A flagged session produces a caution line before any score line.
 * 3. Nothing claims transfer. The last line of every report says what a training gain is and is not.
 */
object SessionReportComposer {

    /** One laboratory as the report sees it. */
    data class LaboratoryResult(
        val laboratory: LaboratoryId,
        val standardScore: Double?,
        val reliability: Double,
        val sessions: Int
    )

    enum class Tone { POSITIVE, NEUTRAL, CAUTION }

    data class Note(val tone: Tone, val text: BilingualText)

    data class CompositeRow(
        val ability: CompositeIndex.Ability,
        val standardScore: Double?,
        val percentile: Double?,
        val band: BilingualText?,
        val contributors: List<LaboratoryId>,
        val note: BilingualText
    )

    data class Report(
        val headline: BilingualText,
        val composites: List<CompositeRow>,
        val notes: List<Note>,
        val boundary: BilingualText
    )

    fun compose(
        laboratories: List<LaboratoryResult>,
        quality: SessionQuality.Report?,
        ladderStage: Int,
        ladderCleared: Boolean?
    ): Report {
        val components = laboratories.mapNotNull { lab ->
            lab.standardScore?.let {
                CompositeIndex.Component(lab.laboratory, it, lab.reliability)
            }
        }
        val composites = CompositeIndex.composeAll(components).map { result ->
            val band = result.standardScore?.let { score ->
                BilingualText(
                    StandardScoreScale.band(score).labelFa(),
                    StandardScoreScale.band(score).labelEn()
                )
            }
            CompositeRow(
                ability = result.ability,
                standardScore = result.standardScore,
                percentile = result.standardScore?.let { StandardScoreScale.percentile(it) },
                band = band,
                contributors = result.contributors,
                note = BilingualText(result.note, result.note.toEnglishNote())
            )
        }

        val notes = mutableListOf<Note>()

        if (quality != null && quality.flags.isNotEmpty()) {
            val flags = quality.flags.joinToString(", ") { it.name }
            notes += Note(
                tone = Tone.CAUTION,
                text = BilingualText(
                    "این اجرا پرچم کیفیت دارد ($flags)؛ امتیاز ثبت شد ولی نردبان را حرکت نمی‌دهد.",
                    "This run carries quality flags ($flags). It is recorded, but it does not move the path."
                )
            )
        }

        when (ladderCleared) {
            true -> notes += Note(
                Tone.POSITIVE,
                BilingualText(
                    "مرحلهٔ ${ladderStage} پاس شد؛ استاندارد آن واقعاً برآورده شد.",
                    "Stage $ladderStage cleared: its bar was actually met."
                )
            )
            false -> notes += Note(
                Tone.CAUTION,
                BilingualText(
                    "مرحلهٔ ${ladderStage} هنوز باز نشده است. تمرین آزاد است و پاس‌شدن نیست.",
                    "Stage $ladderStage is not cleared yet. Practice stays free; it never unlocks."
                )
            )
            null -> Unit
        }

        val usable = components.count { it.reliability >= 0.60 }
        if (usable < composites.count { it.standardScore != null }) {
            notes += Note(
                Tone.CAUTION,
                BilingualText(
                    "بخشی از نمره‌ها پایایی کافی ندارند و در ترکیب نیامده‌اند.",
                    "Some scores did not reach the reliability floor and are not pooled."
                )
            )
        }

        val headline = when {
            composites.any { (it.percentile ?: 0.0) >= 84.0 } ->
                BilingualText("بالاتر از میانگین در بخشی از پروفایل", "Above average in part of the profile")
            composites.all { it.standardScore == null } ->
                BilingualText("هنوز دادهٔ کافی برای نمایه وجود ندارد", "Not enough data for a profile yet")
            else -> BilingualText("نمایهٔ این دوره", "This cycle's profile")
        }

        return Report(
            headline = headline,
            composites = composites,
            notes = notes,
            boundary = BilingualText(
                "این اعداد پیشرفت در همان تکلیف را نشان می‌دهند، نه افزایش هوش عمومی، نه درمان، و نه انتقال تضمین‌شده به زندگی روزمره.",
                "These numbers describe improvement on the trained task — not general intelligence, not treatment, and not guaranteed transfer to daily life."
            )
        )
    }

    private fun com.hadaf.domain.psychometrics.measurement.ScoreBand.labelFa(): String = when (this) {
        com.hadaf.domain.psychometrics.measurement.ScoreBand.EXCEPTIONALLY_LOW -> "بسیار پایین"
        com.hadaf.domain.psychometrics.measurement.ScoreBand.WELL_BELOW_AVERAGE -> "خوب زیر میانگین"
        com.hadaf.domain.psychometrics.measurement.ScoreBand.BELOW_AVERAGE -> "زیر میانگین"
        com.hadaf.domain.psychometrics.measurement.ScoreBand.AVERAGE -> "میانگین"
        com.hadaf.domain.psychometrics.measurement.ScoreBand.ABOVE_AVERAGE -> "بالای میانگین"
        com.hadaf.domain.psychometrics.measurement.ScoreBand.WELL_ABOVE_AVERAGE -> "خوب بالای میانگین"
        com.hadaf.domain.psychometrics.measurement.ScoreBand.EXCEPTIONALLY_HIGH -> "بسیار بالا"
    }

    private fun com.hadaf.domain.psychometrics.measurement.ScoreBand.labelEn(): String = when (this) {
        com.hadaf.domain.psychometrics.measurement.ScoreBand.EXCEPTIONALLY_LOW -> "Exceptionally low"
        com.hadaf.domain.psychometrics.measurement.ScoreBand.WELL_BELOW_AVERAGE -> "Well below average"
        com.hadaf.domain.psychometrics.measurement.ScoreBand.BELOW_AVERAGE -> "Below average"
        com.hadaf.domain.psychometrics.measurement.ScoreBand.AVERAGE -> "Average"
        com.hadaf.domain.psychometrics.measurement.ScoreBand.ABOVE_AVERAGE -> "Above average"
        com.hadaf.domain.psychometrics.measurement.ScoreBand.WELL_ABOVE_AVERAGE -> "Well above average"
        com.hadaf.domain.psychometrics.measurement.ScoreBand.EXCEPTIONALLY_HIGH -> "Exceptionally high"
    }

    private fun String.toEnglishNote(): String = when {
        contains("زیر آستانهٔ پایایی") -> "Some components fell below the reliability floor and were set aside."
        contains("فقط یک مؤلفه") -> "Only one component is present; this score is that component, no more."
        contains("استقلال") -> "The standard error assumes independent components; construct correlation violates that."
        contains("اندازه‌گیری نشده") -> "Every available component was reliable, but not every member of this ability was measured."
        else -> "No composite could be formed."
    }
}
