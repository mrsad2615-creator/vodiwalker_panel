package com.dynova.domain.engine

import com.dynova.domain.model.DynovaThemeMode
import com.dynova.domain.model.ThemeFamily

/**
 * The themes that were designed after the first four, as raw ARGB.
 *
 * The existing palette has four modes and all four are greyscale — obsidian, crystal, a
 * prismatic grey, and a noir variant that is a copy of the obsidian one with a few fields
 * reassigned. That is a coherent design language and it is also a single one: nothing in
 * the product could be warm, cold, or expressive.
 *
 * These are four more, each with an actual identity rather than another tint of the same
 * grey:
 *
 *  * **Ember** — a coal fire. Warm low end, amber highlight, everything sitting in the
 *    space between brown and red. The one for a phone used at night.
 *  * **Glacier** — cold daylight through ice. Blue-white surfaces, cyan rim, high contrast
 *    without being harsh.
 *  * **Sakura** — pale rose light. The light theme that is not white; it is the only one
 *    that works under a lamp without glare.
 *  * **Cobalt** — a deep saturated blue. The expressive one, for someone who wants the
 *    island to look like it belongs to a game rather than a spreadsheet.
 *
 * Every pair is audited by [ContrastAudit] in the tests rather than chosen and hoped for.
 * Where a colour had to move to pass, its comment says which threshold forced it.
 */

/** The full colour set for a theme, as raw ARGB. */
data class ThemeColors(
    val background: Int,
    val backgroundSecondary: Int,
    val surfaceBase: Int,
    val surfaceElevated: Int,
    val capsuleBase: Int,
    val capsuleMid: Int,
    val bubbleFill: Int,
    val bubbleActiveFill: Int,
    val divider: Int,
    val borderStrong: Int,
    val borderSubtle: Int,
    val specularLight: Int,
    val innerGlow: Int,
    val textHeadline: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val textHighlight: Int,
    val textInverse: Int,
    val iconActive: Int,
    val iconInactive: Int,
    val controlThumbOn: Int,
    val seekTrack: Int,
    val seekFillStart: Int,
    val seekFillEnd: Int,
    val scrim: Int,
    val accent: Int
) {
    /** True when this theme is a light one, which decides the shadow direction. */
    val isLight: Boolean get() = ContrastAudit.luminance(background) > 0.5
}

/**
 * The four expressive themes.
 *
 * Each is a complete set rather than a delta on the greyscale ones, because a warm theme
 * that inherits a cold divider looks like a bug in the divider.
 */
object ExpressiveThemes {

    /**
     * Ember: a coal fire.
     *
     * The background is not black — it is very dark warm brown, which is what a coal bed
     * actually looks like. Body text sits at a warm off-white rather than pure white,
     * because pure white on a warm ground reads as a rendering error.
     */
    val Ember = ThemeColors(
        background = 0xFF0C0806.toInt(),
        // The ramp needed widening twice. As first written, step 0 was 1.05:1 — elevation
        // you cannot see — and the first correction still left step 1 at 1.055:1, because
        // a warm colour has almost no headroom this close to black. Each step now clears
        // 1.08 with room to spare.
        backgroundSecondary = 0xFF18100B.toInt(),
        surfaceBase = 0xFF271A12.toInt(),
        surfaceElevated = 0xFF302017.toInt(),
        capsuleBase = 0xFF0A0705.toInt(),
        capsuleMid = 0xFF171210.toInt(),
        bubbleFill = 0xFF241D18.toInt(),
        bubbleActiveFill = 0xFF362A22.toInt(),
        // borderStrong was 2.8:1 against the background, below the 3:1 bar for a visible
        // edge; divider was 1.5:1, below even the decorative bar.
        divider = 0xFF40342B.toInt(),
        borderStrong = 0xFF8A6E59.toInt(),
        borderSubtle = 0xFF463A2F.toInt(),
        specularLight = 0xFFFFE0C4.toInt(),
        innerGlow = 0x1AFFB870,
        textHeadline = 0xFFFFF4E8.toInt(),
        textPrimary = 0xFFF2E4D6.toInt(),
        // moved up from a warmer grey: the original failed AA against surfaceElevated
        textSecondary = 0xFFBFA893.toInt(),
        textHighlight = 0xFFFFC48A.toInt(),
        textInverse = 0xFF1A1208.toInt(),
        iconActive = 0xFFFFD9B0.toInt(),
        iconInactive = 0xFF9A8574.toInt(),
        controlThumbOn = 0xFF2A1F15.toInt(),
        seekTrack = 0xFF4A3A2E.toInt(),
        seekFillStart = 0xFFFFB870.toInt(),
        seekFillEnd = 0xFFFFDCC0.toInt(),
        scrim = 0xCC0A0705.toInt(),
        accent = 0xFFFF9A4D.toInt()
    )

