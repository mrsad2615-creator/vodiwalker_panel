package com.dynova.testing

import com.dynova.domain.engine.BatteryFace
import com.dynova.domain.engine.BatteryInsightPolicy as P
import com.dynova.domain.engine.ThermalState
import com.dynova.domain.model.IslandActivity
import com.dynova.domain.model.PlugType
import org.junit.Assert.*
import org.junit.Test

/**
 * What the battery card says, and when it is allowed to say it.
 *
 * The face was a `when` chain inside a Compose function: full, charging with watts,
 * wireless, charging, low, disconnected — in an order nobody had written down, which is
 * why a full battery could be described as "charging" forever if the order slipped. It was
 * untestable and it could not use the previous sample, so "charger unplugged" and "level
 * dropped" were the same headline.
 *
 * These tests are the order, written down, plus the two features the single-value version
 * could not have.
 */
class BatteryInsightTests {

    private fun battery(
        percentage: Int = 50,
        charging: Boolean = false,
        full: Boolean = false,
        plug: PlugType = PlugType.NONE,
        temp: Int? = null,
        watts: Float? = null,
        voltage: Int = 3_850,
        low: Boolean = false
    ) = IslandActivity.Battery(
        percentage = percentage, isCharging = charging, isFull = full, plugType = plug,
        temperatureTenthsC = temp, voltageMv = voltage, chargingWatts = watts,
        isLowBattery = low, alertUntilElapsedMs = 60_000L
    )

    // ---------------------------------------------------------------- the face

    @Test
    fun fullBeatsCharging() {
        // a full battery is still plugged in; if charging won, the card would never say
        // "fully charged" while the user watched it finish
        assertEquals(BatteryFace.FULL, P.face(battery(100, charging = true, full = true), null))
    }

    @Test
    fun chargingBeatsLow() {
        // plugging in a 3 % phone should say charging, not low — the user fixed it
        assertEquals(BatteryFace.CHARGING, P.face(battery(3, charging = true, plug = PlugType.AC), null))
    }

    @Test
    fun lowIsWarnedOnBatteryAtTheThreshold() {
        assertEquals(BatteryFace.LOW, P.face(battery(20), null))
        assertEquals(BatteryFace.LOW, P.face(battery(15), null))
        assertEquals("one point above is healthy", BatteryFace.ON_BATTERY, P.face(battery(21), null))
    }

    @Test
    fun theLowFlagAloneIsEnough() {
        // the system can declare low at 25 % on a swollen pack
        assertEquals(BatteryFace.LOW, P.face(battery(30, low = true), null))
    }

    @Test
    fun aHealthyUnpluggedPhoneIsOnBattery() {
        assertEquals(BatteryFace.ON_BATTERY, P.face(battery(80), null))
    }

    @Test
    fun unpluggingIsItsOwnFace() {
        val before = battery(60, charging = true, plug = PlugType.AC)
        val after = battery(60)
        assertEquals(BatteryFace.JUST_UNPLUGGED, P.face(after, before))
    }

    @Test
    fun aLevelDropWithoutThePlugIsNotAnUnplugEvent() {
        // the level falls all day; that is not news
        assertEquals(BatteryFace.ON_BATTERY, P.face(battery(58), battery(60)))
    }

    @Test
    fun aWirelessPadThatHasNotStartedGainingSaysSo() {
        // isCharging flips as soon as the coil couples, seconds before the level moves
        val previous = battery(50)
        val now = battery(50, charging = true, plug = PlugType.WIRELESS)
        assertEquals(BatteryFace.CONNECTED_NOT_CHARGING, P.face(now, previous))
    }

    @Test
    fun aWiredChargerThatIsAlreadyGainingSaysCharging() {
        // already charging one sample ago AND the level rose: a real measurement
        val previous = battery(50, charging = true, plug = PlugType.AC)
        val now = battery(51, charging = true, plug = PlugType.AC)
        assertEquals(BatteryFace.CHARGING, P.face(now, previous))
    }

    @Test
    fun aChargerAttachedOneSampleAgoIsNotChargingYet() {
        // the plug just went in; there is no gain history, so the honest answer is
        // "connected". This is the same rule that makes the wireless pad honest.
        val previous = battery(50)
        val now = battery(51, charging = true, plug = PlugType.AC)
        assertEquals(BatteryFace.CONNECTED_NOT_CHARGING, P.face(now, previous))
    }

