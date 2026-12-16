package com.dynova.testing

import com.dynova.domain.engine.LunaDanceEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the ported stage choreography against values produced by the preview's own `ja()` / `Gc()`
 * / `Ka()` / `Dc()` / `Hc()` functions (evaluated with node from dynova-preview.html), so a future
 * edit to the Kotlin engine cannot silently drift from the preview.
 */
class LunaDanceEngineTests {

    @Test
    fun hashMatchesThePreviewImulHash() {
        // rt(17,0,1), rt(17,1,1), rt(17,2,1), rt(17,3,1), rt(17,4,0) from the preview
        assertEquals(0.8062598688993603, LunaDanceEngine.hash(17, 0, 1), 1e-12)
        assertEquals(0.962841953150928, LunaDanceEngine.hash(17, 1, 1), 1e-12)
        assertEquals(0.4083847878500819, LunaDanceEngine.hash(17, 2, 1), 1e-12)
        assertEquals(0.6122979265637696, LunaDanceEngine.hash(17, 3, 1), 1e-12)
        assertEquals(0.652371037285775, LunaDanceEngine.hash(17, 4, 0), 1e-12)
    }

    @Test
    fun bpmIsFoldedInto80To160_byOctaves() {
        assertEquals(104.0, LunaDanceEngine.normalizeBpm(null), 0.0)
        assertEquals(104.0, LunaDanceEngine.normalizeBpm(0), 0.0)
        assertEquals(104.0, LunaDanceEngine.normalizeBpm(-5), 0.0)
        assertEquals(140.0, LunaDanceEngine.normalizeBpm(70), 0.0)
        assertEquals(104.0, LunaDanceEngine.normalizeBpm(104), 0.0)
        assertEquals(100.0, LunaDanceEngine.normalizeBpm(200), 0.0)
        assertEquals(160.0, LunaDanceEngine.normalizeBpm(160), 0.0)
        assertEquals(80.0, LunaDanceEngine.normalizeBpm(80), 0.0)
    }

    @Test
    fun phraseGridMatchesThePreview() {
        val p1 = LunaDanceEngine.phrase(3.25, 17)
        assertEquals(3, p1.beatIndex)
        assertEquals(3, p1.beatInBar)
        assertEquals(0, p1.barIndex)
        assertEquals(0, p1.barInPhrase)
        assertEquals(0, p1.macroBar)
        assertFalse(p1.isSlotB)
        assertFalse(p1.isFill)
        assertEquals(1, p1.variation)
        assertEquals(0.25, p1.beatPhase, 1e-12)

        val p2 = LunaDanceEngine.phrase(12.5, 17)
        assertEquals(12, p2.beatIndex)
        assertEquals(0, p2.beatInBar)
        assertEquals(3, p2.barIndex)
        assertEquals(3, p2.barInPhrase)
        assertEquals(3, p2.macroBar)
        assertFalse(p2.isSlotB)
        assertEquals(-1, p2.variation)
        assertEquals(0.5, p2.beatPhase, 1e-12)

        val p3 = LunaDanceEngine.phrase(29.75, 17)
        assertEquals(29, p3.beatIndex)
        assertEquals(1, p3.beatInBar)
        assertEquals(7, p3.barIndex)
        assertEquals(3, p3.barInPhrase)
        assertEquals(7, p3.macroBar)
        assertEquals(1, p3.variation)
        assertEquals(0.75, p3.beatPhase, 1e-12)

        val p4 = LunaDanceEngine.phrase(31.9, 17)
        assertEquals(31, p4.beatIndex)
        assertEquals(3, p4.beatInBar)
        assertEquals(7, p4.barIndex)
        assertEquals(3, p4.barInPhrase)
        assertTrue(p4.isFill)
        assertEquals(1, p4.variation)
        assertEquals(0.9, p4.beatPhase, 1e-9)
    }

