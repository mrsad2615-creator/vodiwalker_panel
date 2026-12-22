package com.hadaf.app.domain

/** A progress count is descriptive, not a cognitive score or an estimate of transfer. */
object Progress {
    data class Counts(val sessions: Int, val correct: Int, val trials: Int)
    data class Record(val lab: String, val createdAt: Long, val correct: Int?, val total: Int?)
    fun byLab(records: List<Record>, lab: String): Counts {
        val matching = records.filter { it.lab == lab }
        val scored = matching.filter { it.correct != null && it.total != null && it.total > 0 && it.correct in 0..it.total }
        return Counts(matching.size, scored.sumOf { it.correct!! }, scored.sumOf { it.total!! })
    }
    fun inPeriod(records: List<Record>, startInclusive: Long, endExclusive: Long): Int {
        require(endExclusive > startInclusive)
        return records.count { it.createdAt >= startInclusive && it.createdAt < endExclusive }
    }
}
