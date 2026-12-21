package com.dynova.testing

import com.dynova.domain.engine.MusicSpatial
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicSpatialTests {
    @Test fun geometryMatchesPreviewReference() {
        val center = MusicSpatial.geometry(true, 0.0, 0.0, 1.0)
        assertEquals(.7071, center.left, 0.00001)
        assertEquals(.7071, center.right, 0.00001)
        assertEquals(1.0, center.gain, 0.00001)
        val angled = MusicSpatial.geometry(true, .5, .5, 1.0)
        assertEquals(.3827, angled.left, .00001)
        assertEquals(.9239, angled.right, .00001)
        assertEquals(.597, angled.gain, .00001)
        assertEquals(13.0, angled.delayMs, .00001)
        assertEquals(.0798, angled.reflectionGain, .00001)
        val distant = MusicSpatial.geometry(true, -1.0, 1.0, .4)
        assertEquals(.9191, distant.left, .00001)
        assertEquals(.3939, distant.right, .00001)
        assertEquals(.4255, distant.gain, .00001)
    }
    @Test fun invalidParametersAreSafeAndDisabledIsNeutral() {
        val safe = MusicSpatial.geometry(true, Double.NaN, Double.POSITIVE_INFINITY, Double.NaN)
        assertEquals(1.0, safe.gain, 0.0)
        val off = MusicSpatial.geometry(false, 1.0, 1.0, 0.0)
        assertEquals(1.0, off.gain, 0.0)
        assertEquals(0.0, off.reflectionGain, 0.0)
        assertTrue(off.left > 0.7 && off.right > 0.7)
    }
}
