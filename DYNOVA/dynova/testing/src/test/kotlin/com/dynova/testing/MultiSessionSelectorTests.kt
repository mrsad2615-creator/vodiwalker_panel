package com.dynova.testing

import com.dynova.domain.engine.MultiSessionSelector
import com.dynova.domain.engine.MultiSessionSelector.SelectionInput
import com.dynova.domain.model.MediaSessionSummary
import com.dynova.domain.model.PlaybackStatus
import org.junit.Assert.*
import org.junit.Test

/**
 * Multi-player arbitration.
 *
 * Five rules in the class comment, five nesting levels in the code, and one test file that
 * mentions the class but does not exercise it. This is the logic that decides which of
 * three music apps the island shows, and its failure mode is not a crash — it is the
 * island flipping between Spotify and YouTube Music every two seconds while the user tries
 * to press pause.
 *
 * The rules are tested one at a time, then together, because the interesting bugs are
 * always at the boundaries between them.
 */
class MultiSessionSelectorTests {

    private val selector = MultiSessionSelector()

    private fun session(
        key: String,
        pkg: String = "com.spotify",
        status: PlaybackStatus = PlaybackStatus.PLAYING,
        lastActive: Long = 1_000L
    ) = MediaSessionSummary(
        sessionKey = key,
        packageName = pkg,
        appName = pkg.substringAfterLast('.'),
        title = null,
        artist = null,
        status = status,
        isPlaying = status == PlaybackStatus.PLAYING,
        lastActiveElapsedMs = lastActive
    )

    private fun input(
        sessions: List<MediaSessionSummary>,
        current: String? = null,
        stoppedAt: Long? = null,
        pinned: String? = null,
        pinnedAt: Long = 0L,
        preferred: String = "",
        hysteresis: Long = 5_000L,
        now: Long = 10_000L
    ) = SelectionInput(
        sessions = sessions, currentSessionKey = current,
        currentStoppedPlayingElapsedMs = stoppedAt, manualPinnedSessionKey = pinned,
        manualPinnedAtElapsedMs = pinnedAt, preferredPackage = preferred,
        hysteresisMs = hysteresis, nowElapsedMs = now
    )

    private fun select(i: SelectionInput) = selector.select(i)

    // ---------------------------------------------------------------- rule 0: nothing to show

    @Test
    fun noSessionsSelectsNothing() {
        assertNull(select(input(emptyList())).selectedSessionKey)
    }

    @Test
    fun errorSessionsAreNotViable() {
        val e = session("a", status = PlaybackStatus.ERROR)
        assertNull("a broken player is not a candidate", select(input(listOf(e))).selectedSessionKey)
    }

    @Test
    fun anEmptyResultClearsAnyManualPin() {
        // the pinned app was closed; holding the pin would leave the island showing nothing
        // forever with no way to recover
        val out = select(input(emptyList(), pinned = "gone"))
        assertNull(out.selectedSessionKey)
        assertTrue(out.clearManualPin)
    }

    // ---------------------------------------------------------------- rule 1: the manual pin

    @Test
    fun aPinnedPlayingSessionWins() {
        val sessions = listOf(
            session("a", lastActive = 9_000L),
            session("b", lastActive = 1_000L)
        )
        val out = select(input(sessions, current = "a", pinned = "b"))
        assertEquals("the user chose b", "b", out.selectedSessionKey)
        assertFalse(out.clearManualPin)
    }

    @Test
    fun aPinnedPausedSessionHoldsAgainstOtherPausedSessions() {
        val sessions = listOf(
            session("a", status = PlaybackStatus.PAUSED, lastActive = 9_000L),
            session("b", status = PlaybackStatus.PAUSED, lastActive = 1_000L)
        )
        val out = select(input(sessions, pinned = "b"))
        assertEquals("b", out.selectedSessionKey)
    }

    @Test
    fun aPinnedPausedSessionYieldsToASessionThatStartedPlayingAfterThePin() {
        // rule 2's exception: the user pinned a paused app, then hit play in another one.
        // The pin must not trap the island on the paused one.
        val sessions = listOf(
            session("pinned", status = PlaybackStatus.PAUSED, lastActive = 1_000L),
            session("new", status = PlaybackStatus.PLAYING, lastActive = 9_000L)
        )
        val out = select(input(sessions, pinned = "pinned", pinnedAt = 5_000L, now = 10_000L))
        assertEquals("new", out.selectedSessionKey)
        assertTrue("the pin is spent", out.clearManualPin)
    }

