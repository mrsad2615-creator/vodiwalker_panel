package io.github.immaghzbad.aetherst.core

import android.content.Context
import io.github.immaghzbad.aetherst.shared.core.ZeroTrustLogRedactor
import io.github.immaghzbad.aetherst.shared.data.LogRepository
import io.github.immaghzbad.aetherst.shared.model.AetherConfig
import io.github.immaghzbad.aetherst.shared.model.AetherProtocol
import java.io.File
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.util.concurrent.locks.ReentrantLock
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

object CloakController {
    @Volatile private var cloakPort: Int = 40443
    private val lifecycle = CloakLifecycleState()
    /** Serializes native start/stop; a stop request invalidates a start before waiting for this lock. */
    private val nativeLifecycleLock = ReentrantLock(true)
    private val tailScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
    private val tailLock = Any()
    private var tailJob: kotlinx.coroutines.Job? = null
    private var tailToken: CloakLifecycleState.Token? = null

    private const val MAX_LOG_TAIL_CHUNK_BYTES = 64 * 1024
    private const val NATIVE_STARTUP_TIMEOUT_MS = 5_000L

    fun isSupported(config: AetherConfig): Boolean {
        return config.cloakEnabled && config.protocol == AetherProtocol.MASQUE && config.h2Mode
    }

    fun getCloakPort(): Int = cloakPort

    fun prepareConfig(context: Context, config: AetherConfig): String {
        val dir = File(context.filesDir, "cloak")
        if (!dir.exists()) dir.mkdirs()
        val confFile = File(dir, "cloak.conf")
        val statsFile = File(dir, "cloak.stats")
        val logFile = File(dir, "cloak.log")
        val port = findFreePort()
        cloakPort = port
        val sni = config.cloakSniList.ifEmpty { "www.hcaptcha.com,www.speedtest.net,www.bing.com" }
        val ttl = config.cloakTtlList.ifEmpty { "4,5,6,8" }
        val fallback = config.cloakFallbackPorts.ifEmpty { "443,2053,2083,2087,2096,8443" }
        val connectList = buildConnectList(context, config)
        val content = buildString {
            appendLine("listen_port = $port")
            appendLine("connect_list = $connectList")
            appendLine("fallback_ports = $fallback")
            appendLine("sni_list = $sni")
            appendLine("ttl_list = $ttl")
            appendLine("jitter_min_ms = ${config.cloakJitterMin}")
            appendLine("jitter_max_ms = ${config.cloakJitterMax}")
            appendLine("fragment = ${config.cloakFragment}")
            appendLine("adaptive = ${config.cloakAdaptive}")
            appendLine("randomize_sni_case = ${config.cloakRandomizeSniCase}")
            appendLine("log_level = ${config.cloakLogLevel}")
            appendLine("log_file = ${logFile.absolutePath}")
            appendLine("summary_interval_sec = 60")
        }
        confFile.writeText(content)
        try {
            confFile.setReadable(false, false)
            confFile.setReadable(true, true)
            confFile.setWritable(false, false)
            confFile.setWritable(true, true)
        } catch (_: Exception) {}
        runCatching {
            if (logFile.exists() && logFile.length() > 1024 * 1024) {
                logFile.writeText("")
            }
            logFile.setReadable(false, false)
            logFile.setReadable(true, true)
            logFile.setWritable(false, false)
            logFile.setWritable(true, true)
        }
        if (!statsFile.exists()) statsFile.writeText("")
        return confFile.absolutePath
    }

    private fun buildConnectList(context: Context, config: AetherConfig): String {
        val peer = config.peer.trim()
        if (peer.isNotEmpty()) {
            val host = peer.substringBefore(":").substringAfter("[").substringBefore("]")
            val portPart = if (peer.contains(":")) peer.substringAfterLast(":") else ""
            val port = portPart.toIntOrNull()
            if (host.matches(Regex("""\d+\.\d+\.\d+\.\d+""")) || host.contains(":")) {
                return if (port != null) "$host:$port" else host
            }
        }
        val cached = getCachedGateway(context)
        if (cached != null) return cached
        return "162.159.198.79:443"
    }

    private fun getCachedGateway(context: Context): String? {
        return try {
            val dir = context.filesDir
            val files = dir.listFiles()?.filter { it.name.contains("lastconn") } ?: emptyList()
            val regex = Regex("""\d+\.\d+\.\d+\.\d+:\d+""")
            for (file in files) {
                val text = try { file.readText() } catch (e: Exception) {
                    LogRepository.w("read lastconn cache failed (${e.javaClass.simpleName})", "Cloak")
                    continue
                }
                val match = regex.find(text)
                if (match != null) return match.value
            }
            val fallbackFiles = listOf(File(dir, "aether-masque.toml"), File(dir, "aether.toml"))
            for (file in fallbackFiles) {
                if (!file.exists()) continue
                val text = try { file.readText() } catch (e: Exception) {
                    LogRepository.w("read fallback gateway cache failed (${e.javaClass.simpleName})", "Cloak")
                    continue
                }
                val match = regex.find(text)
                if (match != null) return match.value
            }
            null
        } catch (e: Exception) {
            LogRepository.w("getCachedGateway failed (${e.javaClass.simpleName})", "Cloak")
            null
        }
    }