    @Test
    fun slotsFlipEveryEightBarMacroBar() {
        // macroBar = barIndex % 8; barInMacro 2 and 6 are the B slot. Bar 2 = beat 8 -> B;
        // bar 6 = beat 24 -> B; bar 8 = beat 32 -> A; bar 12 = beat 48 -> A (macroBar 4).
        assertTrue(LunaDanceEngine.phrase(8.0, 17).isSlotB)
        assertTrue(LunaDanceEngine.phrase(24.0, 17).isSlotB)
        assertTrue(LunaDanceEngine.phrase(40.0, 17).isSlotB)
        assertFalse(LunaDanceEngine.phrase(32.0, 17).isSlotB)
        assertFalse(LunaDanceEngine.phrase(48.0, 17).isSlotB)
        assertFalse(LunaDanceEngine.phrase(64.0, 17).isSlotB)
    }

    @Test
    fun sectionTableMatchesThePreview() {
        val s0 = LunaDanceEngine.section(0.0)
        assertEquals("intro", s0.id); assertEquals(0, s0.index)
        assertEquals(0.0, s0.progress, 0.0); assertEquals(0.38, s0.energy, 0.0)

        val s16 = LunaDanceEngine.section(16000.0)
        assertEquals("verse", s16.id); assertEquals(0.0, s16.progress, 0.0)
        assertEquals(0.64, s16.energy, 0.0)

        val s20 = LunaDanceEngine.section(20000.0)
        assertEquals("verse", s20.id); assertEquals(1.0 / 12.0, s20.progress, 1e-12)

        val s65 = LunaDanceEngine.section(65000.0)
        assertEquals("drop", s65.id); assertEquals(0.015625, s65.progress, 1e-12); assertEquals(0.94, s65.energy, 0.0)

        val s130 = LunaDanceEngine.section(130000.0)
        assertEquals("breakdown", s130.id); assertEquals(0.1, s130.progress, 1e-12)
        assertEquals(0.33388, s130.energy, 1e-9)

        val s200 = LunaDanceEngine.section(200000.0)
        assertEquals("drop", s200.id); assertEquals(4, s200.index)
        assertEquals(0.0052781166542952345, s200.progress, 1e-12); assertEquals(0.96, s200.energy, 0.0)
    }

    @Test
    fun phaseLeadMatchesThePreview() {
        // Hc(3.6, 0.82, 104/60) and Hc(3.6, 0.82, 120/60) evaluated from the preview
        assertEquals(0.07337984915778915, LunaDanceEngine.phaseLead(3.6, 0.82, 104.0 / 60.0), 1e-12)
        assertEquals(0.07334513513544963, LunaDanceEngine.phaseLead(3.6, 0.82, 120.0 / 60.0), 1e-12)
        assertEquals(0.16, LunaDanceEngine.phaseLead(0.01, 0.82, 1.0), 0.0)
        assertEquals(0.072642117217166, LunaDanceEngine.phaseLead(3.6, 0.82, 0.5), 1e-12)
    }

    @Test
    fun grooveTablesMatchThePreview() {
        assertEquals(17.0, LunaDanceEngine.SYNTHWAVE.bouncePx, 0.0)
        assertEquals(5.5, LunaDanceEngine.SYNTHWAVE.swayPx, 0.0)
        assertEquals(8.0, LunaDanceEngine.SYNTHWAVE.earDeg, 0.0)
        assertEquals(0.12, LunaDanceEngine.SYNTHWAVE.syncopation, 0.0)
        assertEquals(21.0, LunaDanceEngine.FUNK_GROOVE.bouncePx, 0.0)
        assertEquals(0.42, LunaDanceEngine.FUNK_GROOVE.syncopation, 0.0)
        assertEquals(25.0, LunaDanceEngine.ELECTRO_HOUSE.bouncePx, 0.0)
        assertEquals(1.0, LunaDanceEngine.ELECTRO_HOUSE.hop, 0.0)
        assertEquals("SYNTHWAVE", LunaDanceEngine.groove("nonsense").name)
        assertEquals("ELECTRO_HOUSE", LunaDanceEngine.groove("ELECTRO_HOUSE").name)
    }