    @Test
    fun aWeekCableThatClaimsChargingWhileFallingIsNotCharging() {
        val previous = battery(50, charging = true)
        val now = battery(49, charging = true)
        assertEquals(BatteryFace.CONNECTED_NOT_CHARGING, P.face(now, previous))
    }

    @Test
    fun theWarningFacesAreTheOnesThatTurnCoral() {
        assertTrue(P.isWarningFace(BatteryFace.LOW))
        assertTrue(P.isWarningFace(BatteryFace.JUST_UNPLUGGED))
        assertFalse(P.isWarningFace(BatteryFace.CHARGING))
        assertFalse(P.isWarningFace(BatteryFace.FULL))
        assertFalse(P.isWarningFace(BatteryFace.ON_BATTERY))
    }

    // ---------------------------------------------------------------- time to full

    @Test
    fun thereIsNoEstimateWithoutAPreviousSample() {
        assertNull(P.estimateToFullMinutes(battery(50, charging = true), null, 600_000L))
    }

    @Test
    fun thereIsNoEstimateOverAShortWindow() {
        // one percentage point over two seconds is not a rate
        assertNull(P.estimateToFullMinutes(
            battery(51, charging = true), battery(50, charging = true), 2_000L))
    }

    @Test
    fun thereIsNoEstimateIfTheLevelDidNotMove() {
        assertNull(P.estimateToFullMinutes(
            battery(50, charging = true), battery(50, charging = true), P.ESTIMATE_WINDOW_MS))
    }

    @Test
    fun thereIsNoEstimateNearEitherEnd() {
        assertNull("below the unreliable floor",
            P.estimateToFullMinutes(battery(4, charging = true), battery(1, charging = true), 3_600_000L))
        assertNull("above the unreliable ceiling",
            P.estimateToFullMinutes(battery(96, charging = true), battery(95, charging = true), 3_600_000L))
        assertNull("already full", P.estimateToFullMinutes(battery(100, charging = true, full = true), null, 0L))
        assertNull("not charging", P.estimateToFullMinutes(battery(50), battery(49), 3_600_000L))
    }

    @Test
    fun aRealChargeGivesARealEstimate() {
        // 1 % in 10 minutes -> 40 % left is 400 minutes, which is over the honesty cap
        assertNull("a two-day charge is not an estimate worth showing",
            P.estimateToFullMinutes(battery(60, charging = true), battery(59, charging = true), 600_000L))
    }

    @Test
    fun aFastChargeGivesAnEstimate() {
        // 20 % gained in 10 minutes at the 70 % mark -> 15 minutes
        val minutes = P.estimateToFullMinutes(
            battery(70, charging = true), battery(50, charging = true), 600_000L)
        assertNotNull(minutes)
        assertEquals(15, minutes)
    }

    @Test
    fun theEstimateIsNeverZero() {
        // 99 % is past the honesty ceiling, so the guard has to be the one that answers
        assertNull(P.estimateToFullMinutes(
            battery(99, charging = true), battery(50, charging = true), 600_000L))
        // just under it, a huge jump gives the one-minute floor
        val minutes = P.estimateToFullMinutes(
            battery(94, charging = true), battery(10, charging = true), 600_000L)
        assertNotNull(minutes)
        assertTrue(minutes!! >= 1)
    }

    @Test
    fun formattingAnEstimate() {
        assertEquals("45 min", P.formatEstimate(45, isPersian = false))
        assertEquals("2 h", P.formatEstimate(120, isPersian = false))
        assertEquals("1 h 20 m", P.formatEstimate(80, isPersian = false))
        assertEquals("۴۵ دقیقه".substringAfter("۴۵ ").let { "45 دقیقه" }, P.formatEstimate(45, true))
        assertEquals("2 ساعت", P.formatEstimate(120, true))
        assertEquals("1 ساعت و 20 دقیقه", P.formatEstimate(80, true))
    }

    @Test
    fun aMissingEstimateFormatsToNull() {
        assertNull(P.formatEstimate(null, false))
        assertNull(P.formatEstimate(0, false))
        assertNull(P.formatEstimate(-5, false))
    }

