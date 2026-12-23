package com.sukoon.dhikr.domain.logic

import com.sukoon.dhikr.domain.model.Dhikr
import com.sukoon.dhikr.domain.model.Goal
import com.sukoon.dhikr.domain.model.GoalProgressEntry
import com.sukoon.dhikr.domain.model.Reminder
import com.sukoon.dhikr.domain.model.SessionRecord

/**
 * Backup / restore codec. The backup file is a single JSON document that the
 * user owns — the app never sends it anywhere.
 *
 * Schema 1 layout:
 * {
 *   "app": "sukoon", "schema": 1, "exportedAt": <ms>,
 *   "dhikrs": [ ...user dhikrs... ],          // built-ins re-attached by id
 *   "builtInFavorites": ["builtin.x", ...],
 *   "sessions": [ ... ],
 *   "goals": [ ... ], "goalProgress": [ ... ],
 *   "reminders": [ ... ],
 *   "settings": { "language": "fa", ... }
 * }
 */
object BackupCodec {

    const val APP_TAG = "sukoon"
    const val SCHEMA_VERSION = 1

    data class BackupPayload(
        val exportedAtMs: Long,
        val userDhikrs: List<Dhikr>,
        val builtInFavorites: List<String>,
        val sessions: List<SessionRecord>,
        val goals: List<Goal>,
        val goalProgress: List<GoalProgressEntry>,
        val reminders: List<Reminder>,
        val settings: Map<String, String>,
    )

    enum class ImportMode { MERGE, REPLACE }

    data class ImportResult(
        val payload: BackupPayload,
        val mode: ImportMode,
    )

    fun encode(p: BackupPayload): String {
        val root = Json.obj(
            "app" to Json.str(APP_TAG),
            "schema" to Json.num(SCHEMA_VERSION),
            "exportedAt" to Json.num(p.exportedAtMs),
            "dhikrs" to Json.arr(p.userDhikrs.map(::dhikrToJson)),
            "builtInFavorites" to Json.arr(p.builtInFavorites.map { Json.str(it) }),
            "sessions" to Json.arr(p.sessions.map(::sessionToJson)),
            "goals" to Json.arr(p.goals.map(::goalToJson)),
            "goalProgress" to Json.arr(p.goalProgress.map(::progressToJson)),
            "reminders" to Json.arr(p.reminders.map(::reminderToJson)),
            "settings" to Json.obj(*p.settings.map { (k, v) -> k to Json.str(v) }.toTypedArray()),
        )
        return root.write()
    }

    fun decode(text: String): BackupPayload {
        val root = JsonValue.parse(text).asObjOrNull()
            ?: throw IllegalArgumentException("Backup root must be an object")
        val app = root.fields["app"]?.asStrOrNull()?.value
        require(app == APP_TAG) { "Not a SUKOON backup (app=$app)" }
        val schema = root.fields["schema"]?.asIntOrNull()
        require(schema == SCHEMA_VERSION) { "Unsupported backup schema: $schema" }

        val dhikrs = root.fields["dhikrs"]?.asArrOrNull()?.items
            ?.map { dhikrFromJson(it.asObjOrNull() ?: error("bad dhikr")) } ?: emptyList()
        val favorites = root.fields["builtInFavorites"]?.asArrOrNull()?.items
            ?.mapNotNull { it.asStrOrNull()?.value } ?: emptyList()
        val sessions = root.fields["sessions"]?.asArrOrNull()?.items
            ?.map { sessionFromJson(it.asObjOrNull() ?: error("bad session")) } ?: emptyList()
        val goals = root.fields["goals"]?.asArrOrNull()?.items
            ?.map { goalFromJson(it.asObjOrNull() ?: error("bad goal")) } ?: emptyList()
        val progress = root.fields["goalProgress"]?.asArrOrNull()?.items
            ?.map { progressFromJson(it.asObjOrNull() ?: error("bad progress")) } ?: emptyList()
        val reminders = root.fields["reminders"]?.asArrOrNull()?.items
            ?.map { reminderFromJson(it.asObjOrNull() ?: error("bad reminder")) } ?: emptyList()
        val settings = root.fields["settings"]?.asObjOrNull()?.fields
            ?.mapNotNull { (k, v) -> v.asStrOrNull()?.let { k to it.value } }?.toMap() ?: emptyMap()

        return BackupPayload(
            exportedAtMs = root.fields["exportedAt"]?.asLongOrNull() ?: 0L,
            userDhikrs = dhikrs,
            builtInFavorites = favorites,
            sessions = sessions,
            goals = goals,
            goalProgress = progress,
            reminders = reminders,
            settings = settings,
        )
    }

    // ---- individual mappings ----

    private fun dhikrToJson(d: Dhikr) = Json.obj(
        "id" to Json.str(d.id),
        "arabic" to Json.str(d.arabic),
        "transliteration" to Json.str(d.transliteration),
        "translationFa" to Json.str(d.translationFa),
        "meaningEn" to Json.str(d.meaningEn),
        "categoryId" to Json.str(d.categoryId),
        "recommendedCount" to (d.recommendedCount?.let { Json.num(it) } ?: Json.nul),
        "sourceNoteFa" to Json.str(d.sourceNoteFa),
        "sourceNoteEn" to Json.str(d.sourceNoteEn),
        "createdAt" to Json.num(d.createdAtMs),
        "updatedAt" to Json.num(d.updatedAtMs),
    )