    private fun findFreePort(): Int {
        return try {
            ServerSocket(0).use { it.localPort }
        } catch (e: Exception) {
            LogRepository.w("findFreePort failed (${e.javaClass.simpleName}), using fallback port", "Cloak")
            40443
        }
    }

    fun start(context: Context, config: AetherConfig): Boolean {
        if (!isSupported(config)) return false
        if (!CloakNative.isAvailable()) {
            LogRepository.w("Cloak native library not available", "Cloak")
            return false
        }

        val token = lifecycle.beginStart()
        val level = when (config.cloakLogLevel) {
            "error" -> 0
            "warn" -> 1
            "info" -> 2
            else -> 3
        }
        nativeLifecycleLock.lock()
        try {
            if (!lifecycle.isStarting(token)) return false
            val rc = try {
                // Clear any native instance left behind by a timed-out prior start before allocating a new port.
                CloakNative.stop()
                if (CloakNative.isRunning() != 0) {
                    lifecycle.completeStart(token, started = false)
                    LogRepository.e("Cloak previous native instance did not stop; refusing an overlapping start", "Cloak")
                    return false
                }
                CloakNative.setLogLevel(level)
                val confPath = prepareConfig(context, config)
                CloakNative.start(confPath)
            } catch (failure: Exception) {
                lifecycle.completeStart(token, started = false)
                runCatching { CloakNative.stop() }
                LogRepository.e("Cloak start failed (${failure.javaClass.simpleName})", "Cloak")
                return false
            } catch (failure: LinkageError) {
                lifecycle.completeStart(token, started = false)
                runCatching { CloakNative.stop() }
                LogRepository.e("Cloak native start failed: ${failure.javaClass.simpleName}", "Cloak")
                return false
            }

            val nativeReady = if (rc == 0) {
                try {
                    CloakStartupReadiness.awaitReady(
                        timeoutMs = NATIVE_STARTUP_TIMEOUT_MS,
                        isCurrent = { lifecycle.isStarting(token) },
                        startupStatus = { CloakNative.startupStatus() },
                    )
                } catch (failure: Exception) {
                    LogRepository.e("Cloak startup readiness check failed (${failure.javaClass.simpleName})", "Cloak")
                    false
                } catch (failure: LinkageError) {
                    LogRepository.e("Cloak startup readiness JNI failed: ${failure.javaClass.simpleName}", "Cloak")
                    false
                }
            } else {
                false
            }

            if (!lifecycle.completeStart(token, started = nativeReady)) {
                // stop() or a newer start invalidated this result while native startup was running.
                runCatching { CloakNative.stop() }
                LogRepository.i("Cloak start completed after its lifecycle attempt was superseded; native instance stopped", "Cloak")
                return false
            }
            if (!nativeReady) {
                val nativeStatus = runCatching { CloakNative.startupStatus() }.getOrNull()
                runCatching { CloakNative.stop() }
                when {
                    rc != 0 -> LogRepository.e("Cloak start failed rc=$rc", "Cloak")
                    nativeStatus == CloakStartupReadiness.FAILED ->
                        LogRepository.e("Cloak listener failed before it became ready", "Cloak")
                    else -> LogRepository.e("Cloak listener did not become ready within ${NATIVE_STARTUP_TIMEOUT_MS}ms", "Cloak")
                }
                return false
            }
        } finally {
            nativeLifecycleLock.unlock()
        }

        if (!lifecycle.isRunning(token) || !isRunning()) return false
        LogRepository.i("Cloak listening on 127.0.0.1:$cloakPort; the native socket is bound and accepting connections", "Cloak")
        startLogTail(context, config, token)
        return lifecycle.isRunning(token) && isRunning()
    }

