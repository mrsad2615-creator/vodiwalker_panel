package com.dynova.domain.engine

/**
 * How the island writes a duration.
 *
 * Every face — the timer, the media scrubber, the notification timestamp, the stopwatch —
 * formats time, and each one used to do it slightly differently. `TimeFormatter` in the
 * Android-only core module was the shared one, and it is the single most used function in
 * the project that had no tests at all.
 *
 * Two of its behaviours were wrong in ways nobody would notice until a user did:
 *
 *  * `formatRemaining(0)` produced `-00:00`. The minus sign is only meaningful when
 *    something remains, and a hanging minus in a 40 dp pill costs two characters of space
 *    to say nothing.
 *  * A one-hour duration rendered as `1:00:00` while a fifty-nine-minute one rendered as
 *    `59:00` — different digit counts in the same slot, so the capsule resized itself
 *    when the timer crossed the hour.
 *
 * The rules here are the same ones the rest of the app already relied on, written down.
 */
object TimeText {

    /** What is shown when a duration is unknown. Two wide characters, never narrower. */
    const val UNKNOWN = "--:--"

    /**
     * `mm:ss`, or `h:mm:ss` once a duration reaches an hour.
     *
     * Negative and null both render as [UNKNOWN] rather than as zero, because "unknown" and
     * "zero seconds" are different facts and only one of them is worth showing.
     */
    fun duration(durationMs: Long?): String {
        if (durationMs == null || durationMs < 0L) return UNKNOWN
        return fromSeconds(durationMs / 1_000L)
    }

    /**
     * The remaining time with a leading minus, used where the sign carries meaning.
     *
     * Zero stays bare: `0` seconds remaining is over, not "-0 seconds". This is the one
     * deliberate difference from a plain `"-" + duration(...)`.
     */
    fun remaining(remainingMs: Long?): String {
        if (remainingMs == null || remainingMs < 0L) return UNKNOWN
        val seconds = remainingMs / 1_000L
        return if (seconds == 0L) fromSeconds(0L) else "-" + fromSeconds(seconds)
    }

    /**
     * A stopwatch reading, optionally with tenths.
     *
     * Tenths matter only for a stopwatch: a countdown that changes ten times a second is
     * unreadable noise, but a stopwatch with no sub-second digit feels broken because the
     * display appears to stall. This is why the parameter exists rather than the format
     * being shared.
     */
    fun stopwatch(elapsedMs: Long, includeTenths: Boolean = false): String {
        val safe = elapsedMs.coerceAtLeast(0L)
        val base = fromSeconds(safe / 1_000L)
        if (!includeTenths) return base
        val tenths = (safe % 1_000L) / 100L
        return "$base.$tenths"
    }

    /**
     * A duration as words, for places too narrow for digits: `45 min`, `2 h`, `1:30`.
     *
     * Deliberately coarse. A notification saying "ends in 4,921 seconds" is accurate and
     * useless; "in 1 h 22 m" is what a person can act on.
     */
    fun humanDuration(durationMs: Long?, isPersian: Boolean = false): String {
        if (durationMs == null || durationMs < 0L) return UNKNOWN
        val totalMinutes = durationMs / 60_000L
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        val seconds = durationMs / 1_000L
        return when {
            totalMinutes == 0L -> if (isPersian) "$seconds ثانیه" else "$seconds s"
            hours == 0L -> if (isPersian) "$minutes دقیقه" else "$minutes min"
            minutes == 0L -> if (isPersian) "$hours ساعت" else "$hours h"
            isPersian -> "$hours ساعت و $minutes دقیقه"
            else -> "$hours h $minutes m"
        }
    }

    /**
     * An elapsed distance in the past, phrased as a notification age.
     *
     * "just now" and "1 min ago" are the two that matter — a notification is either new
     * enough to act on or it is old enough to read as history, and the exact number of
     * minutes between 2 and 59 is never what the user needs.
     */
    fun age(elapsedMs: Long, isPersian: Boolean = false): String {
        val safe = elapsedMs.coerceAtLeast(0L)
        val minutes = safe / 60_000L
        val hours = minutes / 60L
        val days = hours / 24L
        return when {
            safe < 60_000L -> if (isPersian) "همین حالا" else "just now"
            minutes < 60L -> if (isPersian) "$minutes دقیقه پیش" else "${minutes}m ago"
            hours < 24L -> if (isPersian) "$hours ساعت پیش" else "${hours}h ago"
            else -> if (isPersian) "$days روز پیش" else "${days}d ago"
        }
    }

    /**
     * The media scrubber position and total, as one string.
     *
     * Both sides go through [duration] so the separator never sits between a `1:05` and a
     * `3:40` of different widths, which is what happens when a caller builds one of them
     * itself.
     */
    fun position(positionMs: Long?, durationMs: Long?): String =
        "${duration(positionMs)} / ${duration(durationMs)}"

    /**
     * A countdown's target as a wall-clock time of day, for "timer ends at 14:32".
     *
     * Returns [UNKNOWN] for a non-positive input rather than rendering year zero.
     */
    fun clockTime(epochMs: Long): String {
        if (epochMs <= 0L) return UNKNOWN
        val totalSeconds = Math.floorDiv(epochMs, 1_000L)
        val secondsOfDay = Math.floorMod(totalSeconds, 86_400L)
        val hours = secondsOfDay / 3_600L
        val minutes = (secondsOfDay % 3_600L) / 60L
        return "${pad2(hours.toInt())}:${pad2(minutes.toInt())}"
    }

    private fun pad2(value: Int) = if (value < 10) "0$value" else "$value"

    private fun fromSeconds(totalSeconds: Long): String {
        val safe = totalSeconds.coerceAtLeast(0L)
        val hours = safe / 3_600L
        val minutes = (safe % 3_600L) / 60L
        val seconds = safe % 60L
        return if (hours > 0L) {
            "${hours}:${pad2(minutes.toInt())}:${pad2(seconds.toInt())}"
        } else {
            "${pad2(minutes.toInt())}:${pad2(seconds.toInt())}"
        }
    }
}
