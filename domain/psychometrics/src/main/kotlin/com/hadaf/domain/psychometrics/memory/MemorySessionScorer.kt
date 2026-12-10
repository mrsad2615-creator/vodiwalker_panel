package com.hadaf.domain.psychometrics.memory

import com.hadaf.domain.psychometrics.model.RawTrialObservation

/**
 * Turning a MEMORY session into a score, once.
 *
 * The screen must not decide what "correct" means — that is how the four existing laboratories
 * ended up with three different definitions of accuracy. Every protocol here routes through one
 * function, and the function emits the same [RawTrialObservation] log the rest of the pipeline
 * already consumes, so MEMORY inherits the database, the adaptation engine and the reports without
 * a single special case.
 */
object MemorySessionScorer {

    /** One scored trial, as the arena hands it over. */
    data class Answer(
        val trialIndex: Int,
        val correct: Boolean,
        val responseNanos: Long? = null,
        val conditionTag: String = "STANDARD"
    )

    /**
     * @param accuracy the number the stage bar is compared against — a proportion, never a count.
     * @param span the staircase's verdict, for the two span protocols; null otherwise.
     * @param serialPosition the primacy/middle/recency split, for free recall only.
     * @param learningIndex the implicit index, for sequence learning only.
     * @param falseAlarms prospective-memory slips: presses where no cue had fired.
     */
    data class Result(
        val accuracy: Double,
        val observations: List<RawTrialObservation>,
        val span: Int? = null,
        val serialPosition: SerialPositionScorer.Curve? = null,
        val learningIndex: Double? = null,
        val falseAlarms: Int = 0,
        val primaryMetricLabel: String = ""
    )

    fun score(
        protocol: MemoryProtocolId,
        answers: List<Answer>,
        trials: List<MemoryTrialSpec>,
        sessionOnsetNanos: Long
    ): Result {
        val observations = answers.map { answer ->
            RawTrialObservation(
                trialIndex = answer.trialIndex,
                stimulusOnsetNanos = sessionOnsetNanos,
                responseTimestampNanos = answer.responseNanos,
                isSignalTrial = true,
                userRespondedSignal = answer.responseNanos != null,
                isCorrect = answer.correct,
                conditionTag = answer.conditionTag,
                setSize = trials.getOrNull(answer.trialIndex)?.let { trialSize(it) } ?: 4
            )
        }

        val accuracy = if (answers.isEmpty()) 0.0 else answers.count { it.correct }.toDouble() / answers.size

        return when (protocol) {
            MemoryProtocolId.VERBAL_FORWARD_SPAN, MemoryProtocolId.VERBAL_BACKWARD_SPAN -> {
                // Two trials per level, exactly as the arena presents them.
                val attempts = answers.map { answer ->
                    SpanAttempt(level = trials.getOrNull(answer.trialIndex)?.let { spanLevel(it) } ?: 2, correct = answer.correct)
                }
                val span = SpanScorer.score(attempts)
                Result(
                    accuracy = accuracy,
                    observations = observations,
                    span = span.span,
                    primaryMetricLabel = "SPAN_${span.span}"
                )
            }

            MemoryProtocolId.DELAYED_FREE_RECALL -> {
                val study = trials.filterIsInstance<MemoryTrialSpec.FreeRecall>().firstOrNull()
                val recalled = answers.count { it.correct }
                Result(
                    accuracy = accuracy,
                    observations = observations,
                    serialPosition = study?.let {
                        SerialPositionScorer.curve(it.words, it.words.take(recalled))
                    },
                    primaryMetricLabel = "RECALL_${(accuracy * 100).toInt()}"
                )
            }

            MemoryProtocolId.SEQUENCE_LEARNING -> {
                val structured = answers.filter { it.conditionTag == "STRUCTURED" }
                    .mapNotNull { it.responseNanos }
                val random = answers.filter { it.conditionTag == "RANDOM" }
                    .mapNotNull { it.responseNanos }
                // Reaction times arrive in nanoseconds; the index is scale-free either way, but
                // milliseconds keep the report readable.
                val index = if (structured.isEmpty() || random.isEmpty()) {
                    null
                } else {
                    SequenceLearningScorer.learningIndex(
                        structured.map { it / 1_000_000.0 },
                        random.map { it / 1_000_000.0 }
                    )
                }
                Result(
                    accuracy = accuracy,
                    observations = observations,
                    learningIndex = index,
                    primaryMetricLabel = index?.let { "IMPLICIT_${(it * 1000).toInt()}" } ?: "IMPLICIT_NA"
                )
            }

            MemoryProtocolId.PROSPECTIVE_MEMORY -> {
                val falseAlarms = answers.count { it.conditionTag == "FALSE_ALARM" }
                val hit = answers.any { it.correct && it.conditionTag == "TRIGGER" }
                Result(
                    accuracy = accuracy,
                    observations = observations,
                    falseAlarms = falseAlarms,
                    primaryMetricLabel = if (hit && falseAlarms <= 1) "PM_CALIBRATED" else "PM_UNSTABLE"
                )
            }

            else -> Result(
                accuracy = accuracy,
                observations = observations,
                primaryMetricLabel = "ACC_${(accuracy * 100).toInt()}"
            )
        }
    }

    /** The staircase level a span trial belongs to: the number of tokens it demands. */
    private fun spanLevel(trial: MemoryTrialSpec): Int = when (trial) {
        is MemoryTrialSpec.Span -> trial.tokens.size
        else -> 2
    }

    /** The load a trial carries, recorded so the report can plot difficulty against outcome. */
    private fun trialSize(trial: MemoryTrialSpec): Int = when (trial) {
        is MemoryTrialSpec.Span -> trial.tokens.size
        is MemoryTrialSpec.FreeRecall -> trial.words.size
        is MemoryTrialSpec.Pattern -> trial.litCells.size
        is MemoryTrialSpec.Updating -> trial.windowSize
        is MemoryTrialSpec.Sequence -> trial.positions.size
        is MemoryTrialSpec.Prospective -> trial.fillerStream.size
        is MemoryTrialSpec.Pair -> 2
    }
}