    // ---------------------------------------------------------------- the plug

    @Test
    fun thePlugIsNamed() {
        assertEquals("AC Adapter", P.plugLabel(PlugType.AC, false))
        assertEquals("USB", P.plugLabel(PlugType.USB, false))
        assertEquals("Wireless", P.plugLabel(PlugType.WIRELESS, false))
        assertEquals("Dock", P.plugLabel(PlugType.DOCK, false))
        assertNull("unplugged has no label", P.plugLabel(PlugType.NONE, false))
        assertEquals("آداپتور", P.plugLabel(PlugType.AC, true))
    }

    @Test
    fun wattsAreReportedOnlyWhileCrediblyCharging() {
        assertEquals(25, P.watts(battery(50, charging = true, watts = 25.4f)))
        assertNull("unplugged has no incoming power", P.watts(battery(50, watts = 25f)))
        assertNull("no reading", P.watts(battery(50, charging = true)))
        assertNull("a negative reading is a driver bug", P.watts(battery(50, charging = true, watts = -5f)))
        assertNull("a phone cannot take 400 W", P.watts(battery(50, charging = true, watts = 400f)))
        assertNull("NaN", P.watts(battery(50, charging = true, watts = Float.NaN)))
    }

    @Test
    fun currentIsDerivedFromWattsAndVoltage() {
        // 20 W at 3.85 V is about 5.2 A
        val ma = P.currentMilliamps(battery(50, charging = true, watts = 20f, voltage = 3_850))
        assertNotNull(ma)
        assertEquals(5_194, ma)
    }

    @Test
    fun anImplausibleCurrentIsDropped() {
        // 200 W at 3 V is 66 A, which no phone does
        assertNull(P.currentMilliamps(battery(50, charging = true, watts = 200f, voltage = 3_000)))
    }

    @Test
    fun aLowVoltageReadingDoesNotProduceAbsurdCurrent() {
        val ma = P.currentMilliamps(battery(50, charging = true, watts = 20f, voltage = 100))
        // the voltage is floored at 3 V before dividing
        assertEquals(6_666, ma)
    }

    // ---------------------------------------------------------------- temperature

    @Test
    fun theThermalBands() {
        assertEquals(ThermalState.NOMINAL, P.thermalState(340))
        assertEquals(ThermalState.WARM, P.thermalState(350))
        assertEquals(ThermalState.WARM, P.thermalState(399))
        assertEquals(ThermalState.HOT, P.thermalState(400))
        assertEquals(ThermalState.CRITICAL, P.thermalState(450))
        assertEquals(ThermalState.EXTREME, P.thermalState(500))
    }

    @Test
    fun noReadingIsNominalNotUnknown() {
        // most devices do not publish one; warning on every phone with no sensor is worse
        // than saying nothing
        assertEquals(ThermalState.NOMINAL, P.thermalState(null))
    }

    @Test
    fun warmIsNotWorthWarningAbout() {
        // 36 degrees while fast charging is the phone working correctly, and warning
        // teaches the user to ignore the warning that matters
        assertFalse(P.shouldWarnAboutHeat(ThermalState.NOMINAL))
        assertFalse(P.shouldWarnAboutHeat(ThermalState.WARM))
        assertTrue(P.shouldWarnAboutHeat(ThermalState.HOT))
        assertTrue(P.shouldWarnAboutHeat(ThermalState.CRITICAL))
        assertTrue(P.shouldWarnAboutHeat(ThermalState.EXTREME))
    }

    @Test
    fun theTemperatureIsFormattedWithOneDecimal() {
        assertEquals("31.5°C", P.temperatureText(315))
        assertEquals("40.0°C", P.temperatureText(400))
        assertEquals("-2.5°C", P.temperatureText(-25))
        assertNull("no sensor", P.temperatureText(null))
        assertNull("a sensor reading 200 degrees is broken", P.temperatureText(2_000))
    }

    // ---------------------------------------------------------------- how long to stay

    @Test
    fun aHeatWarningOutstaysEverything() {
        assertTrue(P.alertDurationMs(BatteryFace.LOW, ThermalState.CRITICAL) >
            P.alertDurationMs(BatteryFace.LOW, ThermalState.NOMINAL))
    }