    @Test
    fun aPinnedPausedSessionHoldsAgainstASessionThatWasAlreadyPlaying() {
        // the rival was playing before the pin, so the user's choice still stands
        val sessions = listOf(
            session("pinned", status = PlaybackStatus.PAUSED, lastActive = 1_000L),
            session("older", status = PlaybackStatus.PLAYING, lastActive = 2_000L)
        )
        val out = select(input(sessions, pinned = "pinned", pinnedAt = 5_000L, now = 10_000L))
        assertEquals("pinned", out.selectedSessionKey)
        assertFalse(out.clearManualPin)
    }

    @Test
    fun aPinOnAVanishedSessionIsIgnored() {
        val sessions = listOf(session("a"))
        val out = select(input(sessions, pinned = "gone"))
        assertEquals("falls through to normal arbitration", "a", out.selectedSessionKey)
    }

    @Test
    fun anErrorSessionCannotHoldAPin() {
        val sessions = listOf(
            session("broken", status = PlaybackStatus.ERROR),
            session("ok")
        )
        val out = select(input(sessions, pinned = "broken"))
        assertEquals("ok", out.selectedSessionKey)
        assertTrue(out.clearManualPin)
    }

    // ---------------------------------------------------------------- rule 2: playing wins

    @Test
    fun aPlayingSessionBeatsAPausedOne() {
        val sessions = listOf(
            session("paused", status = PlaybackStatus.PAUSED, lastActive = 9_000L),
            session("playing", status = PlaybackStatus.PLAYING, lastActive = 1_000L)
        )
        assertEquals("playing", select(input(sessions)).selectedSessionKey)
    }

    @Test
    fun theCurrentSessionIsRetainedWhileItIsStillPlaying() {
        // this is the jitter guard: two apps playing, the island must not flip
        val sessions = listOf(
            session("a", lastActive = 1_000L),
            session("b", lastActive = 9_000L)
        )
        assertEquals("a", select(input(sessions, current = "a")).selectedSessionKey)
    }

    @Test
    fun thePreferredPlayerTakesOverWhenItIsMoreRecent() {
        // the user just opened Spotify and it is playing; the other app has been playing
        // quietly in the background, so its timestamp is older
        val sessions = listOf(
            session("a", pkg = "com.other", lastActive = 8_000L),
            session("b", pkg = "com.spotify", lastActive = 9_000L)
        )
        val out = select(input(sessions, current = "a", preferred = "com.spotify"))
        assertEquals("the preferred player wins when it is the more recent one",
            "b", out.selectedSessionKey)
    }

    @Test
    fun thePreferredPlayerDoesNotStealFromANewerNonPreferredSession() {
        // preference is a tiebreak, not a veto over what the user just started
        val sessions = listOf(
            session("current", pkg = "com.other", lastActive = 9_500L),
            session("pref", pkg = "com.spotify", lastActive = 1_000L)
        )
        val out = select(input(sessions, current = "current", preferred = "com.spotify"))
        assertEquals("current", out.selectedSessionKey)
    }

    @Test
    fun withoutACurrentTheMostRecentlyActivePlayerWins() {
        val sessions = listOf(
            session("old", lastActive = 1_000L),
            session("new", lastActive = 9_000L),
            session("mid", lastActive = 5_000L)
        )
        assertEquals("new", select(input(sessions)).selectedSessionKey)
    }

    @Test
    fun withNoCurrentThePreferredPlayerWinsEvenIfLessRecent() {
        val sessions = listOf(
            session("other", pkg = "com.other", lastActive = 9_000L),
            session("pref", pkg = "com.spotify", lastActive = 1_000L)
        )
        assertEquals("pref", select(input(sessions, preferred = "com.spotify")).selectedSessionKey)
    }

    @Test
    fun aCurrentSessionThatIsNotPlayingIsNotRetained() {
        val sessions = listOf(
            session("current", status = PlaybackStatus.PAUSED, lastActive = 1_000L),
            session("playing", status = PlaybackStatus.PLAYING, lastActive = 2_000L)
        )
        assertEquals("playing", select(input(sessions, current = "current")).selectedSessionKey)
    }

    // ---------------------------------------------------------------- rule 3: hysteresis

