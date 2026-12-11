package com.dynova.testing

import com.dynova.domain.engine.IslandTimingPolicy
import com.dynova.domain.model.CallStatus
import com.dynova.domain.model.IslandActivity
import com.dynova.domain.model.IslandDisplayState
import com.dynova.domain.model.IslandPresentation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The two timing decisions the island makes about itself.
 *
 * Both used to be inline inside `IslandCoordinator`, which owns coroutine scopes,
 * repositories and Android haptics — so neither could be exercised. They are now a pure
 * policy object, and these tests pin the behaviour that the coordinator's comments claim.
 */
class IslandTimingPolicyTests {

    private fun call(status: CallStatus) = IslandActivity.Call(
        callKey = "k",
        packageName = "com.android.dialer",
        appName = "Phone",
        callerLabel = "Unknown",
        callStatus = status,
        callStartElapsedMs = 0L,
        isPrivateRedacted = false,
        canOpenCall = true,
        canAnswer = status == CallStatus.INCOMING,
        canEnd = true
    )

    private fun open(
        state: IslandDisplayState = IslandDisplayState.EXPANDED,
        activity: IslandActivity? = null,
        test: Boolean = false
    ) = IslandPresentation(displayState = state, primaryActivity = activity, isTestModeActive = test)

    // ---------------------------------------------------------------- auto-collapse

    @Test
    fun aClosedIslandHasNothingToCollapse() {
        assertNull(
            "COMPACT has nothing to tuck away",
            IslandTimingPolicy.autoCollapseDelayMs(open(IslandDisplayState.COMPACT), 8)
        )
        assertNull(
            "HIDDEN has nothing to tuck away",
            IslandTimingPolicy.autoCollapseDelayMs(open(IslandDisplayState.HIDDEN), 8)
        )
    }

    @Test
    fun anOpenIslandCollapsesAfterTheConfiguredSeconds() {
        val ms = IslandTimingPolicy.autoCollapseDelayMs(open(), 8)
        assertEquals("8s configured means an 8000ms timer", 8_000L, ms)
    }

    @Test
    fun interactiveCountsAsOpen() {
        val ms = IslandTimingPolicy.autoCollapseDelayMs(open(IslandDisplayState.INTERACTIVE), 5)
        assertEquals("INTERACTIVE is an open state too", 5_000L, ms)
    }

    @Test
    fun zeroOrNegativeDisablesAutoCollapse() {
        assertNull("0 means off", IslandTimingPolicy.autoCollapseDelayMs(open(), 0))
        assertNull("negative means off", IslandTimingPolicy.autoCollapseDelayMs(open(), -3))
    }

    /** Each guard is a real bug that happened: the card closing under the user's hands. */
    @Test
    fun everyGuardSuppressesTheTimer() {
        val guards = listOf(
            "a half-typed reply" to IslandTimingPolicy.AutoCollapseGuard(replyComposerOpen = true),
            "a finger on a slider" to IslandTimingPolicy.AutoCollapseGuard(userInteractingWithControl = true),
            "cinema mode" to IslandTimingPolicy.AutoCollapseGuard(cinemaRunning = true),
            "the demo lab" to IslandTimingPolicy.AutoCollapseGuard(isTestModeActive = true),
            "a ringing phone" to IslandTimingPolicy.AutoCollapseGuard(incomingCall = true)
        )
        for ((what, guard) in guards) {
            assertNull(
                "$what must keep the card open",
                IslandTimingPolicy.autoCollapseDelayMs(open(), 8, guard)
            )
        }
    }

    @Test
    fun aRingingCallInThePresentationIsEnoughWithoutTheGuard() {
        // defence in depth: a caller that forgets the flag still cannot collapse a ringing phone
        val call = call(CallStatus.INCOMING)
        assertNull(
            "an INCOMING call in the activity must hold the card open on its own",
            IslandTimingPolicy.autoCollapseDelayMs(open(activity = call), 8)
        )
    }

    @Test
    fun anAnsweredCallDoesNotHoldTheCardOpen() {
        val call = call(CallStatus.ACTIVE)
        assertEquals(
            "an ongoing call may collapse to its compact chronometer",
            8_000L,
            IslandTimingPolicy.autoCollapseDelayMs(open(activity = call), 8)
        )
    }

    @Test
    fun testModeInThePresentationAlsoSuppresses() {
        assertNull(
            "the demo lab holds the card open even if the guard was not passed",
            IslandTimingPolicy.autoCollapseDelayMs(open(test = true), 8)
        )
    }

