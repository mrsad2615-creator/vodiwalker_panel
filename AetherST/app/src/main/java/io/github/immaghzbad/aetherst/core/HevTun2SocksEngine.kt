package io.github.immaghzbad.aetherst.core

import android.os.ParcelFileDescriptor
import io.github.immaghzbad.aetherst.shared.data.LogRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class HevTun2SocksEngine {
    enum class State {
        IDLE,
        STARTING,
        RUNNING,
        STOPPING,
        STOPPED,
        FAILED
    }

    data class Stats(
        val txPackets: Long = 0,
        val txBytes: Long = 0,
        val rxPackets: Long = 0,
        val rxBytes: Long = 0
    )

    private val _state = MutableStateFlow(State.IDLE)
    val state: StateFlow<State> = _state.asStateFlow()

    private val _stats = MutableStateFlow(Stats())
    val stats: StateFlow<Stats> = _stats.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lifecycleMutex = Mutex()
    private val dupLock = Any()
    private val statsPollingLock = Any()
    private val active = AtomicBoolean(false)
    private val stopping = AtomicBoolean(false)
    private val statsPollingSuspended = AtomicBoolean(false)
    private val currentAttemptId = AtomicLong(0)
    private val nativeOwnerToken = AtomicLong(0)
    private var engineJob: Job? = null
    private var statsJob: Job? = null
    private var duplicatedFd: ParcelFileDescriptor? = null

    suspend fun start(
        tunPfd: ParcelFileDescriptor,
        socksAddress: String,
        socksPort: Int,
        mtu: Int,
        attemptId: Long,
        settings: HevEngineSettings = HevEngineSettings(),
        udpMode: String = "udp"
    ): Boolean {
        if (!active.compareAndSet(false, true)) {
            LogRepository.w("[Hev] [attempt=$attemptId] Start rejected; engine already active")
            return false
        }
        stopping.set(false)
        synchronized(statsPollingLock) { statsPollingSuspended.set(false) }
        currentAttemptId.set(attemptId)
        _state.value = State.STARTING
        val started = CompletableDeferred<Boolean>()
        var localEngineJob: Job? = null
        var acquiredToken = 0L
        try {
            acquiredToken = awaitNativeLoopOwnership() ?: run {
                val wasStopped = stopping.get()
                _state.value = if (wasStopped) State.STOPPED else State.FAILED
                active.set(false)
                if (!wasStopped) {
                    LogRepository.e("[Hev] [attempt=$attemptId] Start rejected; another native event loop did not drain within ${NATIVE_OWNER_WAIT_MS}ms")
                }
                return false
            }
            nativeOwnerToken.set(acquiredToken)
            lifecycleMutex.withLock {
                if (stopping.get()) {
                    _state.value = State.STOPPED
                    started.complete(false)
                    return@withLock
                }
                val duplicate = ParcelFileDescriptor.dup(tunPfd.fileDescriptor)
                duplicatedFd = duplicate
                val fd = duplicate.fd
                val config = HevTun2SocksConfig.generate(socksAddress, socksPort, mtu, settings, udpMode = udpMode)
                val ownerToken = acquiredToken
                localEngineJob = scope.launch {
                    try {
                        if (stopping.get()) {
                            _state.value = State.STOPPED
                            return@launch
                        }
                        LogRepository.i("[Hev] [attempt=$attemptId] Engine event loop starting")
                        val result = HevTun2SocksNative.nativeStart(config, fd)
                        val expected = stopping.get() || (_state.value == State.STOPPING)
                        if (currentAttemptId.get() == attemptId) {
                            if (expected) {
                                LogRepository.i("[Hev] [attempt=$attemptId] Engine event loop exited (Code: $result)")
                                _state.value = State.STOPPED
                            } else {
                                LogRepository.e("[Hev] [attempt=$attemptId] Native loop exited code=$result expected=false")
                                _state.value = State.FAILED
                            }
                        }
                    } catch (throwable: Throwable) {
                        if (currentAttemptId.get() == attemptId) {
                            LogRepository.e("[Hev] [attempt=$attemptId] Native loop failed: ${throwable.message}")
                            _state.value = if (stopping.get()) State.STOPPED else State.FAILED
                        }
                    } finally {
                        if (!started.isCompleted) {
                            started.complete(false)
                        }
                        closeDuplicatedFd(attemptId)
                        stopStatsPolling()
                        releaseNativeOwnership(ownerToken)
                        active.set(false)
                    }
                }
                engineJob = localEngineJob
                scope.launch {
                    delay(800.milliseconds)
                    if (!started.isCompleted) {
                        val running = localEngineJob?.isActive == true && currentAttemptId.get() == attemptId && ownsNativeLoop()
                        if (running) {
                            _state.value = State.RUNNING
                            startStatsPolling(attemptId)
                            LogRepository.i("[Hev] [attempt=$attemptId] Engine status: ACTIVE")
                        }
                        started.complete(running)
                    }
                }
            }
            if (localEngineJob == null) {
                closeDuplicatedFd(attemptId)
                releaseNativeOwnership(acquiredToken)
                active.set(false)
                return false
            }
            return withTimeoutOrNull(3.seconds) { started.await() } ?: false
        } catch (cancellation: CancellationException) {
            stopping.set(true)
            if (acquiredToken != 0L && ownsNativeLoop()) {
                _state.value = State.STOPPING
                requestNativeStop(acquiredToken)
                withTimeoutOrNull(3.seconds) { localEngineJob?.join() }
            } else {
                _state.value = State.STOPPED
            }
            if (localEngineJob?.isActive != true) {
                closeDuplicatedFd(attemptId)
                releaseNativeOwnership(acquiredToken)
                active.set(false)
            }
            throw cancellation
        } catch (throwable: Throwable) {
            LogRepository.e("[Hev] [attempt=$attemptId] Startup failed: ${throwable.localizedMessage}")
            _state.value = State.FAILED
            if (localEngineJob?.isActive == true) {
                stopping.set(true)
                requestNativeStop(acquiredToken)
                withTimeoutOrNull(3.seconds) { localEngineJob?.join() }
            } else {
                closeDuplicatedFd(attemptId)
                releaseNativeOwnership(acquiredToken)
                active.set(false)
            }
            return false
        }
    }

    fun requestStop() {
        if (!active.get()) return
        stopping.set(true)
        if (_state.value == State.STARTING || _state.value == State.RUNNING) {
            _state.value = State.STOPPING
        }
        stopStatsPolling()
        // While this instance is queued behind another loop, nativeStop() would target that other owner.
        val token = nativeOwnerToken.get()
        if (token != 0L) requestNativeStop(token)
    }

    private suspend fun awaitNativeLoopOwnership(): Long? {
        val deadlineNs = System.nanoTime() + NATIVE_OWNER_WAIT_MS * 1_000_000L
        while (!stopping.get()) {
            nativeLoopOwnership.tryAcquire()?.let { return it }
            if (System.nanoTime() >= deadlineNs) return null
            delay(NATIVE_OWNER_POLL_MS.milliseconds)
        }
        return null
    }

    private fun ownsNativeLoop(): Boolean = nativeLoopOwnership.isOwnedBy(nativeOwnerToken.get())

    private fun requestNativeStop(token: Long) {
        if (token == 0L || nativeOwnerToken.get() != token || !nativeLoopOwnership.isOwnedBy(token)) return
        runCatching { HevTun2SocksNative.nativeStop() }
            .onFailure { LogRepository.w("[Hev] Stop request failed: ${it.localizedMessage}") }
    }

    private fun releaseNativeOwnership(token: Long) {
        if (token == 0L || nativeOwnerToken.get() != token) return
        nativeLoopOwnership.release(token)
        nativeOwnerToken.compareAndSet(token, 0L)
    }

    /** Requests native shutdown and waits for the event loop to release its descriptor before another engine starts. */
    suspend fun stopAndAwait(timeoutMs: Long = 3_000L): Boolean {
        requestStop()
        val drained = withTimeoutOrNull(timeoutMs.milliseconds) {
            while (active.get() || ownsNativeLoop()) {
                val job = engineJob
                if (job?.isActive == true) job.join() else delay(NATIVE_OWNER_POLL_MS.milliseconds)
            }
            true
        } ?: false
        return drained && !active.get() && !ownsNativeLoop()
    }

    /**
     * Stops only this engine's one-second statistics polling while Android/core recovery is in progress.
     * The shipped HEV native API has no pause/resume entry points, so packet forwarding remains RUNNING.
     */
    fun suspendStatsPolling() {
        val suspended = synchronized(statsPollingLock) {
            val engineState = _state.value
            if (!active.get() || !ownsNativeLoop() || (engineState != State.RUNNING && engineState != State.STARTING)) {
                false
            } else if (!statsPollingSuspended.compareAndSet(false, true)) {
                false
            } else {
                statsJob?.cancel()
                statsJob = null
                true
            }
        }
        if (suspended) {
            LogRepository.i("[Hev] Stats polling suspended; native dataplane remains active (pause API unsupported)")
        }
    }

    /** Restarts statistics polling after recovery; it does not restart the native dataplane. */
    fun resumeStatsPolling() {
        val resumed = synchronized(statsPollingLock) {
            val engineState = _state.value
            if (!active.get() || !ownsNativeLoop() || (engineState != State.RUNNING && engineState != State.STARTING)) {
                false
            } else if (!statsPollingSuspended.compareAndSet(true, false)) {
                false
            } else {
                if (engineState == State.RUNNING) startStatsPolling(currentAttemptId.get())
                true
            }
        }
        if (resumed) LogRepository.i("[Hev] Stats polling resumed; native dataplane remained active")
    }

    private fun startStatsPolling(attemptId: Long) {
        synchronized(statsPollingLock) {
            if (statsPollingSuspended.get()) return
            statsJob?.cancel()
            statsJob = scope.launch {
                while (isActive && _state.value == State.RUNNING && currentAttemptId.get() == attemptId && ownsNativeLoop()) {
                    runCatching { HevTun2SocksNative.nativeGetStats() }
                        .getOrNull()
                        ?.takeIf { it.size >= 4 }
                        ?.let { values ->
                            _stats.value = Stats(values[0], values[1], values[2], values[3])
                        }
                    delay(1.seconds)
                }
            }
        }
    }

    private fun stopStatsPolling() {
        synchronized(statsPollingLock) {
            statsJob?.cancel()
            statsJob = null
        }
    }

    private fun closeDuplicatedFd(attemptId: Long) {
        val descriptor = synchronized(dupLock) {
            val value = duplicatedFd
            duplicatedFd = null
            value
        }
        if (descriptor != null) {
            runCatching { descriptor.close() }
                .onSuccess { LogRepository.i("[Hev] [attempt=$attemptId] Duplicated TUN descriptor closed") }
                .onFailure { LogRepository.w("[Hev] [attempt=$attemptId] Descriptor close failed: ${it.localizedMessage}") }
        }
    }

    val version: Int
        get() = if (HevTun2SocksNative.isAvailable) {
            runCatching { HevTun2SocksNative.nativeGetVersion() }.getOrDefault(-1)
        } else {
            -1
        }

    fun release() {
        requestStop()
        val job = engineJob
        if (job?.isActive == true) {
            scope.launch {
                job.join()
                scope.cancel()
            }
        } else {
            scope.cancel()
        }
    }

    private companion object {
        /** All HevTun2SocksEngine instances share the same native start/stop entry points. */
        val nativeLoopOwnership = ExclusiveNativeLoopOwnership()
        const val NATIVE_OWNER_WAIT_MS = 3_000L
        const val NATIVE_OWNER_POLL_MS = 50L
    }
}
