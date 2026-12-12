package com.hadaf.domain.psychometrics.goal

/**
 * The vocabulary of the local measurement log.
 *
 * Owner's rule for v16.1: **every section must be measured.** A section that cannot be judged is a
 * section that cannot be defended, so each surface owns a small set of events from which one funnel
 * or one success rate can be computed. The names below are the whole alphabet; `docs/UX_INSTRUMENTATION.md`
 * maps each section to the events and the verdict it yields.
 *
 * Nothing here leaves the device: no network permission exists in the manifest, and the log is
 * exportable only through the clipboard like every other artefact.
 */
object UxInstrumentation {

    /** Surfaces of the app, as a person experiences them. */
    enum class Section(val wireName: String) {
        ONBOARDING("onboarding"),
        HOME("home"),
        ARENA("arena"),
        JOURNEY("journey"),
        ANALYTICS("analytics"),
        ASSESSMENT("assessment"),
        LIBRARY("library"),
        SETTINGS("settings");

        companion object {
            fun fromWire(value: String): Section? = entries.firstOrNull { it.wireName == value }
        }
    }

    /**
     * Events. Deliberately coarse: a log fine enough to reconstruct a keystroke is a surveillance
     * log, not a measurement.
     */
    enum class Event(val wireName: String, val section: Section) {
        /** The home screen became visible; numeric value = 0 when the today-card had a suggestion. */
        HOME_SHOWN("home_shown", Section.HOME),

        /** The today-card's action was tapped; value = 1 when the user picked the suggested protocol. */
        TODAY_ACTION_TAPPED("today_action_tapped", Section.HOME),

        /** Time from home-visible to the first trial began, in ms. The one number home is judged on. */
        TIME_TO_FIRST_TRIAL("time_to_first_trial", Section.HOME),

        SESSION_STARTED("session_started", Section.ARENA),
        SESSION_FINISHED("session_finished", Section.ARENA),

        /** The run was practice, so its XP is zero and its score is not a measurement. */
        SESSION_AS_PRACTICE("session_as_practice", Section.ARENA),

        /** The person pressed stop mid-trial; value = elapsed ms. */
        SESSION_STOPPED_EARLY("session_stopped_early", Section.ARENA),

        JOURNEY_OPENED("journey_opened", Section.JOURNEY),
        STAGE_NODE_TAPPED("stage_node_tapped", Section.JOURNEY),

        ANALYTICS_OPENED("analytics_opened", Section.ANALYTICS),

        ASSESSMENT_OPENED("assessment_opened", Section.ASSESSMENT),

        /** A battery was committed; value = 1 for the baseline, 0 for an independent re-test. */
        ASSESSMENT_FINISHED("assessment_finished", Section.ASSESSMENT),

        /** Which presentation was on screen, so a reading of the numbers can be reproduced. */
        REPORT_VIEWED("report_viewed", Section.ANALYTICS),

        LIBRARY_SEARCHED("library_searched", Section.LIBRARY),
        LIBRARY_PROTOCOL_OPENED("library_protocol_opened", Section.LIBRARY),

        SETTINGS_OPENED("settings_opened", Section.SETTINGS),
        THEME_TOGGLED("theme_toggled", Section.SETTINGS),
        FONT_SCALE_CHANGED("font_scale_changed", Section.SETTINGS),
        HAPTICS_TOGGLED("haptics_toggled", Section.SETTINGS),

        /** The reminder switch was flipped on or off; value 1 = on. */
        REMINDER_TOGGLED("reminder_toggled", Section.SETTINGS),
        REMINDER_WINDOW_CHANGED("reminder_window_changed", Section.SETTINGS),

        /** The reminder actually fired; the only honest engagement number. */
        REMINDER_FIRED("reminder_fired", Section.HOME),
        ONBOARDING_STEP("onboarding_step", Section.ONBOARDING),
        ONBOARDING_FINISHED("onboarding_finished", Section.ONBOARDING);
    }

    /** Everything the log will accept, checked before it is written. */
    fun isKnown(name: String): Boolean = Event.entries.any { it.wireName == name }

    /** The section an event belongs to, so a caller cannot file it under the wrong surface. */
    fun sectionOf(name: String): Section? = Event.entries.firstOrNull { it.wireName == name }?.section
}
