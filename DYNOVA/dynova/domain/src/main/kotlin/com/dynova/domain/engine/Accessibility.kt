package com.dynova.domain.engine

import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Accessibility as behaviour, not as a settings screen.
 *
 * The app has a `reducedMotion` field, a `hapticsEnabled` field, and a font-scale slider.
 * Until this wave, `reducedMotion` reached nothing at all; the font scale multiplies a
 * number and the layout then clips. That is the shape of most accessibility work that is
 * done late: the settings exist and the interface does not respond to them.
 *
 * Three things here that are not settings at all, and matter more than the settings do:
 *
 *  * **Text scale changes layout, not only type size.** At 200 % a capsule that was sized
 *    for `88:88` no longer fits its own contents. Sizing has to be a function of the scale
 *    rather than a constant with text drawn into it.
 *  * **Contrast requirements rise with scale.** Text at 200 % is larger and therefore easier
 *    to read per glyph, but it is also being read by someone who enlarged it because they
 *    could not read it — so the requirement does not relax.
 *  * **Announcements have an order.** A screen reader reads what changed; if the island
 *    updates a countdown and a battery label in the same frame, announcing both is noise,
 *    and announcing the wrong one first is worse.
 */
object Accessibility {

    // ---- text scale --------------------------------------------------------------------

    /** The scale range the platform allows. */
    const val MIN_SCALE = 0.85f
    const val MAX_SCALE = 2.0f

    /**
     * The scale the interface should actually apply.
     *
     * Clamped to the platform range, because a scale outside it produces layouts nobody
     * designed for and a negative one is nonsense.
     */
    fun clampScale(scale: Float): Float = scale.coerceIn(MIN_SCALE, MAX_SCALE)

    /**
     * Whether a layout needs its large-text variant at this scale.
     *
     * The breakpoint is not a round number: 1.3 is where a single-line label starts
     * wrapping on a 360 dp phone at the body size the design uses, which is the moment a
     * layout actually breaks rather than merely growing.
     */
    const val LARGE_TEXT_BREAKPOINT = 1.3f

    fun isLargeText(scale: Float): Boolean = clampScale(scale) >= LARGE_TEXT_BREAKPOINT

    /**
     * The height a capsule needs at a given text scale.
     *
     * The bug this prevents: a capsule sized for 44 dp with text drawn into it. At 200 %
     * the text is 30 dp and no longer fits, so it either clips or overflows. Sizing is a
     * function of the text it holds.
     */
    fun capsuleHeightFor(baseHeightDp: Float, lineHeightSp: Float, scale: Float, paddingDp: Float = 10f): Float {
        val textHeight = lineHeightSp * clampScale(scale)
        return max(baseHeightDp, textHeight + paddingDp * 2f)
    }

    /**
     * The width a clock needs at a scale, which decides whether the capsule must widen.
     */
    fun capsuleWidthFor(baseWidthDp: Float, clockWidthAtBaseDp: Float, scale: Float, paddingDp: Float = 16f): Float {
        val textWidth = clockWidthAtBaseDp * clampScale(scale)
        return max(baseWidthDp, textWidth + paddingDp * 2f)
    }

    /**
     * Whether a row of items should stack vertically at this scale.
     *
     * A horizontal row of a label and a value fits at 100 % and stops fitting at about
     * 160 %; stacking is better than shrinking, because shrinking defeats the point of
     * having enlarged the text.
     */
    fun shouldStackRow(totalContentWidthDp: Float, availableDp: Float, scale: Float): Boolean =
        totalContentWidthDp * clampScale(scale) > availableDp

    /**
     * The number of lines a label should be allowed at a scale.
     *
     * Single-line labels must be allowed to wrap when enlarged rather than being ellipsised
     * — truncating the text someone enlarged in order to read is the worst possible
     * response to them enlarging it.
     */
    fun maxLinesFor(baseMaxLines: Int, scale: Float): Int {
        if (!isLargeText(scale)) return baseMaxLines
        return if (baseMaxLines == 1) 3 else baseMaxLines + 2
    }

    // ---- contrast ----------------------------------------------------------------------

    /**
     * The contrast a piece of text requires, given its size and whether it is bold.
     *
     * WCAG's rule, with the thresholds taken from [ContrastAudit] rather than restated, so
     * there is one place that decides what AA means.
     */
    fun requiredContrast(sizeSp: Float, bold: Boolean = false): Double {
        val large = sizeSp >= 18f || (bold && sizeSp >= 14f)
        return if (large) ContrastAudit.AA_LARGE else ContrastAudit.AA_NORMAL
    }

    /**
     * Whether text meets its requirement against a background.
     */
    fun meetsContrast(foreground: Int, background: Int, sizeSp: Float, bold: Boolean = false): Boolean =
        ContrastAudit.ratio(foreground, background) >= requiredContrast(sizeSp, bold)

