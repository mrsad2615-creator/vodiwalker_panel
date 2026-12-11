package com.dynova.domain.engine

import com.dynova.domain.model.IslandActivity
import com.dynova.domain.model.PlugType

/**
 * What the battery card should say, derived from the samples rather than guessed at the
 * draw call.
 *
 * The battery face decides its headline with a `when` chain inside a Compose function:
 * full, charging with watts, wireless, charging, low, disconnected. Every one of those
 * branches is a product decision, and they are checked in an order that matters — "full"
 * before "charging", because a full battery is still plugged in and the charging headline
 * would otherwise win forever. That chain was not testable and had no stated order.
 *
 * Two things it could never do at all, because they need the previous sample:
 *
 *  * say how long until the battery is full
 *  * distinguish "the charger was unplugged" from "the level dropped on battery"
 *
 * A single `Battery` value cannot tell those apart. A pair of them can, which is what this
 * policy takes.
 */

/** The state of charge as a person would describe it, not as a number. */
enum class BatteryFace {
    /** Plugged in and at 100 %. */
    FULL,

    /** Plugged in and gaining charge, with an estimate when one is available. */
    CHARGING,

    /** Plugged in, not yet gaining charge — wireless coils do this for a second or two. */
    CONNECTED_NOT_CHARGING,

    /** Unplugged and below the low threshold. */
    LOW,

    /** Unplugged and healthy. */
    ON_BATTERY,

    /** The level dropped and the plug just came out, which is the one a user notices. */
    JUST_UNPLUGGED
}

/** How warm the battery is, in the bands Android itself uses. */
enum class ThermalState {
    /** Below 35 °C. Everything is normal. */
    NOMINAL,

    /** 35–40 °C. Charging is throttled by most devices, and the user may feel the phone. */
    WARM,

    /** 40–45 °C. Sustained gaming or fast charging in the sun. */
    HOT,

    /** Above 45 °C. The system will begin cutting charging current. */
    CRITICAL,

    /** Above 50 °C. Not a reading a phone should ever publish unless something is wrong. */
    EXTREME
}

object BatteryInsightPolicy {

    /** Below this, the card turns coral and the island wakes to warn. */
    const val LOW_PERCENT = 20

    /**
     * Below this *while charging*, the charge rate is unreliable enough that an estimate
     * would be a lie. Fast charging tapers heavily near the top and holds a low level for
     * a minute before it ramps.
     */
    const val ESTIMATE_UNRELIABLE_BELOW_PERCENT = 5

    /**
     * Above this the battery is full enough that an estimate is noise — the last few
     * percent take as long as the preceding ten and every phone reports it badly.
     */
    const val ESTIMATE_UNRELIABLE_ABOVE_PERCENT = 95

    /**
     * The shortest elapsed window an estimate is computed over.
     *
     * Battery percentages arrive in whole numbers, so a one-point change over a tenth of a
     * second computes an absurd rate. Ten minutes is enough for a real measurement and
     * short enough that a user watching a slow charge sees the estimate move.
     */
    const val ESTIMATE_WINDOW_MS = 10 * 60_000L

    /**
     * The longest estimate worth showing.
     *
     * A phone on a weak cable can genuinely take two days to fill. "2880 min" is not an
     * estimate, it is a reason to buy a cable, and the card has no room for it. Three
     * hours is the point past which a number stops helping anyone plan.
     */
    const val MAX_ESTIMATE_MINUTES = 180

    /** The nominal pack voltage used to convert watts into milliamps when a device omits it. */
    const val NOMINAL_PACK_VOLTAGE_MV = 3_850

    // ---------------------------------------------------------------- the face

    /**
     * Which headline the card should draw.
     *
     * [previous] is the sample one update ago, or null on the first reading after the
     * island starts. Without it, `JUST_UNPLUGGED` is unreachable and the charger
     * disconnect is indistinguishable from a level drop.
     */
    fun face(current: IslandActivity.Battery, previous: IslandActivity.Battery?): BatteryFace = when {
        current.isFull -> BatteryFace.FULL

        current.isCharging -> if (isGainingCharge(current, previous)) BatteryFace.CHARGING
            else BatteryFace.CONNECTED_NOT_CHARGING

        // the plug came out and the level is still healthy: the user wants to know
        previous != null && previous.isCharging && !current.isCharging -> BatteryFace.JUST_UNPLUGGED

        current.isLowBattery || current.percentage <= LOW_PERCENT -> BatteryFace.LOW

        else -> BatteryFace.ON_BATTERY
    }