    @Test
    fun calmGrooveIsADocumentedReductionOfThePreviewMotion() {
        // The stage's default: every amplitude is roughly half SYNTHWAVE's and the drop hop is small,
        // so the figure sways gently instead of bouncing and jumping.
        assertEquals("CALM", LunaDanceEngine.CALM.name)
        assertEquals(10.0, LunaDanceEngine.CALM.bouncePx, 0.0)
        assertEquals(3.5, LunaDanceEngine.CALM.swayPx, 0.0)
        assertEquals(0.55, LunaDanceEngine.CALM.headDeg, 0.0)
        assertEquals(0.70, LunaDanceEngine.CALM.bodyDeg, 0.0)
        assertEquals(5.0, LunaDanceEngine.CALM.earDeg, 0.0)
        assertEquals(2.0, LunaDanceEngine.CALM.hairDeg, 0.0)
        assertEquals(0.25, LunaDanceEngine.CALM.hop, 0.0)
        assertEquals(0.08, LunaDanceEngine.CALM.syncopation, 0.0)
        assertEquals("CALM", LunaDanceEngine.groove("CALM").name)
    }

    @Test
    fun synthwaveAt120Bpm_30Steps() {
        // Preview reference, 30 x 40 ms steps at 120 BPM from beat 0
        val e = LunaDanceEngine.Engine("SYNTHWAVE", 17, 104)
        var f = e.step(true, true, 0.0, 0.04, 1.0, 120)
        for (i in 1 until 30) f = e.step(true, true, i * 40.0, 0.04, 1.0, 120)
        assertEquals("intro", f.section.id)
        assertEquals(0.72 * 0.0 + 0.0725, f.section.progress, 1e-12)
        assertEquals(2, f.phrase.beatIndex)
        assertEquals(2, f.phrase.beatInBar)
        assertEquals(0, f.phrase.barIndex)
        assertEquals("A", if (f.phrase.isSlotB) "B" else "A")
        assertFalse(f.phrase.isFill)
        assertEquals(1, f.phrase.variation)
        assertEquals(0.31999999999999984, f.phrase.beatPhase, 1e-12)
        assertEquals(500.0, f.beatMs, 0.0)
        assertEquals(120.0, f.bpm, 0.0)
        assertEquals(0.3800368592677602, f.energy, 1e-7)
        assertEquals(0.3800368592677602, f.drive, 1e-7)
        assertEquals(0.07672811859578574, f.pulse, 1e-7)
        assertEquals(1.3430997325305105, f.pose.rootY, 1e-7)
        assertEquals(0.0, f.pose.airY, 0.0)
        assertEquals(1.7473477988927744, f.pose.hipX, 1e-7)
        assertEquals(-0.13061725098632554, f.pose.legRot, 1e-7)
        assertEquals(0.37616744090843324, f.pose.torsoRot, 1e-7)
        assertEquals(0.3246033853498602, f.pose.headRot, 1e-7)
        assertEquals(-0.16235466910452992, f.pose.headNodY, 1e-7)
        assertEquals(-3.4629708199389477, f.pose.earRot, 1e-7)
        assertEquals(1.5734113261494713, f.pose.hairSkew, 1e-7)
        assertEquals(-0.0031568168122243206, f.pose.squash, 1e-7)
        assertEquals(-0.00002310013914308793, f.pose.glint, 1e-7)
    }

