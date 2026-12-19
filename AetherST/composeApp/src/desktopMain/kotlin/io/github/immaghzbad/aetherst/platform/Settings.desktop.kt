package io.github.immaghzbad.aetherst.platform

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class DesktopSettings private constructor() : Settings {
    private val props = Properties()
    private val file: File
    private val credentials: DesktopCredentialStore
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    init {
        val isWindows = System.getProperty("os.name").lowercase().contains("win")
        val baseDir = if (isWindows) {
            System.getenv("AppData") ?: System.getProperty("user.home")
        } else {
            System.getProperty("user.home") + "/.config"
        }
        val dir = File(baseDir, "AetherST-Tunnel")
        if (!dir.exists()) dir.mkdirs()
        file = File(dir, "settings.properties")
        credentials = DesktopCredentialStore(File(dir, "credentials.dpapi"))
        // A forced shutdown during an atomic settings replacement may leave a plaintext temp snapshot behind.
        runCatching { Files.deleteIfExists(File(dir, "${file.name}.tmp").toPath()) }

        if (file.exists()) {
            try {
                FileInputStream(file).use { props.load(it) }
            } catch (_: Exception) {
            }
        }
    }

    private fun save() {
        scope.launch {
            synchronized(props) { persistPropertiesLocked() }
        }
    }

    /** Caller holds the settings monitor so a concurrent save cannot resurrect a removed legacy secret. */
    private fun persistPropertiesLocked(): Boolean {
        val temporary = File(file.parentFile, "${file.name}.tmp")
        return try {
            FileOutputStream(temporary).use { props.store(it, null) }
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
            true
        } catch (_: Exception) {
            runCatching { Files.deleteIfExists(temporary.toPath()) }
            false
        }
    }

    override fun getString(key: String, defaultValue: String): String =
        synchronized(props) { props.getProperty(key, defaultValue) ?: defaultValue }

    override fun putString(key: String, value: String) {
        synchronized(props) { props.setProperty(key, value) }
        save()
    }

    override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        getString(key, defaultValue.toString()).toBoolean()

    override fun putBoolean(key: String, value: Boolean) = putString(key, value.toString())

    override fun getInt(key: String, defaultValue: Int): Int =
        getString(key, defaultValue.toString()).toIntOrNull() ?: defaultValue

    override fun putInt(key: String, value: Int) = putString(key, value.toString())

    override fun getStringSet(key: String, defaultValue: Set<String>): Set<String> {
        val value = getString(key, "")
        if (value.isEmpty() && !synchronized(props) { props.containsKey(key) }) return defaultValue
        return value.split(",").filter { it.isNotEmpty() }.toSet()
    }

    override fun putStringSet(key: String, value: Set<String>) = putString(key, value.joinToString(","))

    override fun getStringKeys(): Set<String> = synchronized(props) { props.stringPropertyNames().toSet() }

    override fun remove(key: String): Boolean = removeAll(setOf(key))

    override fun removeAll(keys: Set<String>): Boolean = synchronized(props) {
        val previous = keys.mapNotNull { key -> props.getProperty(key)?.let { key to it } }.toMap()
        if (previous.isEmpty()) return@synchronized true
        previous.keys.forEach { props.remove(it) }
        if (persistPropertiesLocked()) {
            true
        } else {
            previous.forEach { (key, value) -> props.setProperty(key, value) }
            false
        }
    }

    override fun getSecureString(key: String): SecureStringResult = credentials.get(key)

    override fun putSecureString(key: String, value: String): Boolean = credentials.put(key, value)

    override fun putSecureStrings(values: Map<String, String>): Boolean = credentials.putAll(values)

    override fun removeSecureString(key: String): Boolean = credentials.remove(key)

    override fun flush() {
        synchronized(props) { persistPropertiesLocked() }
    }

    companion object {
        @Volatile
        private var instance: DesktopSettings? = null

        fun getInstance(): DesktopSettings =
            instance ?: synchronized(this) {
                instance ?: DesktopSettings().also { instance = it }
            }
    }
}

actual fun getSettings(context: PlatformContext): Settings = DesktopSettings.getInstance()
