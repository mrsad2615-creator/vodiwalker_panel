package com.hadaf.domain.psychometrics.ladder

import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.BilingualText
import kotlin.math.roundToInt

/**
 * The 36-stage training ladder.
 *
 * The retired model exposed a 1–10 difficulty rung that a user could slide freely. That is a
 * settings panel, not a training path. This object replaces it with a path:
 *
 * ```
 * 6 phases × 6 steps = 36 stages · 39 protocols → 1404 stages · 234 gates
 * ```
 *
 * Three dials move on every stage, and at least one of them always moves:
 *
 * ```
 * load   = 1 + round(9  · (stage − 1) / 35)          engine load, 1 … 10
 * axis   =     round(100 · (stage − 1) / 35)          protocol axis, 0 … 100 %
 * bar    = 70 + round(23  · (stage − 1) / 35)         pass bar, 70 … 94 %
 *          + 1 when the stage is a gate
 * score  = bar − 6                                    the score already folds speed in
 * ```
 *
 * Everything here is pure: no Android types, no clock, no persistence. That keeps the ladder
 * testable on the JVM and lets the Compose layer and the repository share one authority.
 *
 * Honesty note: the bars are design hypotheses, not psychometric norms. The design record
 * (`docs/STAGE_LADDER_36_FA.md`) states the four observations that would falsify them.
 */
object StageLadder {

    /** Stages inside one phase. The last one of each phase is a gate. */
    const val STEPS_PER_PHASE: Int = 6

    /** Number of phases in a protocol's path. */
    const val PHASE_COUNT: Int = 6

    /** Total stages per protocol: 6 × 6. */
    const val STAGE_COUNT: Int = PHASE_COUNT * STEPS_PER_PHASE

    /** Lowest pass bar of the ladder, in percent. */
    const val BASE_PASS_BAR: Int = 70

    /** Highest pass bar of the ladder, in percent. */
    const val CEILING_PASS_BAR: Int = 93

    /** The score bar sits this far under the pass bar: the score already folds speed in. */
    const val SCORE_MARGIN: Int = 6

    /** The retired 25-stage ladder, kept only so persisted progress can be lifted. */
    const val LEGACY_STAGE_COUNT: Int = 25

    // ── phases ────────────────────────────────────────────────────────────────────────────

    enum class Phase(
        val index: Int,
        val title: BilingualText,
        val question: BilingualText,
        val glyph: String
    ) {
        FOUNDATION(
            index = 1,
            title = BilingualText("بنیاد", "Foundation"),
            question = BilingualText("الگوی محرک را می‌شناسم؟", "Do I know the stimulus pattern?"),
            glyph = "st-basis"
        ),
        CONSOLIDATION(
            index = 2,
            title = BilingualText("تثبیت", "Consolidation"),
            question = BilingualText("همان دقت با محرک کوتاه‌تر؟", "Same accuracy, shorter stimulus?"),
            glyph = "st-fix"
        ),
        ACCELERATION(
            index = 3,
            title = BilingualText("تسریع", "Acceleration"),
            question = BilingualText("بار بیشتر، خطای کمتر؟", "More load, fewer errors?"),
            glyph = "st-bolt2"
        ),
        INTEGRATION(
            index = 4,
            title = BilingualText("ترکیب", "Integration"),
            question = BilingualText("با محرک منحرف‌کننده هم؟", "Even with distractors?"),
            glyph = "st-mesh"
        ),
        MASTERY(
            index = 5,
            title = BilingualText("تسلط", "Mastery"),
            question = BilingualText("با کمترین اخطار؟", "At speed, without warnings?"),
            glyph = "st-crown"
        ),
        VERIFICATION(
            index = 6,
            title = BilingualText("بررسی", "Verification"),
            question = BilingualText("در سخت‌ترین پیکربندی؟", "At the ceiling, unaided?"),
            glyph = "st-seal"
        );

        companion object {
            fun of(index: Int): Phase = Phase.entries[(index - 1).coerceIn(0, Phase.entries.lastIndex)]
        }
    }

    // ── the three dials ───────────────────────────────────────────────────────────────────

