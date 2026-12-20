package dev.arena.shadprototype.model

data class Lesson(val id: String, val title: String, val teacher: String, val time: String)
data class Assignment(val id: String, val title: String, val submitted: Boolean = false)
data class Message(val id: String, val text: String, val own: Boolean = false)
data class FeatureFlags(val messaging: Boolean = true, val assignments: Boolean = true, val services: Boolean = false)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data object Empty : UiState<Nothing>
    data class Ready<T>(val value: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
