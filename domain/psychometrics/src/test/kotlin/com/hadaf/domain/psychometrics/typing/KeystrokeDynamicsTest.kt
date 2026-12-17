package com.hadaf.domain.psychometrics.typing

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KeystrokeDynamicsTest {

    private fun stroke(character: String, latency: Double, correct: Boolean = true) =
        KeystrokeDynamics.Stroke(character, latency, correct)

    @Test
    fun handsAndFingersFollowTheStandardLayout() {
        assertEquals("right", KeystrokeDynamics.hand("ب"))
        assertEquals("left", KeystrokeDynamics.hand("د"))
        assertEquals("space", KeystrokeDynamics.hand(" "))
        assertTrue(KeystrokeDynamics.isSameFinger("ب", "ی"))
        assertFalse(KeystrokeDynamics.isSameFinger("ب", "د"))
        assertTrue(KeystrokeDynamics.isSameFinger("ب", "\u200c"))
    }

    @Test
    fun theSlowestTransitionIsReportedWithItsCause() {
        val strokes = mutableListOf(stroke("ب", 200.0))
        repeat(4) { strokes += stroke("ی", 240.0) }
        repeat(4) { strokes += stroke("د", 520.0) }
        val report = KeystrokeDynamics.analyse(strokes)
        assertEquals(2, report.digraphs.size)
        assertTrue(report.slowest != null)
        assertTrue(report.noteEn.contains("Slowest transition"))
    }

    @Test
    fun hesitationsAreCountedSeparatelyAndNotFoldedIntoDigraphs() {
        val strokes = mutableListOf(stroke("ب", 200.0))
        repeat(3) { strokes += stroke("ی", 240.0) }
        strokes += stroke("د", 4000.0)
        val report = KeystrokeDynamics.analyse(strokes)
        assertTrue(report.hesitationShare > 0.0)
        assertTrue(report.digraphs.none { it.medianMs > 900.0 })
        assertTrue(KeystrokeDynamics.isHesitant(report))
    }

    @Test
    fun aLogTooShortForDigraphsStillReportsTheMedian() {
        val report = KeystrokeDynamics.analyse(listOf(stroke("ب", 300.0), stroke("ی", 320.0)))
        assertTrue(report.digraphs.isEmpty())
        assertTrue(report.noteEn.contains("at least four"))
    }

    @Test
    fun drillTargetsAreDistinctByTheirSecondKey() {
        val strokes = mutableListOf(stroke("ب", 200.0))
        repeat(5) { strokes += stroke("ی", 600.0) }
        repeat(5) { strokes += stroke("د", 500.0) }
        repeat(5) { strokes += stroke("ب", 400.0) }
        val report = KeystrokeDynamics.analyse(strokes)
        val targets = KeystrokeDynamics.drillTargets(report)
        assertEquals(targets.size, targets.distinctBy { it.to }.size)
        assertTrue(targets.isNotEmpty())
    }

    @Test
    fun speedAndAccuracyAreComputedFromWhatWasTyped() {
        val strokes = List(50) { stroke("ب", 240.0) }
        val fast = KeystrokeDynamics.wpm(strokes)
        val slow = KeystrokeDynamics.wpm(List(50) { stroke("ب", 480.0) })
        assertTrue(fast > slow)
        assertEquals(0.0, KeystrokeDynamics.wpm(emptyList()))
        assertTrue(KeystrokeDynamics.accuracy(strokes, corrections = 0) == 1.0)
        assertTrue(KeystrokeDynamics.accuracy(strokes, corrections = 10) < 1.0)
        assertEquals(0.0, KeystrokeDynamics.accuracy(emptyList(), 3))
    }
}