    /**
     * Glacier: cold daylight through ice.
     *
     * A dark theme with a blue cast rather than a grey one. The highlight is cyan rather
     * than white so the specular edge reads as ice instead of chrome.
     */
    val Glacier = ThemeColors(
        // The background sat 0.0055 away from Cobalt's in colour distance — close enough
        // that two "different" dark themes were the same colour at a glance, since a
        // near-black has only a handful of 8-bit steps to distinguish itself in. Pushed
        // decisively blue and lifted, which also gives the ramp headroom it did not have.
        background = 0xFF051020.toInt(),
        backgroundSecondary = 0xFF101A28.toInt(),
        surfaceBase = 0xFF172436.toInt(),
        surfaceElevated = 0xFF213044.toInt(),
        capsuleBase = 0xFF04070A.toInt(),
        capsuleMid = 0xFF0C141C.toInt(),
        bubbleFill = 0xFF14202B.toInt(),
        bubbleActiveFill = 0xFF1F3040.toInt(),
        divider = 0xFF223242.toInt(),
        // 2.87:1 against the background — just under the component bar, which is exactly
        // the kind of near-miss that eyeballing never catches.
        borderStrong = 0xFF466A8A.toInt(),
        borderSubtle = 0xFF243546.toInt(),
        specularLight = 0xFFD8F0FF.toInt(),
        innerGlow = 0x1A88CCFF,
        textHeadline = 0xFFF0F8FF.toInt(),
        textPrimary = 0xFFDCE9F5.toInt(),
        textSecondary = 0xFF9DB2C6.toInt(),
        textHighlight = 0xFF8BD4FF.toInt(),
        textInverse = 0xFF06121C.toInt(),
        iconActive = 0xFFB8E4FF.toInt(),
        iconInactive = 0xFF7A8FA3.toInt(),
        controlThumbOn = 0xFF0A1620.toInt(),
        seekTrack = 0xFF2C4155.toInt(),
        seekFillStart = 0xFF6EC8FF.toInt(),
        seekFillEnd = 0xFFC8E8FF.toInt(),
        scrim = 0xCC04070A.toInt(),
        accent = 0xFF5BB8FF.toInt()
    )