    fun stop() {
        val stopRequest = lifecycle.beginStop()
        cancelLogTail(stopRequest.invalidatedToken)
        nativeLifecycleLock.lock()
        try {
            // A newer start supersedes this stop request; its native start is queued behind this lock.
            if (!lifecycle.isStopped(stopRequest.token)) return
            if (CloakNative.isAvailable()) {
                // Native stop also reaps a worker that already exited, before a later start reuses JNI state.
                val nativeActive = stopRequest.mayOwnNativeResources ||
                    runCatching { CloakNative.isRunning() != 0 }.getOrDefault(false)
                val rc = CloakNative.stop()
                if (rc != 0) {
                    LogRepository.w("Cloak native stop returned rc=$rc", "Cloak")
                } else if (nativeActive) {
                    LogRepository.i("Cloak stopped", "Cloak")
                }
            }
        } catch (failure: Exception) {
            LogRepository.w("Cloak stop failed (${failure.javaClass.simpleName})", "Cloak")
        } catch (failure: LinkageError) {
            LogRepository.w("Cloak native stop failed: ${failure.javaClass.simpleName}", "Cloak")
        } finally {
            nativeLifecycleLock.unlock()
        }
    }

    fun isRunning(): Boolean {
        val token = lifecycle.currentRunningToken() ?: return false
        val nativeRunning = try {
            CloakNative.isRunning() != 0
        } catch (failure: Exception) {
            LogRepository.w("Cloak isRunning check failed; native readiness is unverified (${failure.javaClass.simpleName})", "Cloak")
            cancelLogTail(token)
            return false
        } catch (failure: LinkageError) {
            LogRepository.w("Cloak native isRunning check failed; native readiness is unverified: ${failure.javaClass.simpleName}", "Cloak")
            cancelLogTail(token)
            return false
        }
        if (!nativeRunning && lifecycle.markNativeStopped(token)) {
            cancelLogTail(token)
        }
        return nativeRunning && lifecycle.isRunning(token)
    }

    /** Cancel only the tail belonging to the generation observed by the caller. */
    private fun cancelLogTail(token: CloakLifecycleState.Token) {
        synchronized(tailLock) {
            if (tailToken != token) return
            tailJob?.cancel()
            tailJob = null
            tailToken = null
        }
    }

    private fun startLogTail(context: Context, config: AetherConfig, token: CloakLifecycleState.Token) {
        try {
            val logFile = File(File(context.filesDir, "cloak"), "cloak.log")
            synchronized(tailLock) {
                if (!lifecycle.isRunning(token)) return
                tailJob?.cancel()
                tailToken = token
                tailJob = tailScope.launch {
                    var offset = logFile.length()
                    var pendingLine = StringBuilder()
                    var droppingOversizedLine = false
                    while (lifecycle.isRunning(token) && isRunning()) {
                        try {
                            if (logFile.exists()) {
                                val length = logFile.length()
                                if (length < offset) {
                                    offset = 0L
                                    pendingLine = StringBuilder()
                                    droppingOversizedLine = false
                                }
                                val bytesToRead = (length - offset).coerceAtMost(MAX_LOG_TAIL_CHUNK_BYTES.toLong()).toInt()
                                if (bytesToRead > 0) {
                                    val buffer = ByteArray(bytesToRead)
                                    val read = java.io.RandomAccessFile(logFile, "r").use { file ->
                                        file.seek(offset)
                                        file.read(buffer)
                                    }
                                    if (read > 0) {
                                        offset += read
                                        val text = String(buffer, 0, read, StandardCharsets.UTF_8)
                                        var cursor = 0
                                        while (cursor < text.length) {
                                            val newline = text.indexOf('\n', cursor)
                                            val end = if (newline >= 0) newline else text.length
                                            val segment = text.substring(cursor, end)
                                            if (droppingOversizedLine) {
                                                if (newline >= 0) {
                                                    droppingOversizedLine = false
                                                    LogRepository.w("Cloak log line omitted (exceeded bounded tail buffer)", "CloakCore")
                                                }
                                            } else if (pendingLine.length + segment.length > MAX_LOG_TAIL_CHUNK_BYTES) {
                                                pendingLine = StringBuilder()
                                                droppingOversizedLine = newline < 0
                                                LogRepository.w("Cloak log line omitted (exceeded bounded tail buffer)", "CloakCore")
                                            } else {
                                                pendingLine.append(segment)
                                                if (newline >= 0) {
                                                    val line = pendingLine.toString().trimEnd('\r')
                                                    pendingLine = StringBuilder()
                                                    if (line.isNotBlank()) {
                                                        LogRepository.i(ZeroTrustLogRedactor.redact(line, config), "CloakCore")
                                                    }
                                                }
                                            }
                                            if (newline < 0) break
                                            cursor = newline + 1
                                        }
                                    }
                                }
                            }
                        } catch (failure: Exception) {
                            LogRepository.w("Cloak log tail read failed (${failure.javaClass.simpleName})", "Cloak")
                        }
                        delay(1000)
                    }
                }
            }
        } catch (failure: Exception) {
            LogRepository.w("startLogTail failed (${failure.javaClass.simpleName})", "Cloak")
        }
    }

    fun getEffectivePeer(config: AetherConfig): String {
        return if (isRunning()) "127.0.0.1:$cloakPort" else config.peer
    }
}
