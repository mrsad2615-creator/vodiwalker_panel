package io.github.immaghzbad.aetherst.security

import android.content.Context
import android.content.res.Resources
import android.content.res.XmlResourceParser
import androidx.test.core.app.ApplicationProvider
import io.github.immaghzbad.aetherst.R
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AetherBackupRulesTest {
    @Test
    fun credentialPreferencesAreExcludedFromEveryAndroidBackupMode() {
        val resources = ApplicationProvider.getApplicationContext<Context>().resources
        val legacyRules = excludedPaths(resources, R.xml.backup_rules)
        val extractionRules = excludedPaths(resources, R.xml.data_extraction_rules)

        listOf("aether_settings.xml", "aether_secure_credentials.xml").forEach { preferenceFile ->
            assertTrue(
                "the full-backup rules must exclude AndroidSettings' $preferenceFile",
                ("sharedpref" to preferenceFile) in legacyRules["full-backup-content"].orEmpty(),
            )
            listOf("cloud-backup", "device-transfer").forEach { mode ->
                assertTrue(
                    "$mode must exclude AndroidSettings' $preferenceFile",
                    ("sharedpref" to preferenceFile) in extractionRules[mode].orEmpty(),
                )
            }
        }
    }

    private fun excludedPaths(resources: Resources, resourceId: Int): Map<String, Set<Pair<String, String>>> {
        val exclusions = mutableMapOf<String, MutableSet<Pair<String, String>>>()
        val parser = resources.getXml(resourceId)
        var section = ""

        try {
            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == XmlPullParser.START_TAG) {
                    when (parser.name) {
                        "full-backup-content", "cloud-backup", "device-transfer" -> section = parser.name
                        "exclude" -> {
                            val domain = parser.getAttributeValue(null, "domain")
                            val path = parser.getAttributeValue(null, "path")
                            if (domain != null && path != null) {
                                exclusions.getOrPut(section) { mutableSetOf() }.add(domain to path)
                            }
                        }
                    }
                }
                parser.next()
            }
        } finally {
            parser.close()
        }

        return exclusions
    }
}