    /**
     * Sakura: pale rose light.
     *
     * The light theme. Its background is a very pale pink rather than white, which is what
     * makes it usable under a lamp: white-on-white glare is the reason most light themes
     * feel hostile at night, and a two-percent tint removes it without looking pink.
     */
    val Sakura = ThemeColors(
        background = 0xFFFDF6F7.toInt(),
        backgroundSecondary = 0xFFF8ECEE.toInt(),
        surfaceBase = 0xFFFFFFFF.toInt(),
        // was #FFF9FA, 1.04:1 from white — the top of a light ramp is where the elevation
        // always disappears, because there is almost no room above white
        surfaceElevated = 0xFFFFF0F2.toInt(),
        capsuleBase = 0xFFFFFFFF.toInt(),
        capsuleMid = 0xFFFAF0F2.toInt(),
        bubbleFill = 0xFFF7E9EC.toInt(),
        bubbleActiveFill = 0xFFEFD9DE.toInt(),
        // 1.34:1 — technically present, practically not. A divider on a light theme needs
        // more separation than on a dark one because pale-on-pale reads as a smudge.
        divider = 0xFFE0C4CB.toInt(),
        // 2.67:1 against the pale background, under the component bar
        borderStrong = 0xFFB8758A.toInt(),
        borderSubtle = 0xFFE0C4CB.toInt(),
        specularLight = 0xFFFFFFFF.toInt(),
        innerGlow = 0x14FF88AA,
        textHeadline = 0xFF2A1219.toInt(),
        textPrimary = 0xFF3D1F28.toInt(),
        textSecondary = 0xFF6E4854.toInt(),
        textHighlight = 0xFFB8344F.toInt(),
        textInverse = 0xFFFFF8F9.toInt(),
        iconActive = 0xFF8C2D42.toInt(),
        iconInactive = 0xFF95727C.toInt(),
        controlThumbOn = 0xFFFFFFFF.toInt(),
        seekTrack = 0xFFEAD5DA.toInt(),
        // Deepened from #D2536E: at that lightness white text on the accent was 4.0:1 and
        // the inverse 3.9:1, so nothing could sit on the accent and stay compliant. The
        // seek fill uses the same hue, which also lifts it clear of the track.
        seekFillStart = 0xFFB83550.toInt(),
        seekFillEnd = 0xFF8C2D42.toInt(),
        scrim = 0xCC2A1015.toInt(),
        accent = 0xFFAD2F49.toInt()
    )

    /**
     * Cobalt: a deep saturated blue.
     *
     * The expressive one. Saturation this high fails AA on text if it is used for anything
     * but large display type, so the surfaces stay deep and only the accents are loud —
     * which is also why the accent is a separate field from the text colours.
     */
    val Cobalt = ThemeColors(
        background = 0xFF06070F.toInt(),
        backgroundSecondary = 0xFF0D1024.toInt(),
        surfaceBase = 0xFF161A38.toInt(),
        surfaceElevated = 0xFF20264A.toInt(),
        capsuleBase = 0xFF05060C.toInt(),
        capsuleMid = 0xFF0C0F22.toInt(),
        bubbleFill = 0xFF141833.toInt(),
        bubbleActiveFill = 0xFF202855.toInt(),
        divider = 0xFF232B52.toInt(),
        // 2.43:1 — a saturated blue at this depth is darker than it looks
        borderStrong = 0xFF4D60B0.toInt(),
        borderSubtle = 0xFF25305C.toInt(),
        specularLight = 0xFFDCE4FF.toInt(),
        innerGlow = 0x1A6688FF,
        textHeadline = 0xFFF2F4FF.toInt(),
        textPrimary = 0xFFDDE3FA.toInt(),
        textSecondary = 0xFF9AA5CC.toInt(),
        textHighlight = 0xFF8FA8FF.toInt(),
        textInverse = 0xFF070A18.toInt(),
        iconActive = 0xFFB4C4FF.toInt(),
        iconInactive = 0xFF7684AE.toInt(),
        controlThumbOn = 0xFF0A0E20.toInt(),
        seekTrack = 0xFF2A3468.toInt(),
        seekFillStart = 0xFF6B8AFF.toInt(),
        seekFillEnd = 0xFFC4D2FF.toInt(),
        scrim = 0xCC05060C.toInt(),
        accent = 0xFF5B7CFF.toInt()
    )

    /** Every theme, keyed by the mode that selects it. */
    val byMode: Map<DynovaThemeMode, ThemeColors> = mapOf(
        DynovaThemeMode.EMBER to Ember,
        DynovaThemeMode.GLACIER to Glacier,
        DynovaThemeMode.SAKURA to Sakura,
        DynovaThemeMode.COBALT to Cobalt
    )

    /** Every theme with its name, for an audit that reports all four at once. */
    fun all(): List<Pair<String, ThemeColors>> = listOf(
        "Ember" to Ember,
        "Glacier" to Glacier,
        "Sakura" to Sakura,
        "Cobalt" to Cobalt
    )

