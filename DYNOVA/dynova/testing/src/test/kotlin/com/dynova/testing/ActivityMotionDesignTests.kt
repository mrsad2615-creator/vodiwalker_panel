package com.dynova.testing

import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import com.dynova.domain.model.*
import org.junit.Assert.*
import org.junit.Test

/** Contract tests for our design, not certification or measured device performance. */
class ActivityMotionDesignTests {
    @Test fun everyActivityHasItsOwnBoundedMotionSignature() {
        val designs = ActivityVisualCategory.values().map(::activityMotionDesign)
        assertEquals(ActivityVisualCategory.values().size, designs.distinct().size)
        for (d in designs) {
            assertTrue(d.openingStiffness in 400f..1000f)
            assertTrue(d.openingDamping in .88f..1f)
            assertTrue(d.fadeStart in .05f..0.25f && d.fadeEnd in .6f..0.8f && d.fadeStart < d.fadeEnd)
            assertTrue(d.contentInitialScale in .97f..1f)
            assertEquals(0f, activityPanelAlpha(d, -1f), 0f)
            assertEquals(1f, activityPanelAlpha(d, 2f), 0f)
            var previous = 0f
            for (i in 0..100) {
                val alpha = activityPanelAlpha(d, i / 100f)
                assertTrue(alpha in 0f..1f && alpha >= previous)
                assertEquals(1f, alpha + (1f - alpha), 0.00001f)
                previous = alpha
            }
        }
    }

    @Test fun springCurvesAreDistinctAndStyleRemainsCustomizable() {
        val sampled = ActivityVisualCategory.values().map { category ->
            val d = activityMotionDesign(category)
            val params = activitySpring(d, IslandMotionStyle.FLUID, true)
            val spring = spring<Float>(dampingRatio = params.dampingRatio, stiffness = params.stiffness,
                visibilityThreshold = 0.002f).vectorize(Float.VectorConverter)
            val start = AnimationVector1D(0f); val end = AnimationVector1D(1f); val velocity = AnimationVector1D(0f)
            listOf(100_000_000L, 200_000_000L, 300_000_000L).map {
                spring.getValueFromNanos(it, start, end, velocity).value
            }
        }
        assertEquals(ActivityVisualCategory.values().size, sampled.distinct().size)
        val d = activityMotionDesign(ActivityVisualCategory.MUSIC)
        assertNotEquals(activitySpring(d, IslandMotionStyle.SOFT, true), activitySpring(d, IslandMotionStyle.EXPRESSIVE, true))
        assertNotEquals(activitySpring(d, IslandMotionStyle.FLUID, true), activitySpring(d, IslandMotionStyle.FLUID, false))
    }

    @Test fun urgentCallAndVolumeAreFasterThanFocusForSameStyle() {
        val call = activityMotionDesign(ActivityVisualCategory.CALL)
        val volume = activityMotionDesign(ActivityVisualCategory.VOLUME)
        val focus = activityMotionDesign(ActivityVisualCategory.DND)
        assertTrue(call.openingStiffness > focus.openingStiffness)
        assertTrue(volume.openingStiffness > focus.openingStiffness)
        assertEquals(1f, call.openingDamping, 0f)
        assertEquals(1f, volume.openingDamping, 0f)
    }
}