    /** Everything one stage is measured by, computed once. */
    data class Dials(
        val stage: Int,
        val load: Int,
        val axisPercent: Int,
        val passBar: Int,
        val scoreBar: Int,
        val isGate: Boolean,
        val isFinalExam: Boolean
    )

    /** Clamps any integer into 1 … [STAGE_COUNT]. */
    fun clamp(stage: Int): Int = stage.coerceIn(1, STAGE_COUNT)

    /** Phase number (1 … 6) that owns this stage. */
    fun phaseIndex(stage: Int): Int = (clamp(stage) - 1) / STEPS_PER_PHASE + 1

    /** The phase object that owns this stage. */
    fun phaseOf(stage: Int): Phase = Phase.of(phaseIndex(stage))

    /** Position inside the phase, 1 … 6. */
    fun stepInPhase(stage: Int): Int = (clamp(stage) - 1) % STEPS_PER_PHASE + 1

    /**
     * A gate is the last stage of a phase. It is run without mid-run hints, and its bar sits one
     * point above the smooth ramp, so a gate is never easier than the step that led to it.
     */
    fun isGate(stage: Int): Boolean = stepInPhase(stage) == STEPS_PER_PHASE

    /** The last stage of the whole ladder — the verification exam of the protocol. */
    fun isFinalExam(stage: Int): Boolean = clamp(stage) == STAGE_COUNT

    /** Engine load, 1 … 10, spread evenly across the ladder. */
    fun load(stage: Int): Int {
        val index = clamp(stage) - 1
        val raw = 1 + (9.0 * index / (STAGE_COUNT - 1)).roundToInt()
        return raw.coerceIn(1, 10)
    }

    /**
     * Position along the protocol's own difficulty axis, 0 … 100 %.
     *
     * This dial moves on **every** stage, which is what guarantees that no two neighbouring
     * stages are the same stage with a different label.
     */
    fun axisPercent(stage: Int): Int {
        val index = clamp(stage) - 1
        return (100.0 * index / (STAGE_COUNT - 1)).roundToInt().coerceIn(0, 100)
    }

    /** The accuracy that counts as cleared for this stage, in percent. */
    fun passBar(stage: Int): Int {
        val index = clamp(stage) - 1
        val ramped = BASE_PASS_BAR + (23.0 * index / (STAGE_COUNT - 1)).roundToInt()
        val withGate = ramped + if (isGate(stage)) 1 else 0
        return withGate.coerceIn(BASE_PASS_BAR, CEILING_PASS_BAR + 1)
    }

    /** The score that counts as cleared: the pass bar minus [SCORE_MARGIN]. */
    fun scoreBar(stage: Int): Int = passBar(stage) - SCORE_MARGIN

    /** All three dials for one stage. */
    fun dials(stage: Int): Dials {
        val safe = clamp(stage)
        return Dials(
            stage = safe,
            load = load(safe),
            axisPercent = axisPercent(safe),
            passBar = passBar(safe),
            scoreBar = scoreBar(safe),
            isGate = isGate(safe),
            isFinalExam = isFinalExam(safe)
        )
    }

    // ── naming ───────────────────────────────────────────────────────────────────────────

    /**
     * Stage label: «بنیاد ۲» for a step, «آزمون بنیاد» for a gate, «نگهداشت» once the
     * whole protocol is cleared.
     */
    fun stageName(stage: Int, language: AppLanguage, cleared: Int = 0): String {
        if (cleared >= STAGE_COUNT) {
            return if (language == AppLanguage.FA) "نگهداشت" else "Maintenance"
        }
        val safe = clamp(stage)
        val phase = phaseOf(safe)
        val step = stepInPhase(safe)
        return if (isGate(safe)) {
            if (language == AppLanguage.FA) "آزمون ${phase.title.fa}" else "${phase.title.en} gate"
        } else {
            val digits = if (language == AppLanguage.FA) faDigits(step) else step.toString()
            "${phase.title.resolve(language)} $digits"
        }
    }

    /** «۲ از ۳۶» in Persian — a bare 2/36 inverts under bidi and reads as 36/2. */
    fun stageFraction(stage: Int, language: AppLanguage): String {
        val safe = clamp(stage)
        return if (language == AppLanguage.FA) {
            "${faDigits(safe)} از ${faDigits(STAGE_COUNT)}"
        } else {
            "$safe / $STAGE_COUNT"
        }
    }