    /**
     * The extra contrast demanded for text drawn over a translucent surface.
     *
     * A glass pane's effective colour depends on what is behind it, so text on glass has to
     * clear its ratio against the *worst* case rather than the intended one. This returns
     * the margin that makes the worst case safe.
     */
    fun glassContrastMargin(): Double = 1.35

    /**
     * Whether text on a glass pane is safe, given the range of backdrops it may sit over.
     */
    fun meetsContrastOnGlass(foreground: Int, paneColours: List<Int>, sizeSp: Float, bold: Boolean = false): Boolean {
        val needed = requiredContrast(sizeSp, bold) * glassContrastMargin()
        return paneColours.all { ContrastAudit.ratio(foreground, it) >= needed }
    }

    // ---- motion ------------------------------------------------------------------------

    /**
     * The curve to use when motion must be reduced.
     *
     * A smoothstep, whose derivative is zero at both ends. Not a shortened animation: the
     * motion still completes, it just has no perceptible start or stop, which is the part
     * that triggers vestibular symptoms.
     */
    fun reducedCurve(): (Float) -> Float = Easing::smoothstep

    /**
     * The scale a reduced-motion interface should cap its translate distances at.
     *
     * Motion is not removed — content still has to arrive — but a 400 dp slide becomes a
     * 30 dp nudge, which carries the same information without the travel.
     */
    const val REDUCED_TRAVEL_FRACTION = 0.08f

    fun reducedTravel(distanceDp: Float): Float = distanceDp * REDUCED_TRAVEL_FRACTION

    /**
     * Whether a decorative animation should run at all.
     *
     * Decoration is the first thing to go: a sweep, a breathe, a drifting highlight carries
     * no information, so removing it costs nothing and removing an arrival costs the user
     * an explanation of what happened.
     */
    fun allowsDecorativeMotion(reducedMotion: Boolean, batterySaver: Boolean): Boolean =
        !reducedMotion && !batterySaver

    // ---- announcements -----------------------------------------------------------------

    /**
     * How urgent an announcement is.
     *
     * Three levels because that is all a screen reader honours in practice; a fourth is a
     * level nobody tests.
     */
    enum class Urgency {
        /** Read at the next natural pause. */
        POLITE,

        /** Interrupts. Reserved for a countdown reaching zero and an error. */
        ASSERTIVE,

        /** Not announced at all: the change is visual but carries no new information. */
        NONE
    }

    /** One thing to announce. */
    data class Announcement(
        val text: String,
        val urgency: Urgency = Urgency.POLITE,
        /** A stable key, so the same announcement repeated is not re-read. */
        val key: String = text
    ) {
        init {
            require(text.isNotBlank()) { "an announcement needs text" }
        }
    }

    /**
     * Deduplicates and orders a frame's announcements.
     *
     * The rule a screen reader user actually experiences: if the island updates its
     * countdown every second, announcing every update is unusable. Only a change worth
     * saying is worth saying, and an assertive announcement must go before a polite one or
     * it arrives after the thing it was urgent about.
     */
    fun orderAnnouncements(
        announcements: List<Announcement>,
        alreadySaid: Set<String> = emptySet()
    ): List<Announcement> {
        val fresh = announcements
            .filter { it.urgency != Urgency.NONE }
            .filter { it.key !in alreadySaid }
            .distinctBy { it.key }
        return fresh.sortedWith(compareBy { if (it.urgency == Urgency.ASSERTIVE) 0 else 1 })
    }

    /**
     * Whether a countdown's ticking should be announced.
     *
     * Only at coarse intervals. A timer that announces every second is a timer nobody can
     * use; announcing the last ten seconds and then completion is the convention.
     */
    fun shouldAnnounceCountdown(remainingSeconds: Int): Boolean =
        remainingSeconds == 0 || (remainingSeconds <= 10 && remainingSeconds > 0)

    /**
     * The text a countdown should announce at a given remaining time.
     */
    fun countdownAnnouncement(remainingSeconds: Int, language: Language = Language.ENGLISH): String = when {
        remainingSeconds <= 0 -> when (language) {
            Language.ENGLISH -> "Timer finished"
            Language.PERSIAN -> "زمان‌سنج تمام شد"
        }
        remainingSeconds <= 10 -> when (language) {
            Language.ENGLISH -> "$remainingSeconds seconds left"
            Language.PERSIAN -> "$remainingSeconds ثانیه مانده"
        }
        else -> when (language) {
            Language.ENGLISH -> "Timer running"
            Language.PERSIAN -> "زمان‌سنج در حال اجراست"
        }
    }

    /** The languages the interface speaks. */
    enum class Language { ENGLISH, PERSIAN }

    // ---- focus and targets -------------------------------------------------------------

    /**
     * The minimum size a target may be, which is the platform's rather than a design choice.
     */
    const val MIN_TARGET_DP = 48

