package io.github.immaghzbad.aetherst.core

/** Pure concurrency policy for the live route scout; no routing or measurement decisions live here. */
internal object ScoutResourcePolicy {
    data class DeviceConstraints(
        val powerSaveMode: Boolean = false,
        val thermalLimited: Boolean = false,
    ) {
        val serialOnly: Boolean
            get() = powerSaveMode || thermalLimited
    }

    /**
     * Keep the existing wave's candidate set and all route-quality rules, but avoid racing multiple cores when
     * Android is in power-save mode or reports at least moderate thermal pressure.
     */
    fun liveParallelism(requested: Int, constraints: DeviceConstraints): Int {
        val boundedRequest = requested.coerceAtLeast(MIN_LIVE_PARALLELISM)
        return if (constraints.serialOnly) MIN_LIVE_PARALLELISM else boundedRequest
    }

    private const val MIN_LIVE_PARALLELISM = 1
}
