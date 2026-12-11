package com.hadaf.domain.psychometrics.archive

import com.hadaf.domain.psychometrics.model.ExerciseId
import com.hadaf.domain.psychometrics.model.LaboratoryId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProfileSnapshotTest {

    private fun record(
        day: Long,
        exercise: ExerciseId = ExerciseId.VISION_VISUAL_SEARCH,
        accuracy: Int = 80,
        rts: List<Double> = emptyList(),
        usable: Boolean = true,
        choices: List<Int> = emptyList()
    ) = ProfileSnapshot.SessionRecord(
        id = "s$day-${exercise.name}",
        exerciseId = exercise,
        epochDay = day,
        accuracyPct = accuracy,
        reactionTimesMs = rts,
        correctFlags = if (rts.isEmpty()) emptyList() else List(rts.size) { it % 4 != 0 },
        chosenIndices = choices,
        qualityUsable = usable
    )

    @Test
    fun anEmptyArchiveProducesAStartSentenceAndNoFakeTrend() {
        val snapshot = ProfileSnapshot.build(emptyList(), today = 10L)
        assertEquals(0, snapshot.sessions)
        assertNull(snapshot.overallTrend)
        assertNull(snapshot.timeShape)
        assertTrue(snapshot.headlinesEn.first().contains("No session recorded"))
        assertEquals(LaboratoryId.entries.toSet(), snapshot.untouched().toSet())
    }

    @Test
    fun twoSessionsGiveAdherenceButNoTrend() {
        val snapshot = ProfileSnapshot.build(listOf(record(1), record(3)), today = 4L)
        assertNull(snapshot.overallTrend)
        assertTrue(snapshot.headlinesEn.any { it.contains("at least three sessions") })
        assertEquals(1L, snapshot.adherence.daysSinceLast)
    }

    @Test
    fun sixRisingSessionsProduceAReadableTrendAndAStanding() {
        val records = (0 until 6).map { index ->
            record(index.toLong(), accuracy = 60 + index * 4)
        }
        val snapshot = ProfileSnapshot.build(records, today = 6L)
        assertTrue(snapshot.overallTrend!!.trendIsReal)
        val vision = snapshot.standings.first { it.laboratory == LaboratoryId.VISION }
        assertEquals(6, vision.sessions)
        assertTrue(vision.recentAccuracyPct!! >= 70)
        assertTrue(snapshot.percentileIsReadable())
        assertTrue(snapshot.untouched().contains(LaboratoryId.MEMORY))
    }

    @Test
    fun aTimedSessionYieldsATimeShapeAndAnUntimedOneDoesNot() {
        val rts = List(20) { 420.0 + (it % 5) * 25.0 }
        val timed = ProfileSnapshot.build(listOf(record(1, rts = rts, choices = List(20) { it % 2 })), today = 2L)
        assertTrue(timed.timeShape != null)
        assertTrue(timed.timeShape!!.trials == 20)
        assertTrue(timed.effort != null)

        val untimed = ProfileSnapshot.build(listOf(record(1)), today = 2L)
        assertNull(untimed.timeShape)
        assertNull(untimed.effort)
    }

    @Test
    fun flaggedSessionsStayOutOfTheTrendButAreStillCountedAsSessions() {
        val records = (0 until 6).map { index ->
            record(index.toLong(), accuracy = if (index % 2 == 0) 90 else 40, usable = index % 2 == 0)
        }
        val snapshot = ProfileSnapshot.build(records, today = 6L)
        assertEquals(6, snapshot.sessions)
        val trend = snapshot.overallTrend!!
        assertEquals(3, trend.sessions)
    }

    @Test
    fun theBoundarySentenceIsAlwaysTheLastOne() {
        val snapshot = ProfileSnapshot.build(listOf(record(1), record(2), record(3)), today = 3L)
        assertTrue(snapshot.headlinesEn.last().contains("says nothing about intelligence"))
        assertTrue(snapshot.headlinesFa.last().contains("تشخیص بالینی"))
    }

    @Test
    fun standingsReadoutNamesEveryLaboratoryExactlyOnce() {
        val snapshot = ProfileSnapshot.build(listOf(record(1), record(2)), today = 2L)
        val readout = ProfileSnapshot.standingsReadout(snapshot)
        assertEquals(LaboratoryId.entries.size, readout.size)
        assertEquals(readout.size, readout.map { it.first }.toSet().size)
        assertTrue(readout.all { it.second.contains("sessions") })
    }

    @Test
    fun unflaggedSessionsWithNoClockDoNotInventEffort() {
        val noClock = record(1, accuracy = 90)
        val snapshot = ProfileSnapshot.build(listOf(noClock), today = 1L)
        assertNull(snapshot.effort, "without a clock there is no effort verdict to give")
        assertTrue(snapshot.headlinesEn.any { it.contains("A trend needs") })
    }
}