    @Test
    fun theCurrentSessionIsHeldDuringATransientPause() {
        // a track change or a brief buffer drop must not make the island jump apps
        val sessions = listOf(
            session("current", status = PlaybackStatus.PAUSED, lastActive = 1_000L),
            session("other", status = PlaybackStatus.PAUSED, lastActive = 9_000L)
        )
        val out = select(input(sessions, current = "current", stoppedAt = 8_000L, now = 10_000L))
        assertEquals("current", out.selectedSessionKey)
    }

    @Test
    fun afterTheWindowAPausedCurrentIsStillKeptByRuleFive() {
        // Rule 5 is explicit: "keep current if paused to avoid pointless switching". The
        // hysteresis window governs *playing* sessions, not which paused one is shown —
        // otherwise the island would jump every time two paused apps were open.
        val sessions = listOf(
            session("current", status = PlaybackStatus.PAUSED, lastActive = 1_000L),
            session("other", status = PlaybackStatus.PAUSED, lastActive = 9_000L)
        )
        val out = select(input(sessions, current = "current", stoppedAt = 1_000L,
            now = 10_000L, hysteresis = 5_000L))
        assertEquals("current", out.selectedSessionKey)
    }

    @Test
    fun aZeroWindowStillKeepsAPausedCurrentViaRuleFive() {
        // the window expiring and the paused-current rule are different rules; this pins
        // that they do not interact
        val sessions = listOf(
            session("current", status = PlaybackStatus.PAUSED, lastActive = 1_000L),
            session("other", status = PlaybackStatus.PAUSED, lastActive = 9_000L)
        )
        val out = select(input(sessions, current = "current", stoppedAt = 9_999L,
            now = 10_000L, hysteresis = 0L))
        assertEquals("current", out.selectedSessionKey)
    }

    @Test
    fun aBufferingCurrentSessionIsHeldRegardlessOfTheWindow() {
        val sessions = listOf(
            session("current", status = PlaybackStatus.BUFFERING, lastActive = 1_000L),
            session("other", status = PlaybackStatus.PAUSED, lastActive = 9_000L)
        )
        val out = select(input(sessions, current = "current", stoppedAt = 1_000L,
            now = 10_000L, hysteresis = 100L))
        assertEquals("buffering is not stopped", "current", out.selectedSessionKey)
    }

    @Test
    fun aPlayingRivalBeatsAHeldPausedSession() {
        // rule 4 says hold the current paused session — but not against something that is
        // genuinely playing right now. This is the trap in the rule's own wording.
        val sessions = listOf(
            session("current", status = PlaybackStatus.PAUSED, lastActive = 1_000L),
            session("playing", status = PlaybackStatus.PLAYING, lastActive = 2_000L)
        )
        val out = select(input(sessions, current = "current", stoppedAt = 9_000L, now = 10_000L))
        assertEquals("playing", out.selectedSessionKey)
    }

    @Test
    fun aStoppedCurrentSessionIsNotHeld() {
        val sessions = listOf(
            session("current", status = PlaybackStatus.STOPPED, lastActive = 1_000L),
            session("other", status = PlaybackStatus.PAUSED, lastActive = 9_000L)
        )
        val out = select(input(sessions, current = "current", stoppedAt = 9_500L, now = 10_000L))
        assertEquals("a stopped session is over", "other", out.selectedSessionKey)
    }

    @Test
    fun aNullStoppedAtGrantsNoHysteresis() {
        // no recorded stop means no hysteresis claim. Rule 5 still keeps a paused current,
        // which is a different rule — so the way to observe the window itself is to give
        // rule 5 something better to choose.
        val sessions = listOf(
            session("current", pkg = "com.other", status = PlaybackStatus.PAUSED, lastActive = 1_000L),
            session("other", pkg = "com.spotify", status = PlaybackStatus.PAUSED, lastActive = 9_000L)
        )
        val out = select(input(sessions, current = "current", stoppedAt = null,
            now = 10_000L, preferred = "com.spotify"))
        assertEquals("the window did not hold the session", "other", out.selectedSessionKey)
    }

    // ---------------------------------------------------------------- rule 5: the queue below

    @Test
    fun bufferingBeatsPaused() {
        val sessions = listOf(
            session("paused", status = PlaybackStatus.PAUSED, lastActive = 9_000L),
            session("buffering", status = PlaybackStatus.BUFFERING, lastActive = 1_000L)
        )
        assertEquals("buffering", select(input(sessions)).selectedSessionKey)
    }

    @Test
    fun connectingIsTreatedAsBuffering() {
        val sessions = listOf(
            session("paused", status = PlaybackStatus.PAUSED, lastActive = 9_000L),
            session("connecting", status = PlaybackStatus.CONNECTING, lastActive = 1_000L)
        )
        assertEquals("connecting", select(input(sessions)).selectedSessionKey)
    }