    private fun dhikrFromJson(o: JsonValue.Obj): Dhikr {
        fun s(k: String) = o.fields[k]?.asStrOrNull()?.value ?: ""
        fun l(k: String) = o.fields[k]?.asLongOrNull() ?: 0L
        return Dhikr(
            id = s("id"),
            arabic = s("arabic"),
            transliteration = s("transliteration"),
            translationFa = s("translationFa"),
            meaningEn = s("meaningEn"),
            categoryId = s("categoryId"),
            recommendedCount = o.fields["recommendedCount"]?.asIntOrNull(),
            sourceNoteFa = s("sourceNoteFa"),
            sourceNoteEn = s("sourceNoteEn"),
            isBuiltIn = false,
            isFavorite = false,
            createdAtMs = l("createdAt"),
            updatedAtMs = l("updatedAt"),
        )
    }

    private fun sessionToJson(s: SessionRecord) = Json.obj(
        "id" to Json.str(s.id),
        "dhikrId" to Json.str(s.dhikrId),
        "startedAt" to Json.num(s.startedAtMs),
        "endedAt" to Json.num(s.endedAtMs),
        "count" to Json.num(s.count),
        "target" to (s.target?.let { Json.num(it) } ?: Json.nul),
        "roundsPlanned" to Json.num(s.roundsPlanned),
        "roundsCompleted" to Json.num(s.roundsCompleted),
    )

    private fun sessionFromJson(o: JsonValue.Obj): SessionRecord {
        fun s(k: String) = o.fields[k]?.asStrOrNull()?.value ?: ""
        fun l(k: String) = o.fields[k]?.asLongOrNull() ?: 0L
        return SessionRecord(
            id = s("id"),
            dhikrId = s("dhikrId"),
            startedAtMs = l("startedAt"),
            endedAtMs = l("endedAt"),
            count = o.fields["count"]?.asIntOrNull() ?: 0,
            target = o.fields["target"]?.asIntOrNull(),
            roundsPlanned = o.fields["roundsPlanned"]?.asIntOrNull() ?: 1,
            roundsCompleted = o.fields["roundsCompleted"]?.asIntOrNull() ?: 0,
        )
    }

    private fun goalToJson(g: Goal) = Json.obj(
        "id" to Json.str(g.id),
        "title" to Json.str(g.title),
        "dhikrId" to (g.dhikrId?.let { Json.str(it) } ?: Json.nul),
        "targetCount" to Json.num(g.targetCount),
        "periodDays" to Json.num(g.periodDays),
        "isActive" to Json.bool(g.isActive),
        "createdAt" to Json.num(g.createdAtMs),
        "reminderHour" to (g.reminderHour?.let { Json.num(it) } ?: Json.nul),
        "reminderMinute" to (g.reminderMinute?.let { Json.num(it) } ?: Json.nul),
    )

    private fun goalFromJson(o: JsonValue.Obj): Goal {
        fun s(k: String) = o.fields[k]?.asStrOrNull()?.value ?: ""
        return Goal(
            id = s("id"),
            title = s("title"),
            dhikrId = o.fields["dhikrId"]?.asStrOrNull()?.value,
            targetCount = o.fields["targetCount"]?.asIntOrNull() ?: 1,
            periodDays = o.fields["periodDays"]?.asIntOrNull() ?: 1,
            isActive = o.fields["isActive"]?.asBoolOrNull() ?: true,
            createdAtMs = o.fields["createdAt"]?.asLongOrNull() ?: 0L,
            reminderHour = o.fields["reminderHour"]?.asIntOrNull(),
            reminderMinute = o.fields["reminderMinute"]?.asIntOrNull(),
        )
    }

    private fun progressToJson(p: GoalProgressEntry) = Json.obj(
        "goalId" to Json.str(p.goalId),
        "epochDay" to Json.num(p.epochDay),
        "count" to Json.num(p.count),
    )

    private fun progressFromJson(o: JsonValue.Obj) = GoalProgressEntry(
        goalId = o.fields["goalId"]?.asStrOrNull()?.value ?: "",
        epochDay = o.fields["epochDay"]?.asLongOrNull() ?: 0L,
        count = o.fields["count"]?.asIntOrNull() ?: 0,
    )

    private fun reminderToJson(r: Reminder) = Json.obj(
        "id" to Json.str(r.id),
        "label" to Json.str(r.label),
        "hour" to Json.num(r.hour),
        "minute" to Json.num(r.minute),
        "daysMask" to Json.num(r.daysMask),
        "isEnabled" to Json.bool(r.isEnabled),
    )

    private fun reminderFromJson(o: JsonValue.Obj): Reminder {
        fun s(k: String) = o.fields[k]?.asStrOrNull()?.value ?: ""
        return Reminder(
            id = s("id"),
            label = s("label"),
            hour = o.fields["hour"]?.asIntOrNull() ?: 0,
            minute = o.fields["minute"]?.asIntOrNull() ?: 0,
            daysMask = o.fields["daysMask"]?.asIntOrNull() ?: ReminderPlanner.ALL_DAYS,
            isEnabled = o.fields["isEnabled"]?.asBoolOrNull() ?: true,
        )
    }
}
