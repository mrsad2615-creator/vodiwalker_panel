package com.hadaf.domain.psychometrics.archive

import com.hadaf.domain.psychometrics.model.ExerciseId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProfileExportTest {

    private fun record(day: Long, accuracy: Int = 80, usable: Boolean = true, exercise: ExerciseId = ExerciseId.VISION_VISUAL_SEARCH) =
        ProfileSnapshot.SessionRecord("s-$day", exercise, day, accuracy, qualityUsable = usable)

    @Test
    fun csvQuotesOnlyWhenItMust() {
        assertEquals("plain", ProfileExport.csvField("plain"))
        assertEquals("\"a,b\"", ProfileExport.csvField("a,b"))
        assertEquals("\"he said \"\"hi\"\"\"", ProfileExport.csvField("he said \"hi\""))
        assertEquals("\"line\nbreak\"", ProfileExport.csvField("line\nbreak"))
    }

    @Test
    fun theCsvHasAHeaderABoundaryAndOneRowPerSession() {
        val csv = ProfileExport.sessionsCsv(listOf(record(3), record(1), record(2)))
        val lines = csv.trim().lines()
        assertTrue(lines[0].startsWith("# HADAF session export"))
        assertTrue(lines[1].contains("says nothing about intelligence"))
        assertTrue(lines[2].startsWith("session_id,epoch_day"))
        assertEquals(6, lines.size)
        // Sorted by day, not by insertion order.
        assertTrue(lines[3].contains(",1,"))
        assertTrue(lines[5].contains(",3,"))
    }

    @Test
    fun anEmptyExportStillCarriesTheHeaderAndTheBoundary() {
        val csv = ProfileExport.sessionsCsv(emptyList())
        assertTrue(csv.contains("session_id"))
        assertTrue(csv.contains("diagnosis"))
        assertEquals(3, csv.trim().lines().size)
    }

    @Test
    fun theJsonIsWellFormedEnoughToParseByShape() {
        val snapshot = ProfileSnapshot.build((0L until 6L).map { record(it, 60 + it.toInt() * 4) }, today = 6L)
        val json = ProfileExport.snapshotJson(snapshot)
        assertTrue(json.startsWith("{\n"))
        assertTrue(json.trim().endsWith("}"))
        assertEquals(json.count { it == '{' }, json.count { it == '}' })
        assertEquals(json.count { it == '[' }, json.count { it == ']' })
        assertTrue(json.contains("\"sessions\": 6"))
        assertTrue(json.contains("\"boundary_en\""))
        assertTrue(json.contains("says nothing about intelligence"))
    }

    @Test
    fun missingSectionsAreNullRatherThanZero() {
        val empty = ProfileSnapshot.build(emptyList(), today = 1L)
        val json = ProfileExport.snapshotJson(empty)
        assertTrue(json.contains("\"trend\": null"))
        assertTrue(json.contains("\"time_shape\": null"))
        assertTrue(json.contains("\"recent_accuracy_pct\": null") || json.contains("\"percentile\": null"))
    }

    @Test
    fun jsonStringsEscapeWhatTheyMust() {
        assertEquals("\"a\\\"b\"", ProfileExport.jsonString("a\"b"))
        assertEquals("\"back\\\\slash\"", ProfileExport.jsonString("back\\slash"))
        assertEquals("\"tab\\there\"", ProfileExport.jsonString("tab\there"))
        assertTrue(ProfileExport.jsonString("\u0001").contains("\\u0001"))
    }

    @Test
    fun fileNamesAreSafeAndSortable() {
        assertEquals("hadaf-sessions-19723.csv", ProfileExport.fileName("hadaf-sessions", 19723, "csv"))
        assertEquals("badname-19723.json", ProfileExport.fileName("?? bad name ??", 19723, "json"))
        assertEquals("hadaf-1.json", ProfileExport.fileName("???", 1, "json"))
    }

    @Test
    fun sizeAndManifestAreHonestAboutLargeExports() {
        assertEquals(5, ProfileExport.sizeBytes("hello"))
        assertTrue(ProfileExport.isLarge("x".repeat(600_000)))
        assertFalse(ProfileExport.isLarge("small"))
        val (fa, en) = ProfileExport.manifest(12, "x".repeat(2048))
        assertTrue(fa.contains("۱۲") || fa.contains("12"))
        assertTrue(en.contains("12 sessions"))
    }
}