    @Test
    fun synthwaveAt120Bpm_600StepsReachesVerse() {
        // Preview reference, 600 x 40 ms steps at 120 BPM (pos 23,960 ms)
        val e = LunaDanceEngine.Engine("SYNTHWAVE", 17, 104)
        var f = e.step(true, true, 0.0, 0.04, 1.0, 120)
        for (i in 1 until 600) f = e.step(true, true, i * 40.0, 0.04, 1.0, 120)
        assertEquals("verse", f.section.id)
        assertEquals(0.16583333333333333, f.section.progress, 1e-12)
        assertEquals(47, f.phrase.beatIndex)
        assertEquals(3, f.phrase.beatInBar)
        assertEquals(11, f.phrase.barIndex)
        assertEquals(3, f.phrase.barInPhrase)
        assertEquals(3, f.phrase.macroBar)
        assertTrue(f.phrase.isFill)
        assertEquals(-1, f.phrase.variation)
        assertEquals(0.9200000000000017, f.phrase.beatPhase, 1e-12)
        assertEquals(0.64, f.energy, 0.0)
        assertEquals(0.006433174876565437, f.pulse, 1e-9)
        assertEquals(9.395924475160324, f.pose.rootY, 1e-7)
        assertEquals(-0.7344551919275648, f.pose.hipX, 1e-7)
        assertEquals(0.04637172255488952, f.pose.legRot, 1e-7)
        assertEquals(-0.15601826766895094, f.pose.torsoRot, 1e-7)
        assertEquals(-0.05508149197648121, f.pose.headRot, 1e-7)
        assertEquals(0.31045697124493127, f.pose.headNodY, 1e-7)
        assertEquals(-3.6671395430366247, f.pose.earRot, 1e-7)
        assertEquals(-0.6064330069538626, f.pose.hairSkew, 1e-7)
        assertEquals(0.00830934229015783, f.pose.squash, 1e-7)
        assertEquals(0.006472407405589393, f.pose.glint, 1e-7)
    }

    @Test
    fun stoppingSettlesEveryChannelToZero() {
        val e = LunaDanceEngine.Engine("SYNTHWAVE", 17, 104)
        for (i in 0 until 600) e.step(true, true, i * 40.0, 0.04, 1.0, 120)
        var f = e.step(false, false, 23960.0, 0.04, 1.0, 120)
        for (i in 0 until 119) f = e.step(false, false, 23960.0, 0.04, 1.0, 120)
        assertEquals(0.0, f.energy, 1e-6)
        assertEquals(0.0, f.drive, 0.0)
        assertEquals(0.0, f.pulse, 0.0)
        assertEquals(0.0, f.pose.rootY, 1e-6)
        assertEquals(0.0, f.pose.airY, 1e-6)
        assertEquals(0.0, f.pose.hipX, 1e-6)
        assertEquals(0.0, f.pose.legRot, 1e-6)
        assertEquals(0.0, f.pose.torsoRot, 1e-6)
        assertEquals(0.0, f.pose.headRot, 1e-6)
        assertEquals(0.0, f.pose.headNodY, 1e-6)
        assertEquals(0.0, f.pose.earRot, 1e-6)
        assertEquals(0.0, f.pose.hairSkew, 1e-6)
        assertEquals(0.0, f.pose.squash, 1e-6)
        assertEquals(0.0, f.pose.glint, 1e-6)
    }

    @Test
    fun electroHouseAt128Bpm_1800Steps() {
        // Preview reference, 1,800 x 40 ms steps at 128 BPM (pos 71,960 ms), drop section
        val e = LunaDanceEngine.Engine("ELECTRO_HOUSE", 17, 104)
        var f = e.step(true, true, 0.0, 0.04, 1.0, 128)
        for (i in 1 until 1800) f = e.step(true, true, i * 40.0, 0.04, 1.0, 128)
        assertEquals("drop", f.section.id)
        assertEquals(0.124375, f.section.progress, 1e-12)
        assertEquals(153, f.phrase.beatIndex)
        assertEquals(1, f.phrase.beatInBar)
        assertEquals(38, f.phrase.barIndex)
        assertEquals(2, f.phrase.barInPhrase)
        assertEquals(6, f.phrase.macroBar)
        assertTrue(f.phrase.isSlotB)
        assertEquals(468.75, f.beatMs, 0.0)
        assertEquals(128.0, f.bpm, 0.0)
        assertEquals(0.94, f.energy, 1e-9)
        assertEquals(0.07170400056471468, f.pulse, 1e-7)
        assertEquals(2.7672557840911955, f.pose.rootY, 1e-7)
        assertEquals(0.01708011739757616, f.pose.airY, 1e-7)
        assertEquals(-4.404529846087476, f.pose.hipX, 1e-7)
        assertEquals(0.3556248001905096, f.pose.legRot, 1e-7)
        assertEquals(-0.9510110082871933, f.pose.torsoRot, 1e-7)
        assertEquals(-0.3678612734533999, f.pose.headRot, 1e-7)
        assertEquals(-0.37118893308196765, f.pose.headNodY, 1e-7)
        assertEquals(8.309461803838339, f.pose.earRot, 1e-7)
        assertEquals(-2.6702477308998405, f.pose.hairSkew, 1e-7)
        assertEquals(-0.007716292728507042, f.pose.squash, 1e-7)
        assertEquals(0.13678037610483773, f.pose.glint, 1e-7)
    }