    // ── sequential unlocking ─────────────────────────────────────────────────────────────

    /** The first stage this protocol has not cleared yet (1 … 36). */
    fun frontier(cleared: Int): Int = (cleared.coerceIn(0, STAGE_COUNT) + 1).coerceAtMost(STAGE_COUNT)

    /** True when the stage has been passed. */
    fun isCleared(cleared: Int, stage: Int): Boolean = clamp(stage) <= cleared.coerceIn(0, STAGE_COUNT)

    /**
     * True when the stage may be started. Stage *n + 1* opens only after *n* is cleared — there
     * is no free sliding, and no skipping a gate.
     */
    fun isUnlocked(cleared: Int, stage: Int): Boolean =
        clamp(stage) <= frontier(cleared) || isCleared(cleared, stage)

    /** True when the whole protocol is done and it enters maintenance. */
    fun isMaintenance(cleared: Int): Boolean = cleared.coerceIn(0, STAGE_COUNT) >= STAGE_COUNT

    /**
     * What a cleared session does to the progress counter.
     *
     * A clear advances the frontier by exactly one stage when the session was the current stage;
     * replaying an older stage never moves the frontier and never pushes it backwards.
     */
    fun clearedAfterSession(cleared: Int, stage: Int, passed: Boolean): Int {
        val current = cleared.coerceIn(0, STAGE_COUNT)
        if (!passed) return current
        return if (clamp(stage) == frontier(current)) (current + 1).coerceAtMost(STAGE_COUNT) else current
    }

    // ── what the result screen offers next ───────────────────────────────────────────────

    /**
     * The three things a finished session can lead to.
     *
     * The point of putting this in the domain rather than in a composable is that five screens ask
     * the same question — *what now?* — and five screens must not answer it five ways.
     */
    enum class AdvanceAction {
        /** The open stage is ahead of the one just played: offer it. */
        ADVANCE,

        /** The bar was not reached: the same stage is the only honest next step. */
        REPEAT,

        /** Practice is over: the open stage has not been run yet. */
        START_OPEN,

        /** All [STAGE_COUNT] stages are cleared: everything from here is maintenance. */
        MAINTENANCE
    }

    /**
     * What to offer after a session.
     *
     * @param stage the stage that was actually played.
     * @param passed `true` cleared, `false` fell short, `null` for practice (which moves nothing).
     * @param cleared how many stages of this protocol stand cleared *after* the session.
     */
    data class AdvanceOffer(
        val nextStage: Int,
        val action: AdvanceAction,
        val isLocked: Boolean
    ) {
        /** The stage to start if the offer is taken. */
        val runnableStage: Int get() = nextStage
    }

    fun advanceOffer(stage: Int, passed: Boolean?, cleared: Int): AdvanceOffer {
        val safeCleared = cleared.coerceIn(0, STAGE_COUNT)
        val open = frontier(safeCleared)
        return when {
            safeCleared >= STAGE_COUNT -> AdvanceOffer(
                nextStage = clamp(stage),
                action = AdvanceAction.MAINTENANCE,
                isLocked = false
            )
            // A practice run records a session but never unlocks anything, so it is offered the
            // stage that was already open — never a stage it did not earn.
            passed == null -> AdvanceOffer(open, AdvanceAction.START_OPEN, isLocked = false)
            passed -> AdvanceOffer(open, AdvanceAction.ADVANCE, isLocked = false)
            else -> AdvanceOffer(
                nextStage = clamp(stage),
                action = AdvanceAction.REPEAT,
                // The way forward is not hidden, it is closed: the screen shows the next stage and
                // the number of points that stand between this run and it.
                isLocked = true
            )
        }
    }

    // ── the one-sentence delta ───────────────────────────────────────────────────────────