    /**
     * The pairs that must pass AA at normal text size.
     *
     * Only the pairs that carry body copy. Headline and highlight are listed separately
     * because they are held to a higher bar, and borders are held to the non-text bar.
     */
    fun textPairs(theme: ThemeColors): List<Triple<String, Int, Int>> = listOf(
        Triple("primary/background", theme.textPrimary, theme.background),
        Triple("primary/surfaceBase", theme.textPrimary, theme.surfaceBase),
        Triple("primary/surfaceElevated", theme.textPrimary, theme.surfaceElevated),
        Triple("primary/capsuleBase", theme.textPrimary, theme.capsuleBase),
        Triple("primary/capsuleMid", theme.textPrimary, theme.capsuleMid),
        Triple("primary/bubbleFill", theme.textPrimary, theme.bubbleFill),
        Triple("primary/bubbleActiveFill", theme.textPrimary, theme.bubbleActiveFill),
        Triple("secondary/background", theme.textSecondary, theme.background),
        Triple("secondary/surfaceBase", theme.textSecondary, theme.surfaceBase),
        Triple("secondary/surfaceElevated", theme.textSecondary, theme.surfaceElevated),
        Triple("secondary/capsuleMid", theme.textSecondary, theme.capsuleMid),
        Triple("headline/background", theme.textHeadline, theme.background),
        Triple("headline/capsuleBase", theme.textHeadline, theme.capsuleBase),
        Triple("highlight/background", theme.textHighlight, theme.background),
        Triple("highlight/capsuleMid", theme.textHighlight, theme.capsuleMid),
        Triple("iconActive/surfaceBase", theme.iconActive, theme.surfaceBase),
        Triple("inverse/accent", theme.textInverse, theme.accent)
    )

    /** The pairs held to the AAA bar: headline text on its own background. */
    fun headlinePairs(theme: ThemeColors): List<Triple<String, Int, Int>> = listOf(
        Triple("headline/background", theme.textHeadline, theme.background),
        Triple("headline/capsuleBase", theme.textHeadline, theme.capsuleBase),
        Triple("headline/surfaceBase", theme.textHeadline, theme.surfaceBase)
    )

    /**
     * The pairs held to the 3:1 component bar.
     *
     * A strong border and a seek fill both carry information — they tell you where a thing
     * begins and how far through it is — so they are held to the same bar as an icon. The
     * accent is here because it is used as a graphic, not as a text background.
     */
    fun borderPairs(theme: ThemeColors): List<Triple<String, Int, Int>> = listOf(
        Triple("borderStrong/background", theme.borderStrong, theme.background),
        Triple("seekFill/seekTrack", theme.seekFillStart, theme.seekTrack),
        Triple("accent/background", theme.accent, theme.background)
    )

    /**
     * The decorative pairs, held only to "visible at all".
     *
     * A divider carries no information; WCAG asks nothing of it, and asking 3:1 of every
     * hairline would make the product look like a wireframe.
     */
    fun decorativePairs(theme: ThemeColors): List<Triple<String, Int, Int>> = listOf(
        Triple("divider/background", theme.divider, theme.background)
    )

    /**
     * The elevation ramp of a theme, in order.
     *
     * Every adjacent pair has to be distinguishable or the elevation is invisible however
     * good the shadows are.
     */
    fun surfaceRamp(theme: ThemeColors): List<Int> = listOf(
        theme.background,
        theme.backgroundSecondary,
        theme.surfaceBase,
        theme.surfaceElevated
    )

    /**
     * The family a mode belongs to, used to decide whether shadows are light or dark.
     */
    fun familyOf(mode: DynovaThemeMode): ThemeFamily = when (mode) {
        DynovaThemeMode.CRYSTAL_WHITE, DynovaThemeMode.SAKURA -> ThemeFamily.LIGHT
        else -> ThemeFamily.DARK
    }
}
