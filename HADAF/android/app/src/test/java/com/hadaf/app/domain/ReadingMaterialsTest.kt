package com.hadaf.app.domain

import org.junit.Assert.*
import org.junit.Test

class ReadingMaterialsTest {
    @Test fun eachMaterialHasMatchingChoicesAndValidAnswer() {
        assertTrue(ReadingMaterials.items.size >= 3)
        ReadingMaterials.items.forEach { item ->
            assertEquals(item.choicesEn.size, item.choicesFa.size)
            assertTrue(item.correctIndex in item.choicesEn.indices)
            assertTrue(item.passageEn.isNotBlank() && item.passageFa.isNotBlank())
        }
    }
    @Test fun referencesCoverAllFourLabs() {
        assertEquals(setOf("VISION", "TYPE", "READ", "BRAIN"), ScientificRegistry.references.map { it.lab }.toSet())
        assertTrue(ScientificRegistry.references.all { it.doi.startsWith("10.") })
    }
}
