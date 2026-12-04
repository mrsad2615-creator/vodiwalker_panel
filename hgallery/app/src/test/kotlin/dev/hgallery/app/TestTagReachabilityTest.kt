package dev.hgallery.app

import dev.hgallery.app.ui.components.HgTestTags
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every test tag must be attached to a composable.
 *
 * ## The defect this exists for
 *
 * `OVERFLOW_BUTTON` held the string `"photos-overflow"` and no composable carried it. The
 * button in the Photos toolbar was tagged `MORE_BUTTON` instead, so two names described one
 * node and only one of them was real. Nine tests asked for the other one and Compose said:
 *
 * ```
 * java.lang.AssertionError: Failed to inject touch input.
 * Reason: Expected exactly '1' node but could not find any node that satisfies:
 *   (TestTag = 'photos-overflow')
 * ```
 *
 * The first line reads like a broken gesture on an emulator. The second line, which is the
 * cause, sits underneath it. Thirteen of the eighteen failures in run 47445903121 came from
 * this and from the screens it cascaded into.
 *
 * ## What this checks
 *
 * Every `String` constant on [HgTestTags] whose value is not in [EXPECTED_ABSENT] must appear
 * in a `testTag(...)` call in `src/main/kotlin`.
 *
 * The coarse part: a matching string literal counts even if it is not passed to `testTag`.
 * That would let a genuinely dead tag through if its value happened to appear in a comment.
 * Comments are stripped first, so the realistic false negative is a string used in a
 * non-tagging position -- and a tag applied that way is a different defect from this one.
 * Catching this one automatically, on every run, is worth more than a precise check that
 * nobody runs.
 *
 * This is a JVM unit test, so it costs milliseconds in a job that already builds the app.
 * The alternative is discovering the next dead tag a full emulator cycle later.
 */
class TestTagReachabilityTest {

    /**
     * Constants that are deliberately not test tags.
     *
     * Both are prefixes: the full tag is built per item, so searching for the prefix as a
     * literal finds nothing and should find nothing.
     */
    private val expectedAbsent = mapOf(
        "thumbPrefix" to "prefix; the tag is thumbnail(id)",
        "TAB_LABEL_PREFIX" to "prefix for content descriptions, not a test tag",
    )

    @Test
    fun everyTagConstantIsAttachedToAComposable() {
        val sources = sourcesDir()
        assertTrue("no Kotlin sources at ${sources.path}; the check could not run", sources.isDirectory)

        val code = sources.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            // The tag declarations themselves would match their own values.
            .filterNot { it.name == "TestTags.kt" }
            .joinToString("\n") { stripComments(it.readText()) }

        val constants = HgTestTags::class.java.declaredFields
            .filter { it.type == String::class.java }
            .filterNot { it.name in expectedAbsent }
            .mapNotNull { field ->
                field.isAccessible = true
                (field.get(HgTestTags) as? String)?.let { field.name to it }
            }

        assertTrue("no String constants were found; the reflection is wrong", constants.isNotEmpty())

        // A tag counts as applied if a composable passes it to `testTag`, either by name
        // (`Modifier.testTag(HgTestTags.MORE_BUTTON)`) or by the literal value.
        //
        // The unit of the check is the *value*, not the constant. `OVERFLOW_BUTTON` is
        // defined as `MORE_BUTTON`, so its name appears nowhere and its value appears
        // everywhere; checking per-constant would report it dead when the node it selects is
        // on screen. Checking per-value is also the question that matters: is there a node
        // carrying this tag?
        val appliedValues = constants
            .filter { (name, value) ->
                "\"$value\"" in code || Regex("""HgTestTags\.$name\b""").containsMatchIn(code)
            }
            .map { it.second }
            .toSet()

        val missing = constants.filter { (_, value) -> value !in appliedValues }

        assertTrue(
            "these test tags are declared but never passed to testTag, so a test asking " +
                "for one fails with \"Failed to inject touch input\": " +
                missing.joinToString { "${it.first}=\"${it.second}\"" },
            missing.isEmpty(),
        )
    }

    /**
     * The app's own sources.
     *
     * Gradle runs this module's unit tests with the module directory as the working
     * directory, so the path is relative to `app/`. An IDE does the same. If it is ever
     * changed, the test fails loudly with the path it looked at rather than passing by
     * finding nothing -- the assertion at the top of the test is what makes that true.
     */
    private fun sourcesDir(): File = File("src/main/kotlin")

    /** Removes line and block comments, so a value mentioned in prose does not count. */
    private fun stripComments(text: String): String = text
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("""//[^\n]*"""), "")
}
