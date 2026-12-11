package com.dynova.testing

import com.dynova.domain.repository.ClockProvider

class FakeClockProvider(
    var elapsedMs: Long = 10_000L,
    var wallMs: Long = 1_763_400_000_000L,
    var epochDay: Long = 20_774L
) : ClockProvider {
    override fun elapsedRealtime(): Long = elapsedMs
    override fun currentTimeMillis(): Long = wallMs
    override fun currentEpochDay(): Long = epochDay

    fun advanceBy(deltaMs: Long) {
        elapsedMs += deltaMs
        wallMs += deltaMs
    }
}
