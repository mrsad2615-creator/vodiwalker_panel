package com.hadaf.domain.psychometrics.composite

import com.hadaf.domain.psychometrics.model.LaboratoryId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CompositeIndexTest {

    @Test
    fun aFluidCompositeIsTheMeanOfItsMembersAndItsErrorIsPropagated() {
        val result = CompositeIndex.compose(
            listOf(
                CompositeIndex.Component(LaboratoryId.VISION, 110.0, 0.90),
                CompositeIndex.Component(LaboratoryId.BRAIN, 120.0, 0.90)
            ),
            CompositeIndex.Ability.FLUID
        )
        assertEquals(115.0, result.standardScore!!, 1e-9)
        // w = 0.5 each, SEM_i = 15*sqrt(0.1) = 4.7434 -> sqrt(2 * 0.25 * 22.5) = 3.3541
        assertEquals(3.3541019662496847, result.standardError!!, 1e-9)
        assertEquals(setOf(LaboratoryId.VISION, LaboratoryId.BRAIN), result.contributors.toSet())
    }

    @Test
    fun aComponentBelowTheReliabilityFloorIsReportedAloneNotAveragedIn() {
        val result = CompositeIndex.compose(
            listOf(
                CompositeIndex.Component(LaboratoryId.VISION, 130.0, 0.20),
                CompositeIndex.Component(LaboratoryId.BRAIN, 100.0, 0.85)
            ),
            CompositeIndex.Ability.FLUID
        )
        assertEquals(100.0, result.standardScore!!, 1e-9)
        assertEquals(listOf(LaboratoryId.BRAIN), result.contributors)
        assertTrue(result.note.contains("زیر آستانهٔ پایایی"))
    }

    @Test
    fun laboratoriesOutsideTheAbilityAreIgnoredAndAnEmptyCompositeIsNull() {
        val language = CompositeIndex.compose(
            listOf(
                CompositeIndex.Component(LaboratoryId.READ, 105.0, 0.9),
                CompositeIndex.Component(LaboratoryId.VISION, 140.0, 0.9)
            ),
            CompositeIndex.Ability.LANGUAGE
        )
        assertEquals(105.0, language.standardScore!!, 1e-9)
        assertEquals(listOf(LaboratoryId.READ), language.contributors)

        val empty = CompositeIndex.compose(emptyList(), CompositeIndex.Ability.FLUID)
        assertNull(empty.standardScore)
        assertNull(empty.interval95)
    }

    @Test
    fun theIntervalWidensWhenThePartsAreLessReliable() {
        val tight = CompositeIndex.compose(
            listOf(CompositeIndex.Component(LaboratoryId.READ, 100.0, 0.95)),
            CompositeIndex.Ability.LANGUAGE
        )
        val loose = CompositeIndex.compose(
            listOf(CompositeIndex.Component(LaboratoryId.READ, 100.0, 0.65)),
            CompositeIndex.Ability.LANGUAGE
        )
        assertTrue(loose.standardError!! > tight.standardError!!)
        val wide = loose.interval95!!
        assertEquals(100.0, (wide.start + wide.endInclusive) / 2.0, 1e-9)
    }
}