    @Test
    fun thePreferredPlayerWinsAmongBufferingSessions() {
        val sessions = listOf(
            session("a", pkg = "com.other", status = PlaybackStatus.BUFFERING, lastActive = 9_000L),
            session("b", pkg = "com.spotify", status = PlaybackStatus.BUFFERING, lastActive = 1_000L)
        )
        assertEquals("b", select(input(sessions, preferred = "com.spotify")).selectedSessionKey)
    }

    @Test
    fun thePreferredPlayerWinsAmongPausedSessions() {
        val sessions = listOf(
            session("a", pkg = "com.other", status = PlaybackStatus.PAUSED, lastActive = 9_000L),
            session("b", pkg = "com.spotify", status = PlaybackStatus.PAUSED, lastActive = 1_000L)
        )
        assertEquals("b", select(input(sessions, preferred = "com.spotify")).selectedSessionKey)
    }

    @Test
    fun aPausedCurrentIsKeptOverAnotherPausedSession() {
        val sessions = listOf(
            session("current", status = PlaybackStatus.PAUSED, lastActive = 1_000L),
            session("newer", status = PlaybackStatus.PAUSED, lastActive = 9_000L)
        )
        assertEquals("current", select(input(sessions, current = "current")).selectedSessionKey)
    }

    @Test
    fun amongPausedSessionsTheMostRecentWinsWithoutACurrent() {
        val sessions = listOf(
            session("old", status = PlaybackStatus.PAUSED, lastActive = 1_000L),
            session("new", status = PlaybackStatus.PAUSED, lastActive = 9_000L)
        )
        assertEquals("new", select(input(sessions)).selectedSessionKey)
    }

    @Test
    fun idleSessionsSelectNothing() {
        // IDLE, STOPPED and ERROR are not worth a whole island
        val sessions = listOf(
            session("idle", status = PlaybackStatus.IDLE),
            session("stopped", status = PlaybackStatus.STOPPED)
        )
        assertNull(select(input(sessions)).selectedSessionKey)
    }

    // ---------------------------------------------------------------- the boundaries

    @Test
    fun aRivalPlayingAfterThePinExactlyAtThePinInstantDoesNotBreakIt() {
        // the comparison is strict `>`; a rival that was already playing at the moment of
        // the pin is not "newer"
        val sessions = listOf(
            session("pinned", status = PlaybackStatus.PAUSED),
            session("rival", status = PlaybackStatus.PLAYING, lastActive = 5_000L)
        )
        val out = select(input(sessions, pinned = "pinned", pinnedAt = 5_000L, now = 10_000L))
        assertEquals("pinned", out.selectedSessionKey)
        assertFalse(out.clearManualPin)
    }

    @Test
    fun aRivalPlayingOneMillisecondAfterThePinBreaksIt() {
        val sessions = listOf(
            session("pinned", status = PlaybackStatus.PAUSED),
            session("rival", status = PlaybackStatus.PLAYING, lastActive = 5_001L)
        )
        val out = select(input(sessions, pinned = "pinned", pinnedAt = 5_000L, now = 10_000L))
        assertEquals("rival", out.selectedSessionKey)
        assertTrue(out.clearManualPin)
    }

    @Test
    fun aHysteresisWindowIsInclusiveAtBothEnds() {
        val sessions = listOf(session("other", status = PlaybackStatus.PAUSED, lastActive = 9_000L))
        for (stoppedAt in listOf(5_000L, 10_000L)) {
            val current = session("current", status = PlaybackStatus.PAUSED)
            val out = select(input(sessions + current, current = "current",
                stoppedAt = stoppedAt, now = 10_000L, hysteresis = 5_000L))
            assertEquals("held at $stoppedAt", "current", out.selectedSessionKey)
        }
    }

    @Test
    fun aFutureStoppedTimestampDoesNotHoldTheSession() {
        // a stop time after now is nonsense. It must not be read as a negative elapsed
        // time, and it must not grant hysteresis either — but rule 5 still keeps the
        // paused current, so what this test pins is that the *window* did not fire: a
        // preferred player, which rule 5 checks first, still wins.
        val sessions = listOf(
            session("current", pkg = "com.other", status = PlaybackStatus.PAUSED),
            session("other", pkg = "com.spotify", status = PlaybackStatus.PAUSED, lastActive = 9_000L)
        )
        val out = select(input(sessions, current = "current", stoppedAt = 99_000L,
            now = 10_000L, preferred = "com.spotify"))
        assertEquals("other", out.selectedSessionKey)
    }