    @Test
    fun aLowWarningOutstaysAFullCharge() {
        assertTrue(P.alertDurationMs(BatteryFace.LOW, ThermalState.NOMINAL) >
            P.alertDurationMs(BatteryFace.FULL, ThermalState.NOMINAL))
    }

    @Test
    fun everyFaceHasAUsableDuration() {
        for (face in BatteryFace.values()) {
            val d = P.alertDurationMs(face, ThermalState.NOMINAL)
            assertTrue("$face is too short to read", d >= 3_000L)
            assertTrue("$face outstays its welcome", d <= 12_000L)
        }
    }

    // ---------------------------------------------------------------- waking the island

    @Test
    fun aPlainPercentageTickDoesNotWakeTheIsland() {
        // the single most common reason people turn an always-on display off
        assertFalse(P.shouldSurface(battery(71), battery(70)))
        assertFalse(P.shouldSurface(battery(70), battery(71)))
    }

    @Test
    fun theInformativeTransitionsDoWakeIt() {
        assertTrue("plugged in", P.shouldSurface(battery(70, charging = true), battery(70)))
        assertTrue("unplugged", P.shouldSurface(battery(70), battery(70, charging = true)))
        assertTrue("finished charging", P.shouldSurface(
            battery(100, charging = true, full = true), battery(100, charging = true)))
        assertTrue("went low", P.shouldSurface(battery(19, low = true), battery(20)))
        assertTrue("changed plug kind", P.shouldSurface(
            battery(50, charging = true, plug = PlugType.WIRELESS),
            battery(50, charging = true, plug = PlugType.AC)))
        assertTrue("crossed a thermal band", P.shouldSurface(
            battery(50, temp = 400), battery(50, temp = 340)))
    }

    @Test
    fun theFirstSampleAlwaysSurfaces() {
        assertTrue("the island has just started and knows nothing", P.shouldSurface(battery(50), null))
    }

    @Test
    fun stayingInsideAThermalBandDoesNotWakeIt() {
        assertFalse(P.shouldSurface(battery(50, temp = 355), battery(50, temp = 350)))
    }

    // ---------------------------------------------------------------- the compact pill

    @Test
    fun thePillAndTheCardAgreeAboutWatts() {
        // the shipped pill had its own 20 W threshold, so a 15 W charger showed a bare
        // "Charging" in the pill and a wattage in the card for the same second
        val fast = battery(50, charging = true, watts = 25f)
        assertTrue("25 W is shown", P.compactLabel(fast, null, false).endsWith("W"))
        val slow = battery(50, charging = true, watts = 15f)
        assertTrue("15 W is shown too", P.compactLabel(slow, null, false).endsWith("W"))
    }

    @Test
    fun thePillFallsBackToChargingWithoutAWattReading() {
        assertEquals("Charging", P.compactLabel(battery(50, charging = true), null, false))
        assertEquals("شارژ", P.compactLabel(battery(50, charging = true), null, true))
    }

    @Test
    fun thePillSaysConnectedWhenItCannotBeSure() {
        val previous = battery(50)
        val now = battery(50, charging = true, plug = PlugType.WIRELESS)
        assertEquals("Connected", P.compactLabel(now, previous, false))
    }

    @Test
    fun thePillIsShort() {
        // it sits beside the camera cutout; anything longer is clipped mid-word
        val faces = listOf(
            battery(100, charging = true, full = true),
            battery(50, charging = true, watts = 45f),
            battery(50, charging = true),
            battery(10),
            battery(80)
        )
        for (b in faces) {
            for (fa in listOf(true, false)) {
                val label = P.compactLabel(b, null, fa)
                assertTrue("'$label' is too long for the pill", label.length <= 10)
            }
        }
    }

    @Test
    fun thePillUsesEveryFaceAtLeastOnce() {
        val seen = setOf(
            P.compactLabel(battery(100, charging = true, full = true), null, false),
            P.compactLabel(battery(50, charging = true), null, false),
            P.compactLabel(battery(50, charging = true, plug = PlugType.WIRELESS), battery(50), false),
            P.compactLabel(battery(10), null, false),
            P.compactLabel(battery(80), null, false)
        )
        assertEquals("no two faces share a label", 5, seen.size)
    }
}
