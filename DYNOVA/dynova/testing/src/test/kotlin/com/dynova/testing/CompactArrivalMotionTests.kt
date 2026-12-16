package com.dynova.testing

import com.dynova.domain.model.ActivityVisualCategory
import com.dynova.domain.model.compactArrivalFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CompactArrivalMotionTests {
    @Test fun framesRemainBoundedAndFadeAtBothEnds() {
        for (category in ActivityVisualCategory.values()) {
            assertEquals(0f, compactArrivalFrame(category, 0f).alpha, 0.00001f)
            assertTrue(compactArrivalFrame(category, 1f).alpha < .00001f)
            for (i in 0..100) {
                val frame = compactArrivalFrame(category, i / 100f)
                assertTrue(frame.center in .1199f.. .8801f)
                assertTrue(frame.alpha in 0f.. .421f)
                assertTrue(frame.spread in .08f.. .16f)
            }
        }
    }

    @Test fun activityProfilesHaveDistinctCharacter() {
        val call = compactArrivalFrame(ActivityVisualCategory.CALL, .2f)
        val timer = compactArrivalFrame(ActivityVisualCategory.TIMER, .2f)
        assertTrue(call.center < compactArrivalFrame(ActivityVisualCategory.CALL, .8f).center)
        assertTrue(timer.center > compactArrivalFrame(ActivityVisualCategory.TIMER, .8f).center)
        assertTrue(compactArrivalFrame(ActivityVisualCategory.MUSIC, .25f).spread >
            compactArrivalFrame(ActivityVisualCategory.NOTIFICATION, .25f).spread)
    }

    @Test fun progressIsClamped() {
        assertEquals(compactArrivalFrame(null, 0f), compactArrivalFrame(null, -1f))
        assertEquals(compactArrivalFrame(null, 1f), compactArrivalFrame(null, 2f))
    }
}