    /**
     * The minimum *gap* between two adjacent targets.
     *
     * Not a WCAG requirement, but the practical one: two 48 dp targets touching each other
     * produce mis-taps, and the fix is 8 dp of separation rather than a larger target.
     */
    const val MIN_TARGET_GAP_DP = 8

    /** True when a set of targets is safely separated. */
    fun targetsAreSeparated(gapDp: Float): Boolean = gapDp >= MIN_TARGET_GAP_DP

    /**
     * The size a target should be after enlarging its hit area, which is the fix for a
     * small visual control.
     */
    fun effectiveTargetSize(visualSizeDp: Float, hitSlopDp: Float = 0f): Float =
        max(MIN_TARGET_DP.toFloat(), visualSizeDp + hitSlopDp * 2f)

    /**
     * The reachable area of a screen for one-handed use.
     *
     * A phone held in one hand can reach the bottom two thirds comfortably; the top third
     * needs a grip change. Anything destructive or frequent belongs below that line.
     */
    fun isWithinComfortReachable(yFromTopDp: Float, screenHeightDp: Float, fraction: Float = 0.62f): Boolean =
        screenHeightDp > 0f && yFromTopDp >= screenHeightDp * (1f - fraction)

    // ---- the settings object -----------------------------------------------------------

    /**
     * The accessibility settings the interface responds to, as one value.
     *
     * A single object rather than five booleans threaded through five composables, because
     * the failure mode of five parameters is that three of them are never read — which is
     * exactly what happened to `reducedMotion`.
     */
    data class Settings(
        val textScale: Float = 1f,
        val reducedMotion: Boolean = false,
        val hapticsEnabled: Boolean = true,
        val reduceHaptics: Boolean = false,
        val highContrast: Boolean = false
    ) {
        /** The clamped scale. */
        val scale: Float get() = clampScale(textScale)

        /** Whether the large-text layout is needed. */
        val largeText: Boolean get() = isLargeText(textScale)

        /** Whether decorative animation may run. */
        val decorativeMotionAllowed: Boolean get() = allowsDecorativeMotion(reducedMotion, batterySaver = false)

        /**
         * The contrast a text style requires, raised when high contrast is on.
         *
         * High contrast means AAA rather than AA, and it is a real setting rather than a
         * cosmetic one: for some readers AA is not readable at any size.
         */
        fun requiredContrast(sizeSp: Float, bold: Boolean = false): Double {
            // Qualified on purpose. Written unqualified this resolved to *this* function and
            // overflowed the stack on every call — the settings were read by nothing, so the
            // crash never happened until a test read them.
            val base = Accessibility.requiredContrast(sizeSp, bold)
            return if (highContrast) max(base, ContrastAudit.AAA_NORMAL) else base
        }

        /** The haptic strength scale this settings object implies. */
        fun hapticScale(): Float = when {
            !hapticsEnabled -> 0f
            reduceHaptics -> 0.6f
            else -> 1f
        }
    }

    /**
     * Scales a spacing value for text scale, but sub-linearly.
     *
     * Padding should grow with text, but not by the full factor: at 200 % text a container
     * that doubled its padding too would fit nothing. The square root is the compromise —
     * 1.41 at double scale.
     */
    fun scaleSpacing(baseDp: Float, scale: Float): Float {
        val k = clampScale(scale)
        return baseDp * (1f + (k - 1f) * 0.41f)
    }

    /** The rounded spacing a layout should use at a scale. */
    fun scaledSpacingWholeDp(baseDp: Float, scale: Float): Int =
        scaleSpacing(baseDp, scale).roundToInt()

    /**
     * Whether a piece of content's description is adequate.
     *
     * A cheap check with real value: an icon button whose description is a file name, an
     * empty string, or the word "icon" is unlabelled for anyone using a screen reader.
     */
    fun isAdequateDescription(description: String?): Boolean {
        if (description == null) return false
        val trimmed = description.trim()
        if (trimmed.length < 2) return false
        val lower = trimmed.lowercase()
        return lower != "icon" && lower != "button" && lower != "image" && !lower.endsWith(".png") && !lower.endsWith(".svg")
    }

    /**
     * The description an icon button should carry when its label is not visible.
     */
    fun iconButtonDescription(label: String, state: String? = null): String =
        if (state == null) label else "$label, $state"

    /**
     * Whether a language's text direction is right to left, which decides more than the
     * text order: icons mirror, padding swaps, and an arrow that pointed right must point
     * left.
     */
    fun isRightToLeft(language: Language): Boolean = language == Language.PERSIAN

    /**
     * Whether an icon should be mirrored for a language.
     *
     * Only directional icons mirror. A clock does not; an arrow does; a play button does
     * not, because time does not run backwards in a right-to-left language.
     */
    fun shouldMirrorIcon(isDirectional: Boolean, language: Language): Boolean =
        isDirectional && isRightToLeft(language)
}
