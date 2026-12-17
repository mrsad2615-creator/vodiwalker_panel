package com.hadaf.core.designsystem.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The numbers that make a layout feel made rather than assembled.
 *
 * A design system usually leaks its rhythm: one screen invents 6 dp, another 7 dp, a third 10 dp, and
 * the result reads as "slightly wrong" without anyone being able to say why. These tokens exist so
 * that the answer to "how much space?" is always one of nine values, and the answer to "how long?"
 * is always one of five.
 *
 * The spacing scale is a 4 dp rhythm with two larger steps, because Persian glyphs have taller
 * ascenders and deeper descenders than Latin and need a little more air at the same optical size:
 * 4 / 8 / 12 / 16 / 24 / 32 / 48 / 64.
 *
 * The motion scale is not decoration. A measurement screen must not animate while a stimulus is on
 * screen; a path screen may animate because nothing is being timed. `MotionScale.measurement` is
 * therefore zero on purpose, and every animated component in this package reads it.
 *
 * Sources
 * - WCAG 2.2 SC 1.4.11 / 2.5.8 for the minimum target size and non-text contrast used below.
 * - Material motion guidance for the duration bands, with the timed-task exception stated here.
 */
object NexusSpacing {
    val hairline: Dp = 1.dp
    val xxs: Dp = 4.dp
    val xs: Dp = 8.dp
    val sm: Dp = 12.dp
    val md: Dp = 16.dp
    val lg: Dp = 24.dp
    val xl: Dp = 32.dp
    val xxl: Dp = 48.dp
    val giant: Dp = 64.dp

    /** Horizontal page gutter: wider on the reading screens, tighter inside laboratory cards. */
    val pageGutter: Dp = 20.dp
    val cardPadding: Dp = 16.dp
    val cardPaddingTight: Dp = 12.dp

    /** Vertical rhythm between blocks inside one card. */
    val blockGap: Dp = 14.dp

    /** The hit target floor. Below this, a finger becomes a coin toss. */
    val minTouchTarget: Dp = 48.dp

    /** Reading measure: 66–72 characters is the comfortable line length for continuous prose. */
    val readingMeasure: Dp = 560.dp
}

object NexusRadius {
    val xs: Dp = 6.dp
    val sm: Dp = 10.dp
    val md: Dp = 14.dp
    val lg: Dp = 20.dp
    val xl: Dp = 28.dp
    val pill: Dp = 999.dp

    /** Feature cards use a softer radius than controls, so hierarchy survives a flat theme. */
    val card: Dp = 22.dp
    val control: Dp = 12.dp
}

object NexusElevation {
    /** Shadow spread in dp; kept small and consistent — depth is stated, never smeared. */
    val flat: Dp = 0.dp
    val raised: Dp = 2.dp
    val floating: Dp = 6.dp
    val overlay: Dp = 14.dp

    /** Opacity of the drop shadow, separate from the token above so dark mode can soften it. */
    const val shadowAlpha: Float = 0.18f
    const val shadowAlphaDark: Float = 0.38f
}

/**
 * Durations in milliseconds. `measurement` is zero: during a timed trial the interface is forbidden
 * to move, because a moving pixel is a distractor with a measurable cost.
 */
object NexusMotion {
    const val instant = 0
    const val feedback = 90
    const val small = 160
    const val medium = 260
    const val large = 420
    const val celebration = 900
    const val measurement = 0

    /** Standard easing for entering elements: quick out, settled in. */
    val enter: Easing = LinearOutSlowInEasing

    /** Standard easing for exiting elements: no bounce, no hesitation. */
    val exit: Easing = FastOutSlowInEasing

    /** Emphasis curve for a single, deliberate movement — the stage ring, a gate opening. */
    val emphasis: Easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

    /** Overshoot, used once per session at most; repeated overshoot reads as nervousness. */
    val settle: Easing = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)

    /** Spring for a card that follows a finger. */
    fun followSpring() = spring<Float>(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)

    /** Spring for a value that must not wobble: scores, bars, counters. */
    fun steadySpring() = spring<Float>(dampingRatio = 1f, stiffness = Spring.StiffnessLow)
}

/**
 * The three density modes. They change spacing and type scale together, because changing one alone
 * produces a layout that is cramped in one axis and loose in the other.
 */
enum class NexusDensity(val labelFa: String, val labelEn: String, val spacingFactor: Float, val typeFactor: Float) {
    COMFORTABLE("راحت", "Comfortable", 1.15f, 1.05f),
    STANDARD("متعادل", "Standard", 1.00f, 1.00f),
    COMPACT("فشرده", "Compact", 0.82f, 0.94f);

    fun scale(base: Dp): Dp = (base.value * spacingFactor).dp
    fun scaleType(base: Int): Int = (base * typeFactor).toInt()
}

/**
 * Contrast and legibility checks that a designer cannot eyeball.
 *
 * Both are used by the design tests and by the accessibility audit screen: a token pair that fails
 * the 4.5:1 body-text ratio is a bug, not a taste decision.
 */
object NexusContrast {

    /** Relative luminance per WCAG 2.x. */
    fun luminance(r: Int, g: Int, b: Int): Double {
        fun channel(value: Int): Double {
            val c = value / 255.0
            return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * channel(r) + 0.7152 * channel(g) + 0.0722 * channel(b)
    }

    fun ratio(first: Triple<Int, Int, Int>, second: Triple<Int, Int, Int>): Double {
        val a = luminance(first.first, first.second, first.third)
        val b = luminance(second.first, second.second, second.third)
        val lighter = maxOf(a, b)
        val darker = minOf(a, b)
        return (lighter + 0.05) / (darker + 0.05)
    }

    fun passesBodyText(ratio: Double): Boolean = ratio >= 4.5
    fun passesLargeText(ratio: Double): Boolean = ratio >= 3.0
    fun passesNonText(ratio: Double): Boolean = ratio >= 3.0
}

/**
 * Type sizes in sp, stated once. Persian text sets larger at the same nominal size because its
 * letterforms are shorter and its diacritic space taller; the reading sizes below reflect that.
 */
object NexusTypeScale {
    const val displayHero = 44
    const val editorialDisplay = 32
    const val titleLarge = 24
    const val titleMedium = 19
    const val bodyPrimary = 16
    const val bodyReading = 18
    const val captionLabel = 13
    const val technicalMetadata = 11

    /** Line-height multipliers: prose breathes at 1.75, labels do not. */
    const val readingLineHeight = 1.75f
    const val bodyLineHeight = 1.55f
    const val labelLineHeight = 1.25f

    fun sizeSp(base: Int, density: NexusDensity): Int = density.scaleType(base).coerceAtLeast(10)
}

/** Opacity states for interactive elements — one value per state, no invented in-between. */
object NexusOpacity {
    const val disabled = 0.38f
    const val muted = 0.62f
    const val secondary = 0.78f
    const val full = 1.0f
    const val scrim = 0.54f
    const val glow = 0.24f
}

/** A one-line summary used by the design audit screen, so a token change is visible at a glance. */
fun designTokenSummary(density: NexusDensity): String =
    "spacing ${NexusSpacing.xs.value.toInt()}/${NexusSpacing.md.value.toInt()}/${NexusSpacing.xl.value.toInt()} dp · " +
        "radius ${NexusRadius.control.value.toInt()}/${NexusRadius.card.value.toInt()} dp · " +
        "motion ${NexusMotion.small}/${NexusMotion.medium}/${NexusMotion.large} ms · " +
        "density ${density.labelEn.lowercase()} ×${density.spacingFactor}"