    // ---------------------------------------------------------------- re-check on fire

    @Test
    fun anInterruptionDuringTheWaitCancelsTheCollapse() {
        assertFalse(
            "a reply box that opened during the wait must cancel the collapse",
            IslandTimingPolicy.shouldStillCollapse(
                IslandTimingPolicy.AutoCollapseGuard(replyComposerOpen = true)
            )
        )
        assertFalse(
            IslandTimingPolicy.shouldStillCollapse(
                IslandTimingPolicy.AutoCollapseGuard(userInteractingWithControl = true)
            )
        )
        assertFalse(
            IslandTimingPolicy.shouldStillCollapse(
                IslandTimingPolicy.AutoCollapseGuard(cinemaRunning = true)
            )
        )
        assertFalse(
            IslandTimingPolicy.shouldStillCollapse(
                IslandTimingPolicy.AutoCollapseGuard(incomingCall = true)
            )
        )
    }

    @Test
    fun anUninterruptedWaitCollapses() {
        assertTrue(
            "nothing happened, so the card should tuck away",
            IslandTimingPolicy.shouldStillCollapse(IslandTimingPolicy.AutoCollapseGuard())
        )
    }

    // ---------------------------------------------------------------- expiry wake

    @Test
    fun noExpiryMeansNoWake() {
        assertNull("null expiry", IslandTimingPolicy.expiryWaitMs(null, 1_000))
        assertNull("zero expiry", IslandTimingPolicy.expiryWaitMs(0, 1_000))
        assertNull("negative expiry", IslandTimingPolicy.expiryWaitMs(-5, 1_000))
        assertNull(
            "Long.MAX_VALUE is the engine's 'never' sentinel",
            IslandTimingPolicy.expiryWaitMs(Long.MAX_VALUE, 1_000)
        )
    }

    @Test
    fun theWakeLandsSlightlyAfterTheExpiry() {
        // 30ms of slack so a wake scheduled for the exact millisecond does not fire early
        // and read the activity as still live
        assertEquals(1_030L, IslandTimingPolicy.expiryWaitMs(2_000, 1_000))
    }

    @Test
    fun aStaleExpiryStillWaitsTheFloorInsteadOfSpinning() {
        assertEquals(
            "an expiry already in the past must not produce a zero-delay wake",
            IslandTimingPolicy.MIN_EXPIRY_WAIT_MS,
            IslandTimingPolicy.expiryWaitMs(500, 9_999)
        )
        assertEquals(
            "nor may an expiry one tick away",
            IslandTimingPolicy.MIN_EXPIRY_WAIT_MS,
            IslandTimingPolicy.expiryWaitMs(1_001, 1_000)
        )
    }

    @Test
    fun aPositiveExpiryInThePastIsDistinguishedFromNone() {
        // nextExpiry = 0 or negative means "nothing scheduled" and yields null; a positive
        // expiry that has already passed is a different situation — the caller is late — and
        // still gets a bounded wake rather than a null it would have to special-case.
        assertNull("a non-positive expiry is no schedule at all", IslandTimingPolicy.expiryWaitMs(0, 1_000))
        assertEquals(
            "a positive expiry that has passed still schedules, at the floor",
            IslandTimingPolicy.MIN_EXPIRY_WAIT_MS,
            IslandTimingPolicy.expiryWaitMs(500, 5_000)
        )
    }

    @Test
    fun theSlackOnlyEverExtends() {
        // +30 is added before the floor is applied, so the result is never earlier than the
        // requested wait and never sooner than the floor
        val deltas = listOf(0L, 1L, 29L, 30L, 31L, 1_000L)
        for (delta in deltas) {
            val got = IslandTimingPolicy.expiryWaitMs(1_000 + delta, 1_000)
            assertNotNull("delta=$delta should schedule", got)
            assertTrue("delta=$delta produced $got, below the floor", got!! >= IslandTimingPolicy.MIN_EXPIRY_WAIT_MS)
            assertTrue("delta=$delta must wake no earlier than requested", got >= delta)
        }
    }

    @Test
    fun constantsAreTheDocumentedOnes() {
        assertEquals("slack is 30ms as documented in the coordinator comment", 30L, IslandTimingPolicy.EXPIRY_SLACK_MS)
        assertEquals("floor is 35ms", 35L, IslandTimingPolicy.MIN_EXPIRY_WAIT_MS)
    }
}
