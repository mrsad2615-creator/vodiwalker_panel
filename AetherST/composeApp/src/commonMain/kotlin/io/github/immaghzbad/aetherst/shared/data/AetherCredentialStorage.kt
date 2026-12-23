package io.github.immaghzbad.aetherst.shared.data

import io.github.immaghzbad.aetherst.platform.SecureStringResult
import io.github.immaghzbad.aetherst.platform.Settings

/** Moves AetherST credentials out of ordinary settings while retaining recoverable legacy data on any failure. */
class AetherCredentialStorage(private val settings: Settings) {
    data class MigrationSummary(val migrated: Int, val pending: Int)

    /**
     * Migrate every legacy credential key in the base profile, manual profile, and any protocol-specific profile.
     * The clear-text entry is removed only after the secure adapter confirms a read-back match.
     */
    fun migrateLegacyCredentials(): MigrationSummary {
        var pending = 0
        val legacyValues = mutableMapOf<String, String>()
        val verifiedKeys = mutableSetOf<String>()
        val keys = runCatching { settings.getStringKeys() }.getOrElse {
            return MigrationSummary(migrated = 0, pending = 1)
        }

        for (key in keys.filter(::isCredentialSettingKey)) {
            val legacyValue = runCatching { settings.getString(key, "") }.getOrDefault("")
            if (legacyValue.isEmpty()) continue

            when (val secure = readSecure(key)) {
                is SecureStringResult.Value -> {
                    if (secure.value == legacyValue) {
                        verifiedKeys += key
                    } else {
                        // Both copies may be recoverable and neither is safe to discard automatically.
                        pending++
                    }
                }
                SecureStringResult.Missing -> legacyValues[key] = legacyValue
                SecureStringResult.Unsupported, SecureStringResult.Unavailable -> pending++
            }
        }

        if (legacyValues.isNotEmpty()) {
            // Platform adapters batch the durable write (especially DPAPI and SharedPreferences commits).
            runCatching { settings.putSecureStrings(legacyValues) }
            for ((key, value) in legacyValues) {
                if (readSecure(key) == SecureStringResult.Value(value)) {
                    verifiedKeys += key
                } else {
                    pending++
                }
            }
        }

        val removedKeys = removeLegacyValues(verifiedKeys)
        pending += verifiedKeys.size - removedKeys.size
        return MigrationSummary(migrated = removedKeys.size, pending = pending)
    }

    fun read(prefix: String, field: String): String {
        val key = prefix + field
        return when (val secure = readSecure(key)) {
            is SecureStringResult.Value -> secure.value
            SecureStringResult.Missing, SecureStringResult.Unsupported, SecureStringResult.Unavailable ->
                runCatching { settings.getString(key, "") }.getOrDefault("")
        }
    }

    /** New credential values are never written to ordinary settings, even when secure storage is unavailable. */
    fun write(prefix: String, field: String, value: String): Boolean = writeAll(prefix, mapOf(field to value))

    /** Batch credentials for each configuration profile so platform storage can commit them atomically. */
    fun writeAll(prefix: String, values: Map<String, String>): Boolean {
        if (values.keys.any { it !in CREDENTIAL_FIELDS }) return false
        val keyedValues = values.mapKeys { (field, _) -> prefix + field }
        val updates = mutableMapOf<String, String>()

        for ((key, value) in keyedValues) {
            when (val secure = readSecure(key)) {
                is SecureStringResult.Value -> if (value != secure.value) updates[key] = value
                SecureStringResult.Missing -> if (value.isNotEmpty()) updates[key] = value
                SecureStringResult.Unsupported -> if (value.isNotEmpty()) updates[key] = value
                SecureStringResult.Unavailable -> updates[key] = value
            }
        }
        if (updates.isNotEmpty()) runCatching { settings.putSecureStrings(updates) }

        val verifiedKeys = mutableSetOf<String>()
        var allStored = true
        for ((key, value) in keyedValues) {
            val verified = when (val secure = readSecure(key)) {
                is SecureStringResult.Value -> value.isNotEmpty() && secure.value == value
                SecureStringResult.Missing, SecureStringResult.Unsupported -> value.isEmpty()
                SecureStringResult.Unavailable -> false
            }
            if (verified) {
                verifiedKeys += key
            } else {
                allStored = false
            }
        }

        val removedKeys = removeLegacyValues(verifiedKeys)
        if (removedKeys.size != verifiedKeys.size) allStored = false
        return allStored
    }

    private fun readSecure(key: String): SecureStringResult =
        runCatching { settings.getSecureString(key) }.getOrDefault(SecureStringResult.Unavailable)

    private fun removeLegacyValues(keys: Set<String>): Set<String> {
        if (keys.isEmpty()) return emptySet()
        val currentKeys = runCatching { settings.getStringKeys() }.getOrElse { return emptySet() }
        val existing = keys.intersect(currentKeys)
        if (existing.isNotEmpty()) runCatching { settings.removeAll(existing) }
        val remaining = runCatching { settings.getStringKeys() }.getOrElse { return emptySet() }
        return keys - remaining
    }

    private fun isCredentialSettingKey(key: String): Boolean {
        for (field in CREDENTIAL_FIELDS) {
            if (key == field || key == "manual_$field") return true
            if (key.startsWith("protocol_") && key.endsWith("_$field")) {
                val protocolName = key.removePrefix("protocol_").removeSuffix("_$field")
                if (protocolName.isNotBlank()) return true
            }
        }
        return false
    }

    private companion object {
        val CREDENTIAL_FIELDS = setOf("access_id", "access_secret", "access_token", "upstream_proxy")
    }
}
