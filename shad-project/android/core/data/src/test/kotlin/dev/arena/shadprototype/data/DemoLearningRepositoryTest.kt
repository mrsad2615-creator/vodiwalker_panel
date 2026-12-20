package dev.arena.shadprototype.data

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DemoLearningRepositoryTest {
    @Test fun sendsOnlyNonEmptyMessages() = runTest {
        val repository = DemoLearningRepository()
        repository.sendMessage("   ")
        assertEquals(1, repository.messages.value.size)
        repository.sendMessage("  سلام  ")
        assertEquals("سلام", repository.messages.value.last().text)
        assertTrue(repository.messages.value.last().own)
    }

    @Test fun submitsAndResetsLocally() = runTest {
        val repository = DemoLearningRepository()
        repository.submitAssignment("math-homework")
        assertTrue(repository.assignments.value.first().submitted)
        repository.reset()
        assertTrue(!repository.assignments.value.first().submitted)
    }
}
