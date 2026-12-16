package com.dynova.testing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Locks the user-approved backup privacy policy: android:allowBackup stays "true" (settings in
 * files/datastore still back up), while notification_history_v2.json and its AtomicFile temp
 * siblings are excluded from legacy Auto Backup (API 29-30) and from BOTH cloud-backup and
 * device-transfer on API 31+.
 */
class BackupPrivacyRulesTests {
    private val androidNs = "http://schemas.android.com/apk/res/android"

    private fun parse(file: File): Element {
        assertTrue("Missing ${file.path}", file.isFile)
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        return factory.newDocumentBuilder().parse(file).documentElement
    }

    private fun excludedPaths(section: Element): Set<Pair<String, String>> =
        (0 until section.childNodes.length).asSequence()
            .mapNotNull { section.childNodes.item(it) as? Element }
            .filter { it.tagName == "exclude" }
            .map { it.getAttribute("domain") to it.getAttribute("path") }
            .toSet()

    @Test fun allowBackupStaysEnabledAndHistoryAndTempSiblingsAreExcludedEverywhere() {
        val appDir = File(File("..").canonicalFile, "app/src/main")
        val manifest = parse(File(appDir, "AndroidManifest.xml"))
        val applications = manifest.getElementsByTagName("application")
        assertEquals(1, applications.length)
        val app = applications.item(0) as Element

        assertEquals("true", app.getAttributeNS(androidNs, "allowBackup"))
        assertEquals("@xml/backup_rules", app.getAttributeNS(androidNs, "fullBackupContent"))
        assertEquals("@xml/data_extraction_rules", app.getAttributeNS(androidNs, "dataExtractionRules"))

        val requiredExclusions = setOf(
            "file" to "notification_history_v2.json",
            "file" to "notification_history_v2.json.new",
            "file" to "notification_history_v2.json.bak"
        )

        val legacy = parse(File(appDir, "res/xml/backup_rules.xml"))
        assertEquals("full-backup-content", legacy.tagName)
        val legacyExclusions = excludedPaths(legacy)
        assertTrue(
            "Legacy backup rules must exclude notification history + temp files: $legacyExclusions",
            legacyExclusions.containsAll(requiredExclusions)
        )

        val modern = parse(File(appDir, "res/xml/data_extraction_rules.xml"))
        assertEquals("data-extraction-rules", modern.tagName)
        for (tag in listOf("cloud-backup", "device-transfer")) {
            val sections = modern.getElementsByTagName(tag)
            assertEquals("Expected exactly one <$tag> section", 1, sections.length)
            val exclusions = excludedPaths(sections.item(0) as Element)
            assertTrue(
                "<$tag> must exclude notification history + temp files: $exclusions",
                exclusions.containsAll(requiredExclusions)
            )
        }

        // Settings DataStore directory must NOT be excluded (allowBackup keeps user preferences).
        val allExclusions = excludedPaths(legacy) +
            excludedPaths(modern.getElementsByTagName("cloud-backup").item(0) as Element) +
            excludedPaths(modern.getElementsByTagName("device-transfer").item(0) as Element)
        assertTrue(allExclusions.none { it.second.startsWith("datastore") })
    }
}