    /**
     * What changed between this stage and the one before it, always in one sentence. The stage
     * sheet, the arena plate and the result card all read this string, so the app can never
     * disagree with itself about why a stage is harder.
     */
    fun delta(stage: Int, language: AppLanguage): String {
        val safe = clamp(stage)
        val fa = language == AppLanguage.FA
        if (safe == 1) {
            return if (fa) "شروع مسیر — دقت، بدون فشار زمان." else "Start of the path — accuracy, no time pressure."
        }
        val bar = passBar(safe)
        val previousLoad = load(safe - 1)
        val currentLoad = load(safe)
        val axis = axisPercent(safe)
        return when {
            isGate(safe) -> if (fa) {
                "دروازهٔ ${stageName(safe, language)}: بدون راهنما، با آستانهٔ ${faDigits(bar)} درصد."
            } else {
                "${stageName(safe, language)}: unaided, at $bar% accuracy."
            }
            currentLoad > previousLoad -> if (fa) {
                "بار موتور ${faDigits(previousLoad)} → ${faDigits(currentLoad)} · آستانه ${faDigits(bar)} درصد · محور ${faDigits(axis)} درصد."
            } else {
                "Engine load $previousLoad → $currentLoad, bar $bar%, axis $axis%."
            }
            bar > passBar(safe - 1) -> if (fa) {
                "همان بار، آستانهٔ سخت‌تر: ${faDigits(passBar(safe - 1))} → ${faDigits(bar)} درصد · محور ${faDigits(axis)} درصد."
            } else {
                "Same load, harder bar: ${passBar(safe - 1)}% → $bar%, axis $axis%."
            }
            else -> if (fa) {
                "همان بار و همان آستانه؛ محور پروتکل جلو می‌رود: ${faDigits(axis)} درصد."
            } else {
                "Same load and bar; the protocol axis advances to $axis%."
            }
        }
    }

    // ── migration ───────────────────────────────────────────────────────────────────────

    /**
     * Lifts progress recorded on the retired 25-stage ladder onto this one, proportionally, so a
     * user who had cleared «تثبیت» stays inside «تثبیت» instead of losing or inflating progress.
     */
    fun migrateFromLegacyStages(clearedLegacy: Int): Int {
        val safe = clearedLegacy.coerceIn(0, LEGACY_STAGE_COUNT)
        return (safe.toDouble() * STAGE_COUNT / LEGACY_STAGE_COUNT).roundToInt().coerceIn(0, STAGE_COUNT)
    }

    /**
     * Lifts a 1–10 difficulty rung (the pre-ladder model) onto the ladder. The rung keeps its
     * relative position; a rung of 1 lands on stage 1, a rung of 10 on stage 36.
     */
    fun migrateFromLegacyLevel(level: Int): Int {
        val safe = level.coerceIn(1, 10)
        return (1 + 35.0 * (safe - 1) / 9).roundToInt().coerceIn(1, STAGE_COUNT)
    }

    /**
     * Reads the three persisted numbers of one protocol into a cleared count.
     *
     * Order matters: a row written by the ladder wins, then a row written before the ladder but
     * after the 25-stage era, then a row that only knows the old 1–10 rung. The result is always
     * in `0 … 36` and never exceeds what the row can prove — a migration must not hand out stages
     * the user never walked.
     */
    fun clearedFromPersisted(
        clearedStages: Int,
        currentStage: Int,
        legacyDifficultyLevel: Int
    ): Int = when {
        clearedStages > 0 -> clearedStages.coerceIn(0, STAGE_COUNT)
        currentStage > 1 -> (currentStage - 1).coerceIn(0, STAGE_COUNT)
        legacyDifficultyLevel > 1 -> migrateFromLegacyLevel(legacyDifficultyLevel) - 1
        else -> 0
    }

    /** Every stage of one phase, in order — used by the stage sheet and the path map. */
    fun stagesOfPhase(phase: Phase): IntRange {
        val first = (phase.index - 1) * STEPS_PER_PHASE + 1
        return first..(first + STEPS_PER_PHASE - 1)
    }

    /** A whole ladder, computed once — handy for previews, tests and the path map. */
    fun allStages(): List<Dials> = (1..STAGE_COUNT).map(::dials)

    /** Persian digits for labels; the UI never composes its own numeral strings. */
    fun faDigits(value: Int): String {
        val digits = charArrayOf('۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹')
        val raw = value.toString()
        val out = StringBuilder(raw.length)
        for (ch in raw) {
            out.append(if (ch in '0'..'9') digits[ch - '0'] else ch)
        }
        return out.toString()
    }
}
