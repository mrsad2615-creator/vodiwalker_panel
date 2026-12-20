package dev.arena.shadprototype.domain

import dev.arena.shadprototype.model.Assignment
import dev.arena.shadprototype.model.Lesson
import dev.arena.shadprototype.model.Message
import kotlinx.coroutines.flow.StateFlow

interface LearningRepository {
    val lessons: StateFlow<List<Lesson>>
    val assignments: StateFlow<List<Assignment>>
    val messages: StateFlow<List<Message>>
    suspend fun submitAssignment(id: String)
    suspend fun sendMessage(text: String)
    suspend fun reset()
}

class ObserveLessons(private val repository: LearningRepository) {
    operator fun invoke(): StateFlow<List<Lesson>> = repository.lessons
}