    /**
     * True when the level actually went up, or when there is no previous sample and the
     * device claims to be charging.
     *
     * A phone on a wireless pad reports `isCharging` as soon as the coil couples, several
     * seconds before the level moves, and a phone on a weak cable can report charging while
     * the level falls. Both look like a bug to the user if the headline says "Charging".
     */
    private fun isGainingCharge(current: IslandActivity.Battery, previous: IslandActivity.Battery?): Boolean {
        // Three distinct cases, and they must not be collapsed:
        //
        //  * No previous sample at all — the island just started, a phone that has been
        //    charging for an hour reports a healthy level, and there is no history to
        //    distrust. Trust the system's `isCharging`.
        //  * A charger attached one sample ago — this is the wireless-pad case. isCharging
        //    flips as soon as the coil couples, seconds before a single point moves, so
        //    "connected, not charging yet" is the honest answer until the level rises.
        //  * Already charging — the level has to actually go up, or a weak cable claiming
        //    to charge while the battery falls gets described as charging.
        if (previous == null) return true
        if (!previous.isCharging) return false
        return current.percentage > previous.percentage
    }

    /**
     * The short label for the compact pill.
     *
     * This is the third place the same decision was written: the compact pill had its own
     * eight-line chain with its own 20 W threshold, and it disagreed with the expanded
     * card — a 15 W charger showed a bare "Charging" in the pill and a watt estimate in
     * the card for the same second of the same charge. One function, both call sites.
     */
    fun compactLabel(
        current: IslandActivity.Battery,
        previous: IslandActivity.Battery?,
        isPersian: Boolean
    ): String = when (face(current, previous)) {
        BatteryFace.FULL -> if (isPersian) "کامل" else "Full"
        BatteryFace.CHARGING -> watts(current)?.let { "${it}W" }
            ?: if (isPersian) "شارژ" else "Charging"
        BatteryFace.CONNECTED_NOT_CHARGING -> if (isPersian) "متصل" else "Connected"
        BatteryFace.LOW -> if (isPersian) "کم" else "Low"
        BatteryFace.JUST_UNPLUGGED -> if (isPersian) "قطع شارژ" else "Unplugged"
        BatteryFace.ON_BATTERY -> if (isPersian) "باتری" else "Battery"
    }

    /** True when the card should turn coral rather than emerald. */
    fun isWarningFace(face: BatteryFace): Boolean =
        face == BatteryFace.LOW || face == BatteryFace.JUST_UNPLUGGED

    // ---------------------------------------------------------------- time to full

    /**
     * How long until the battery is full, or null when that cannot be said honestly.
     *
     * Null is the right answer far more often than not, and returning it is the whole
     * feature: an estimate that is wrong by an hour is worse than no estimate, because the
     * user plans around it. The conditions for a real number are strict, and each one is
     * here because it produced garbage without it.
     */
    fun estimateToFullMinutes(
        current: IslandActivity.Battery,
        previous: IslandActivity.Battery?,
        elapsedBetweenMs: Long
    ): Int? {
        if (!current.isCharging || current.isFull) return null
        if (current.percentage < ESTIMATE_UNRELIABLE_BELOW_PERCENT) return null
        if (current.percentage > ESTIMATE_UNRELIABLE_ABOVE_PERCENT) return null
        if (previous == null || elapsedBetweenMs < ESTIMATE_WINDOW_MS) return null
        if (!previous.isCharging) return null
        val gained = current.percentage - previous.percentage
        if (gained <= 0) return null

        val percentPerMs = gained.toDouble() / elapsedBetweenMs.toDouble()
        val remainingPercent = 100 - current.percentage
        val minutes = (remainingPercent / percentPerMs) / 60_000.0
        if (!minutes.isFinite() || minutes <= 0.0) return null

        if (minutes > MAX_ESTIMATE_MINUTES.toDouble()) return null
        return minutes.toInt().coerceAtLeast(1)
    }

    /** `1 h 20 m`, `45 m`, or null when there is no honest estimate. */
    fun formatEstimate(minutes: Int?, isPersian: Boolean): String? {
        val m = minutes ?: return null
        if (m <= 0) return null
        val hours = m / 60
        val rest = m % 60
        return when {
            !isPersian && hours == 0 -> "$m min"
            !isPersian && rest == 0 -> "$hours h"
            !isPersian -> "$hours h $rest m"
            hours == 0 -> "$m دقیقه"
            rest == 0 -> "$hours ساعت"
            else -> "$hours ساعت و $rest دقیقه"
        }
    }

    // ---------------------------------------------------------------- the plug

