package com.hadaf.app.domain

import org.junit.Assert.*
import org.junit.Test

class ProgressTest {
    @Test fun periodUsesHalfOpenBounds() {
        val records = listOf(Progress.Record("VISION", 10, 1, 2), Progress.Record("TYPE", 20, null, null), Progress.Record("READ", 30, 0, 1))
        assertEquals(2, Progress.inPeriod(records, 10, 30))
        assertEquals(0, Progress.inPeriod(emptyList(), 10, 30))
    }
    @Test fun countsOnlySameLabAndValidScore() {
        val records = listOf(Progress.Record("VISION", 1, 3, 5), Progress.Record("VISION", 2, null, null), Progress.Record("READ", 3, 1, 1))
        assertEquals(Progress.Counts(2, 3, 5), Progress.byLab(records, "VISION"))
        assertEquals(Progress.Counts(0, 0, 0), Progress.byLab(records, "TYPE"))
    }
}
