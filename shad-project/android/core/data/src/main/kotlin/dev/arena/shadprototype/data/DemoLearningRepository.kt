package dev.arena.shadprototype.data

import dev.arena.shadprototype.domain.LearningRepository
import dev.arena.shadprototype.model.Assignment
import dev.arena.shadprototype.model.Lesson
import dev.arena.shadprototype.model.Message
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class DemoLearningRepository : LearningRepository {
    private val initialLessons = listOf(Lesson("math", "ریاضی نهم", "خانم رضایی", "۰۸:۰۰"), Lesson("science", "علوم تجربی", "آقای کریمی", "۱۰:۰۰"))
    private val initialAssignments = listOf(Assignment("math-homework", "تمرین‌های فصل سوم ریاضی"))
    private val initialMessages = listOf(Message("welcome", "این پیام فقط برای پیش‌نمایش است."))
    private val lessonState = MutableStateFlow(initialLessons)
    private val assignmentState = MutableStateFlow(initialAssignments)
    private val messageState = MutableStateFlow(initialMessages)

    override val lessons: StateFlow<List<Lesson>> = lessonState.asStateFlow()
    override val assignments: StateFlow<List<Assignment>> = assignmentState.asStateFlow()
    override val messages: StateFlow<List<Message>> = messageState.asStateFlow()

    override suspend fun submitAssignment(id: String) {
        assignmentState.value = assignmentState.value.map { if (it.id == id) it.copy(submitted = true) else it }
    }

    override suspend fun sendMessage(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        messageState.value = messageState.value + Message("local-${messageState.value.size + 1}", clean, own = true)
    }

    override suspend fun reset() {
        lessonState.value = initialLessons
        assignmentState.value = initialAssignments
        messageState.value = initialMessages
    }
}
