package io.github.immaghzbad.aetherst.core

/** Generation guard for native Cloak starts that may finish after the caller's bounded wait expires. */
internal class CloakLifecycleState {
    internal data class Token(val generation: Long)
    internal data class StopRequest(
        val token: Token,
        val invalidatedToken: Token,
        val mayOwnNativeResources: Boolean,
    )

    private enum class State { STOPPED, STARTING, RUNNING }

    private var generation = 0L
    private var state = State.STOPPED

    @Synchronized
    fun beginStart(): Token {
        generation += 1
        state = State.STARTING
        return Token(generation)
    }

    @Synchronized
    fun isStarting(token: Token): Boolean = token.generation == generation && state == State.STARTING

    /** Returns false if stop or a newer start invalidated this completion. */
    @Synchronized
    fun completeStart(token: Token, started: Boolean): Boolean {
        if (token.generation != generation || state != State.STARTING) return false
        state = if (started) State.RUNNING else State.STOPPED
        return true
    }

    /** Invalidates a start in flight and records whether it may own native resources that need stopping. */
    @Synchronized
    fun beginStop(): StopRequest {
        val invalidatedToken = Token(generation)
        val mayOwnNativeResources = state != State.STOPPED
        generation += 1
        state = State.STOPPED
        return StopRequest(
            token = Token(generation),
            invalidatedToken = invalidatedToken,
            mayOwnNativeResources = mayOwnNativeResources,
        )
    }

    @Synchronized
    fun isStopped(token: Token): Boolean = token.generation == generation && state == State.STOPPED

    @Synchronized
    fun currentRunningToken(): Token? = if (state == State.RUNNING) Token(generation) else null

    @Synchronized
    fun isRunning(token: Token): Boolean = token.generation == generation && state == State.RUNNING

    @Synchronized
    fun markNativeStopped(token: Token): Boolean {
        if (token.generation != generation || state != State.RUNNING) return false
        state = State.STOPPED
        return true
    }
}