    @Test
    fun funkGrooveAt96Bpm_500StepsWithIntensity() {
        // Preview reference, 500 x 40 ms steps at 96 BPM, intensity 1.3
        val e = LunaDanceEngine.Engine("FUNK_GROOVE", 17, 104)
        var f = e.step(true, true, 0.0, 0.04, 1.3, 96)
        for (i in 1 until 500) f = e.step(true, true, i * 40.0, 0.04, 1.3, 96)
        assertEquals("verse", f.section.id)
        assertEquals(31, f.phrase.beatIndex)
        assertEquals(3, f.phrase.beatInBar)
        assertEquals(7, f.phrase.barIndex)
        assertEquals(3, f.phrase.barInPhrase)
        assertTrue(f.phrase.isFill)
        assertEquals(1, f.phrase.variation)
        assertEquals(625.0, f.beatMs, 0.0)
        assertEquals(0.64, f.energy, 1e-9)
        assertEquals(0.8320000000000001, f.drive, 1e-9)
        assertEquals(0.005938568887721436, f.pulse, 1e-9)
        assertEquals(15.54077031378575, f.pose.rootY, 1e-6)
        assertEquals(-1.191243680748999, f.pose.hipX, 1e-6)
        assertEquals(0.054905846642081924, f.pose.legRot, 1e-6)
        assertEquals(-0.23021758589513436, f.pose.torsoRot, 1e-6)
        assertEquals(-0.08357562795707615, f.pose.headRot, 1e-6)
        assertEquals(0.4185243354895634, f.pose.headNodY, 1e-6)
        assertEquals(-4.56642264938385, f.pose.earRot, 1e-6)
        assertEquals(0.2173574884180537, f.pose.hairSkew, 1e-6)
        assertEquals(0.010998319201523896, f.pose.squash, 1e-6)
        assertEquals(0.005555013890394514, f.pose.glint, 1e-6)
    }

    @Test
    fun missingBpmFallsBackTo104() {
        val e = LunaDanceEngine.Engine()
        val f = e.step(true, true, 1000.0, 0.04, 1.0, null)
        assertEquals(104.0, f.bpm, 0.0)
        assertEquals(60000.0 / 104.0, f.beatMs, 1e-9)
    }

    @Test
    fun zeroDtReturnsTheCurrentPositionWithoutMoving() {
        val e = LunaDanceEngine.Engine()
        val a = e.step(true, true, 500.0, 0.04, 1.0, 120)
        val b = e.step(true, true, 500.0, 0.0, 1.0, 120)
        assertEquals(a.pose.rootY, b.pose.rootY, 0.0)
        assertEquals(a.energy, b.energy, 0.0)
    }

    @Test
    fun resetZeroesState() {
        val e = LunaDanceEngine.Engine()
        for (i in 0 until 200) e.step(true, true, i * 40.0, 0.04, 1.0, 120)
        e.reset()
        val f = e.step(false, false, 8000.0, 0.04, 1.0, 120)
        assertEquals(0.0, f.pose.rootY, 0.0)
        assertEquals(0.0, f.energy, 0.0)
    }
}