    /**
     * What kind of charger is attached, described for a human, or null when unplugged.
     *
     * The distinction between AC and USB matters to the user because it explains why the
     * charge is slow, and `DOCK` is separate because the same phone on a desk dock may be
     * charging at 500 mA and the user blames the cable.
     */
    fun plugLabel(plug: PlugType, isPersian: Boolean): String? = when (plug) {
        PlugType.NONE -> null
        PlugType.AC -> if (isPersian) "آداپتور" else "AC Adapter"
        PlugType.USB -> "USB"
        PlugType.WIRELESS -> if (isPersian) "شارژ بی‌سیم" else "Wireless"
        PlugType.DOCK -> if (isPersian) "داک" else "Dock"
    }

    /**
     * The charge power as a whole number of watts, or null when the device did not report
     * it or the reading is not credible.
     *
     * Negative and absurd values are dropped rather than clamped: a phone cannot charge at
     * 400 W, so a reading that says it did is a driver bug and printing "400W" makes the
     * app look broken.
     */
    fun watts(current: IslandActivity.Battery): Int? {
        if (!current.isCharging) return null
        val w = current.chargingWatts ?: return null
        if (!w.isFinite() || w <= 0f || w > 240f) return null
        return w.toInt()
    }

    /**
     * The charging current in milliamps, estimated from watts when the device reports
     * power and from the pack voltage otherwise.
     */
    fun currentMilliamps(current: IslandActivity.Battery): Int? {
        if (!current.isCharging) return null
        val w = current.chargingWatts ?: return null
        if (!w.isFinite() || w <= 0f) return null
        // the pack voltage is optional on Android; when it is absent the nominal 3.85 V
        // is a better guess than dividing by a sensor that did not answer
        val voltsMv = (current.voltageMv ?: NOMINAL_PACK_VOLTAGE_MV).coerceAtLeast(3_000)
        val volts = voltsMv / 1_000.0
        val amps = w / volts
        if (!amps.isFinite() || amps <= 0.0 || amps > 12.0) return null
        return (amps * 1_000.0).toInt()
    }

    // ---------------------------------------------------------------- temperature

    /**
     * The thermal band for a reading.
     *
     * A null temperature is `NOMINAL` rather than unknown, because most devices do not
     * publish one and treating "no reading" as a problem would show a warning on nearly
     * every phone.
     */
    fun thermalState(temperatureTenthsC: Int?): ThermalState {
        val tenths = temperatureTenthsC ?: return ThermalState.NOMINAL
        return when {
            tenths >= 500 -> ThermalState.EXTREME
            tenths >= 450 -> ThermalState.CRITICAL
            tenths >= 400 -> ThermalState.HOT
            tenths >= 350 -> ThermalState.WARM
            else -> ThermalState.NOMINAL
        }
    }

    /**
     * True when the island should surface a thermal warning at all.
     *
     * Warm is deliberately not enough. A phone that reaches 36 °C while fast charging is
     * behaving exactly as designed, and warning about it teaches the user to ignore the
     * warning that matters.
     */
    fun shouldWarnAboutHeat(state: ThermalState): Boolean =
        state == ThermalState.HOT || state == ThermalState.CRITICAL || state == ThermalState.EXTREME

    /** The temperature as one decimal, or null when absent. Never locale-formatted here. */
    fun temperatureText(temperatureTenthsC: Int?): String? {
        val t = temperatureTenthsC ?: return null
        if (t <= -100 || t >= 1_500) return null
        val whole = t / 10
        val frac = (if (t < 0) -t else t) % 10
        return "$whole.${frac}°C"
    }

    // ---------------------------------------------------------------- the alert window

    /**
     * How long a battery alert should stay on the island.
     *
     * Low battery gets longer than a full charge because the user has to act on it, and a
     * thermal warning gets longer still because it is the one that means "stop what you
     * are doing". Both scale down when something more important is on screen, which the
     * priority engine applies; this only decides the ceiling.
     */
    fun alertDurationMs(face: BatteryFace, thermal: ThermalState): Long = when {
        shouldWarnAboutHeat(thermal) -> 9_000L
        face == BatteryFace.LOW -> 7_000L
        face == BatteryFace.FULL -> 5_000L
        face == BatteryFace.JUST_UNPLUGGED -> 4_000L
        else -> 3_500L
    }

    /**
     * Whether a level change is worth waking the island for.
     *
     * Every percentage point produces an update and a full battery card for a whole
     * charging session is the single most common reason people turn an always-on display
     * off. Only the transitions that carry information wake it.
     */
    fun shouldSurface(
        current: IslandActivity.Battery,
        previous: IslandActivity.Battery?
    ): Boolean {
        if (previous == null) return true
        if (current.isCharging != previous.isCharging) return true
        if (current.isFull != previous.isFull) return true
        if (current.isLowBattery != previous.isLowBattery) return true
        if (current.plugType != previous.plugType) return true
        if (thermalState(current.temperatureTenthsC) != thermalState(previous.temperatureTenthsC)) return true
        return false
    }
}