    @Test
    fun selectionIsDeterministic() {
        // called on every media callback; ties must not flip between two calls
        val sessions = listOf(
            session("a", lastActive = 5_000L),
            session("b", lastActive = 5_000L)
        )
        val first = select(input(sessions)).selectedSessionKey
        repeat(20) { assertEquals(first, select(input(sessions)).selectedSessionKey) }
    }

    @Test
    fun aPlayingSessionHiddenBehindAnErrorSessionIsStillFound() {
        val sessions = listOf(
            session("broken", status = PlaybackStatus.ERROR),
            session("playing", status = PlaybackStatus.PLAYING)
        )
        assertEquals("playing", select(input(sessions)).selectedSessionKey)
    }

    // ---------------------------------------------------------------- the scenarios

    @Test
    fun twoAppsPauseAndResumeInTurnWithoutTheIslandFlapping() {
        // the user pauses Spotify, starts YouTube. The island should follow the active one.
        val spotify = session("s", pkg = "com.spotify", status = PlaybackStatus.PLAYING)
        val yt = session("y", pkg = "com.youtube", status = PlaybackStatus.PAUSED)

        var out = select(input(listOf(spotify, yt), current = "s"))
        assertEquals("s", out.selectedSessionKey)

        // user pauses spotify and plays youtube
        val spotifyPaused = spotify.copy(status = PlaybackStatus.PAUSED)
        val ytPlaying = yt.copy(status = PlaybackStatus.PLAYING, lastActiveElapsedMs = 9_000L)
        out = select(input(listOf(spotifyPaused, ytPlaying), current = "s",
            stoppedAt = 9_000L, now = 10_000L))
        assertEquals("the playing one wins immediately", "y", out.selectedSessionKey)
    }

    @Test
    fun closingThePrimaryAppFallsBackSmoothly() {
        val spotify = session("s", status = PlaybackStatus.PLAYING)
        val yt = session("y", pkg = "com.youtube", status = PlaybackStatus.PAUSED, lastActive = 2_000L)
        // spotify's session is destroyed
        val out = select(input(listOf(yt), current = "s", stoppedAt = 9_000L, now = 10_000L))
        assertEquals("no hysteresis can resurrect a gone session", "y", out.selectedSessionKey)
    }

    @Test
    fun theRuleOrderIsPinned() {
        // one session of every kind, all at once; the result must be the playing one
        val sessions = listOf(
            session("err", status = PlaybackStatus.ERROR),
            session("idle", status = PlaybackStatus.IDLE),
            session("paused", status = PlaybackStatus.PAUSED),
            session("buffering", status = PlaybackStatus.BUFFERING),
            session("playing", status = PlaybackStatus.PLAYING)
        )
        assertEquals("playing", select(input(sessions)).selectedSessionKey)
    }

    // ---------------------------------------------------------------- status versus isPlaying

    @Test
    fun thePinHonoursIsPlayingWhileTheRestHonoursStatus() {
        // The selector reads `pinned.isPlaying` in rule 1 and `status == PLAYING`
        // everywhere else. The two fields are supposed to agree, and when they do not —
        // a session whose status is BUFFERING but whose isPlaying flag is still set — the
        // pin path and the fallback path disagree about the same session. Pinned and
        // consistent, either answer is defensible; the point of this test is that the
        // coupling is written down rather than discovered.
        val pinned = session("pinned", status = PlaybackStatus.BUFFERING).copy(isPlaying = true)
        val other = session("other", status = PlaybackStatus.PLAYING, lastActive = 9_000L)
        val out = select(input(listOf(pinned, other), pinned = "pinned", pinnedAt = 9_000L))
        assertEquals("isPlaying says the pinned session is playing", "pinned", out.selectedSessionKey)
    }

    @Test
    fun aPinnedSessionWithIsPlayingFalseIsNotTreatedAsPlaying() {
        val pinned = session("pinned", status = PlaybackStatus.PAUSED).copy(isPlaying = false)
        val rival = session("rival", status = PlaybackStatus.PLAYING, lastActive = 9_000L)
        val out = select(input(listOf(pinned, rival), pinned = "pinned", pinnedAt = 1_000L))
        assertEquals("rival", out.selectedSessionKey)
        assertTrue(out.clearManualPin)
    }
}
