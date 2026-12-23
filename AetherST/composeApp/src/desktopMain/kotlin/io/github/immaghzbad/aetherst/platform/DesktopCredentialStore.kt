package io.github.immaghzbad.aetherst.platform

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Base64
import java.util.Properties
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * Windows-only credential vault backed by DPAPI CurrentUser. Its single encrypted payload keeps the secret values
 * out of settings.properties; if DPAPI is unavailable or the profile cannot decrypt the file, writes fail closed.
 */
internal class DesktopCredentialStore(private val file: File) {
    private val values = Properties()
    private var supported = false
    private var available = false

    init {
        if (System.getProperty("os.name", "").lowercase().contains("win")) {
            supported = true
            if (!file.exists()) {
                available = true
            } else {
                val encrypted = runCatching {
                    Base64.getDecoder().decode(file.readText(StandardCharsets.US_ASCII).trim())
                }.getOrNull()
                val plaintext = encrypted?.let { protectWithDpapi(it, protect = false) }
                if (plaintext != null) {
                    runCatching { ByteArrayInputStream(plaintext).use { values.load(it) } }
                        .onSuccess { available = true }
                }
            }
        }
    }

    @Synchronized
    fun get(key: String): SecureStringResult {
        if (!supported) return SecureStringResult.Unsupported
        if (!available) return SecureStringResult.Unavailable
        val value = values.getProperty(key) ?: return SecureStringResult.Missing
        return SecureStringResult.Value(value)
    }

    @Synchronized
    fun put(key: String, value: String): Boolean = putAll(mapOf(key to value))

    @Synchronized
    fun putAll(updates: Map<String, String>): Boolean {
        if (!available) return false
        if (updates.isEmpty()) return true
        val updated = values.copyProperties()
        var changed = false
        for ((key, value) in updates) {
            if (value.isEmpty()) {
                if (updated.remove(key) != null) changed = true
            } else if (updated.getProperty(key) != value) {
                updated.setProperty(key, value)
                changed = true
            }
        }
        if (!changed) return true
        if (!persist(updated)) return false
        values.replaceWith(updated)
        return true
    }

    @Synchronized
    fun remove(key: String): Boolean {
        if (!available) return false
        if (!values.containsKey(key)) return true
        val updated = values.copyProperties().apply { remove(key) }
        if (!persist(updated)) return false
        values.replaceWith(updated)
        return true
    }

    private fun persist(updated: Properties): Boolean {
        val plaintext = runCatching {
            ByteArrayOutputStream().use { output ->
                updated.store(output, "AetherST protected credentials")
                output.toByteArray()
            }
        }.getOrNull() ?: return false
        val encrypted = protectWithDpapi(plaintext, protect = true) ?: return false
        val encoded = Base64.getEncoder().encodeToString(encrypted)
        val temporary = File(file.parentFile, "${file.name}.tmp")

        return try {
            Files.write(temporary.toPath(), encoded.toByteArray(StandardCharsets.US_ASCII))
            try {
                Files.move(
                    temporary.toPath(),
                    file.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            val persisted = Base64.getDecoder().decode(file.readText(StandardCharsets.US_ASCII).trim())
            val verified = protectWithDpapi(persisted, protect = false) ?: return false
            plaintext.contentEquals(verified)
        } catch (_: Exception) {
            runCatching { Files.deleteIfExists(temporary.toPath()) }
            false
        }
    }

    private fun protectWithDpapi(input: ByteArray, protect: Boolean): ByteArray? {
        val operation = if (protect) "Protect" else "Unprotect"
        val dollar = "\$"
        val script = """
            ${dollar}ErrorActionPreference = 'Stop'
            try {
                Add-Type -AssemblyName System.Security
                ${dollar}encodedPayload = [Console]::In.ReadToEnd().Trim()
                ${dollar}payload = [Convert]::FromBase64String(${dollar}encodedPayload)
                ${dollar}scope = [System.Security.Cryptography.DataProtectionScope]::CurrentUser
                ${dollar}result = [System.Security.Cryptography.ProtectedData]::${operation}(${dollar}payload, ${dollar}null, ${dollar}scope)
                [Console]::Out.Write([Convert]::ToBase64String(${dollar}result))
            } catch {
                exit 1
            }
        """.trimIndent()

        val process = runCatching {
            ProcessBuilder(
                "powershell.exe",
                "-NoLogo",
                "-NoProfile",
                "-NonInteractive",
                "-Command",
                script,
            ).redirectErrorStream(true).start()
        }.getOrNull() ?: return null

        return try {
            process.outputStream.bufferedWriter(StandardCharsets.US_ASCII).use { it.write(Base64.getEncoder().encodeToString(input)) }
            val outputFuture = CompletableFuture.supplyAsync {
                process.inputStream.use { String(it.readBytes(), StandardCharsets.US_ASCII).trim() }
            }
            if (!process.waitFor(DPAPI_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                return null
            }
            if (process.exitValue() != 0) return null
            val encoded = outputFuture.get(2, TimeUnit.SECONDS)
            Base64.getDecoder().decode(encoded)
        } catch (_: Exception) {
            process.destroyForcibly()
            null
        }
    }

    private fun Properties.copyProperties(): Properties = Properties().also { it.putAll(this) }

    private fun Properties.replaceWith(other: Properties) {
        clear()
        putAll(other)
    }

    private companion object {
        const val DPAPI_TIMEOUT_SECONDS = 30L
    }
}
