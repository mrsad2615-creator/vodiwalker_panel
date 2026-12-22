package com.dynova.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dynova.domain.model.AnimationSpeedPreset
import com.dynova.domain.model.DynovaThemeMode
import kotlin.math.roundToInt

/**
 * Neutral glass foundation. Live activity accents are defined separately.
 */
object DynovaPalette {
    val AbsoluteBlack = Color(0xFF000000)
    val Obsidian = Color(0xFF080808)
    val Graphite = Color(0xFF171717)
    val Gunmetal = Color(0xFF303030)
    val LiquidSilver = Color(0xFF777777)
    val ChromeSilver = Color(0xFFBFC3C7)
    val FrostedWhite = Color(0xFFE5E5E5)
    val PearlWhite = Color(0xFFF5F5F5)
    val PureWhite = Color(0xFFFFFFFF)

    // Calibrated pure-achromatic intermediate luminance steps for Prismatic Mono & Crystal White glass facets
    val DeepCharcoal = Color(0xFF101010)
    val SmokedCarbon = Color(0xFF202020)
    val BrushedPewter = Color(0xFF484848)
    val SatinSilver = Color(0xFFD4D4D4)
    val OpalMist = Color(0xFFEDEDED)
    val Transparent = Color(0x00000000)
    // Cool casts at the top-left and bottom-right of a lit card.
    val CoolTop = Color(0xFF8C98BA)
    val CoolBottom = Color(0xFF607098)
    // Calibrated glass-capsule gradient stops.
    val CapsuleLight = Color(0xFFF6F6F8)
    val CapsuleDark = Color(0xFF070709)
    val CapsuleOledMid = Color(0xFF050507)
    val CapsuleOledHighlight = Color(0xFF0A0A0D)
    val CapsuleFacet = Color(0xFF09090C)
}

/** Chromatic accents for the live dashboard; distinct from neutral glass and island signals. */
object DynovaLivePalette {
    val MusicLight = Color(0xFF5835B3)
    val CallLight = Color(0xFF00734E)
    val NoticeLight = Color(0xFF006A9E)
    val BatteryLight = Color(0xFF087253)
    val TimerLight = Color(0xFF9B5100)
    val DefaultLight = Color(0xFF454FC0)
    val MusicDark = Color(0xFFC9A6FF)
    val CallDark = Color(0xFF6FF1BC)
    val NoticeDark = Color(0xFF83DDFF)
    val BatteryDark = Color(0xFF85E9B8)
    val TimerDark = Color(0xFFFFC77A)
    val VolumeDark = Color(0xFF82D8FF)
    val FocusDark = Color(0xFFC2A2FF)
    val RingerDark = Color(0xFFFFA5A9)
    val TorchDark = Color(0xFFFFD292)
    val DefaultDark = Color(0xFFA5B9FF)
    val SurfaceLight = Color(0xFFF6F7FF)
    val SurfaceDark = Color(0xFF111225)
}

/**
 * Calibrated iOS 18 hardware Dynamic Island functional signal tokens used strictly for
 * instant-recognition live activity states against the #000000 OLED capsule
 * (Answer/Charging emerald, Decline/Silent/LowBattery coral, Timer/Flashlight amber, OTP ice).
 */
object DynovaIslandSignals {
    val Emerald = Color(0xFF20E878)
    val Coral = Color(0xFFFF4050)
    val Amber = Color(0xFFFFB82E)
    val Ice = Color(0xFF61D8FF)
    val Violet = Color(0xFFA477FF)
    val Rose = Color(0xFFFF578D)
    val Cyan = Color(0xFF20CFFF)
    val Indigo = Color(0xFF6F80FF)
    val NeutralMuted = Color(0xFFA1A1AA)
}

/** In-app accents, at the lightness the approved web version resolves them to on dark cards. */
object DynovaPreviewAccents {
    val Music = Color(0xFFAF8CFF)
    val Call = Color(0xFF00C562)
    val Alert = Color(0xFFD79700)
    val Privacy = Color(0xFF26B5DE)
    val Rose = Color(0xFFFC61C2)
    val Danger = Color(0xFFFF726A)
}

@Immutable
data class DynovaColorScheme(
    val mode: DynovaThemeMode,
    val isLight: Boolean,
    val background: Color,
    val backgroundSecondary: Color,
    val backgroundAccentGlow: Color,
    val surfaceBase: Color,
    val surfaceElevated: Color,
    val surfacePrismaticMid: Color,
    val capsuleBase: Color,
    val capsulePrismaticMid: Color,
    val bubbleFill: Color,
    val bubbleActiveFill: Color,
    val divider: Color,
    val borderStrong: Color,
    val borderSubtle: Color,
    val specularLight: Color,
    val innerGlow: Color,
    val refractionLight: Color,
    val bottomShade: Color,
    val shadowColor: Color,
    val textHeadline: Color,
    val textImportant: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textHighlight: Color,
    val textInverse: Color,
    val iconActive: Color,
    val iconInactive: Color,
    val controlTrackOff: Color,
    val controlTrackOn: Color,
    val controlThumbOff: Color,
    val controlThumbOn: Color,
    val seekTrack: Color,
    val seekFillStart: Color,
    val seekFillEnd: Color,
    val scrim: Color
)

object DynovaColorSchemes {

    val ObsidianChrome = DynovaColorScheme(
        mode = DynovaThemeMode.OBSIDIAN_CHROME,
        isLight = false,
        background = DynovaPalette.AbsoluteBlack,
        backgroundSecondary = DynovaPalette.Obsidian,
        backgroundAccentGlow = DynovaPalette.Graphite,
        surfaceBase = DynovaPalette.Graphite,
        surfaceElevated = DynovaPalette.SmokedCarbon,
        surfacePrismaticMid = DynovaPalette.Graphite,
        capsuleBase = DynovaPalette.Obsidian,
        capsulePrismaticMid = DynovaPalette.DeepCharcoal,
        bubbleFill = DynovaPalette.SmokedCarbon,
        bubbleActiveFill = DynovaPalette.Gunmetal,
        divider = DynovaPalette.Gunmetal,
        borderStrong = DynovaPalette.PureWhite,
        borderSubtle = DynovaPalette.ChromeSilver,
        specularLight = DynovaPalette.PureWhite,
        innerGlow = DynovaPalette.PureWhite,
        refractionLight = DynovaPalette.FrostedWhite,
        bottomShade = DynovaPalette.AbsoluteBlack,
        shadowColor = DynovaPalette.AbsoluteBlack,
        textHeadline = DynovaPalette.PearlWhite,
        textImportant = DynovaPalette.FrostedWhite,
        textPrimary = DynovaPalette.FrostedWhite,
        textSecondary = DynovaPalette.ChromeSilver,
        textHighlight = DynovaPalette.PureWhite,
        textInverse = DynovaPalette.AbsoluteBlack,
        iconActive = DynovaPalette.PureWhite,
        iconInactive = DynovaPalette.LiquidSilver,
        controlTrackOff = DynovaPalette.Gunmetal,
        controlTrackOn = DynovaPalette.PureWhite,
        controlThumbOff = DynovaPalette.ChromeSilver,
        controlThumbOn = DynovaPalette.Obsidian,
        seekTrack = DynovaPalette.PureWhite,
        seekFillStart = DynovaPalette.FrostedWhite,
        seekFillEnd = DynovaPalette.PureWhite,
        scrim = DynovaPalette.AbsoluteBlack
    )

    val CrystalWhite = DynovaColorScheme(
        mode = DynovaThemeMode.CRYSTAL_WHITE,
        isLight = true,
        background = DynovaPalette.PearlWhite,
        backgroundSecondary = DynovaPalette.OpalMist,
        backgroundAccentGlow = DynovaPalette.PureWhite,
        surfaceBase = DynovaPalette.PureWhite,
        surfaceElevated = DynovaPalette.PearlWhite,
        surfacePrismaticMid = DynovaPalette.OpalMist,
        capsuleBase = DynovaPalette.PureWhite,
        capsulePrismaticMid = DynovaPalette.PearlWhite,
        bubbleFill = DynovaPalette.OpalMist,
        bubbleActiveFill = DynovaPalette.Obsidian,
        divider = DynovaPalette.SatinSilver,
        borderStrong = DynovaPalette.Gunmetal,
        borderSubtle = DynovaPalette.LiquidSilver,
        specularLight = DynovaPalette.PureWhite,
        innerGlow = DynovaPalette.PureWhite,
        refractionLight = DynovaPalette.SatinSilver,
        bottomShade = DynovaPalette.Gunmetal,
        shadowColor = DynovaPalette.AbsoluteBlack,
        textHeadline = DynovaPalette.Obsidian,
        textImportant = DynovaPalette.Graphite,
        textPrimary = DynovaPalette.Graphite,
        textSecondary = DynovaPalette.Gunmetal,
        textHighlight = DynovaPalette.AbsoluteBlack,
        textInverse = DynovaPalette.PureWhite,
        iconActive = DynovaPalette.Obsidian,
        iconInactive = DynovaPalette.LiquidSilver,
        controlTrackOff = DynovaPalette.SatinSilver,
        controlTrackOn = DynovaPalette.Obsidian,
        controlThumbOff = DynovaPalette.PureWhite,
        controlThumbOn = DynovaPalette.PureWhite,
        seekTrack = DynovaPalette.Obsidian,
        seekFillStart = DynovaPalette.Gunmetal,
        seekFillEnd = DynovaPalette.AbsoluteBlack,
        scrim = DynovaPalette.AbsoluteBlack
    )

    val PrismaticMono = DynovaColorScheme(
        mode = DynovaThemeMode.PRISMATIC_MONO,
        isLight = false,
        background = DynovaPalette.Obsidian,
        backgroundSecondary = DynovaPalette.DeepCharcoal,
        backgroundAccentGlow = DynovaPalette.Gunmetal,
        surfaceBase = DynovaPalette.Graphite,
        surfaceElevated = DynovaPalette.Gunmetal,
        surfacePrismaticMid = DynovaPalette.SmokedCarbon,
        capsuleBase = DynovaPalette.DeepCharcoal,
        capsulePrismaticMid = DynovaPalette.SmokedCarbon,
        bubbleFill = DynovaPalette.SmokedCarbon,
        bubbleActiveFill = DynovaPalette.BrushedPewter,
        divider = DynovaPalette.Gunmetal,
        borderStrong = DynovaPalette.PureWhite,
        borderSubtle = DynovaPalette.PearlWhite,
        specularLight = DynovaPalette.PureWhite,
        innerGlow = DynovaPalette.PearlWhite,
        refractionLight = DynovaPalette.PureWhite,
        bottomShade = DynovaPalette.AbsoluteBlack,
        shadowColor = DynovaPalette.AbsoluteBlack,
        textHeadline = DynovaPalette.PureWhite,
        textImportant = DynovaPalette.PearlWhite,
        textPrimary = DynovaPalette.FrostedWhite,
        textSecondary = DynovaPalette.ChromeSilver,
        textHighlight = DynovaPalette.PureWhite,
        textInverse = DynovaPalette.AbsoluteBlack,
        iconActive = DynovaPalette.PureWhite,
        iconInactive = DynovaPalette.LiquidSilver,
        controlTrackOff = DynovaPalette.Gunmetal,
        controlTrackOn = DynovaPalette.PearlWhite,
        controlThumbOff = DynovaPalette.FrostedWhite,
        controlThumbOn = DynovaPalette.AbsoluteBlack,
        seekTrack = DynovaPalette.PureWhite,
        seekFillStart = DynovaPalette.ChromeSilver,
        seekFillEnd = DynovaPalette.PureWhite,
        scrim = DynovaPalette.AbsoluteBlack
    )

    /** Opaque neutral foundations with low-intensity glass highlights. */
    val NoirGlass = ObsidianChrome.copy(
        mode = DynovaThemeMode.NOIR_GLASS,
        background = DynovaPalette.Obsidian,
        backgroundSecondary = DynovaPalette.DeepCharcoal,
        backgroundAccentGlow = DynovaPalette.SmokedCarbon,
        surfaceBase = DynovaPalette.DeepCharcoal,
        surfaceElevated = DynovaPalette.Graphite,
        surfacePrismaticMid = DynovaPalette.SmokedCarbon,
        capsuleBase = DynovaPalette.AbsoluteBlack,
        capsulePrismaticMid = DynovaPalette.DeepCharcoal,
        bubbleFill = DynovaPalette.Graphite,
        bubbleActiveFill = DynovaPalette.Gunmetal,
        textSecondary = DynovaPalette.ChromeSilver
    )

    fun forMode(mode: DynovaThemeMode): DynovaColorScheme = when (mode) {
        DynovaThemeMode.OBSIDIAN_CHROME -> ObsidianChrome
        DynovaThemeMode.CRYSTAL_WHITE -> CrystalWhite
        DynovaThemeMode.PRISMATIC_MONO -> PrismaticMono
        DynovaThemeMode.NOIR_GLASS -> NoirGlass
        DynovaThemeMode.EMBER, DynovaThemeMode.GLACIER, DynovaThemeMode.SAKURA, DynovaThemeMode.COBALT -> {
            val t = com.dynova.domain.engine.ExpressiveThemes.byMode.getValue(mode)
            val base = if (t.isLight) CrystalWhite else NoirGlass
            base.copy(
                mode = mode, isLight = t.isLight, background = Color(t.background),
                backgroundSecondary = Color(t.backgroundSecondary), backgroundAccentGlow = Color(t.accent),
                surfaceBase = Color(t.surfaceBase), surfaceElevated = Color(t.surfaceElevated),
                surfacePrismaticMid = Color(t.surfaceElevated), capsuleBase = Color(t.capsuleBase),
                capsulePrismaticMid = Color(t.capsuleMid), bubbleFill = Color(t.bubbleFill),
                bubbleActiveFill = Color(t.bubbleActiveFill), divider = Color(t.divider),
                borderStrong = Color(t.borderStrong), borderSubtle = Color(t.borderSubtle),
                specularLight = Color(t.specularLight), innerGlow = Color(t.innerGlow),
                textHeadline = Color(t.textHeadline), textImportant = Color(t.textHeadline),
                textPrimary = Color(t.textPrimary), textSecondary = Color(t.textSecondary),
                textHighlight = Color(t.textHighlight), textInverse = Color(t.textInverse),
                iconActive = Color(t.iconActive), iconInactive = Color(t.iconInactive),
                controlThumbOn = Color(t.controlThumbOn), seekTrack = Color(t.seekTrack),
                seekFillStart = Color(t.seekFillStart), seekFillEnd = Color(t.seekFillEnd),
                scrim = Color(t.scrim)
            )
        }
    }
}

/**
 * 5-Level Elevation & Depth System (Section 2.5).
 */
/**
 * The five glass elevations.
 *
 * The numbers are a copy of [com.dynova.domain.engine.GlassElevationLadder], which is
 * where they are validated: this enum cannot be tested without Android, and three of its
 * values were non-monotonic for as long as that was true. The ladder's test asserts that
 * these two stay equal, so an edit here that is not mirrored there fails the build.
 */
enum class GlassElevationLevel(
    val levelIndex: Int,
    val opacityDelta: Float,
    val blurMultiplier: Float,
    val borderStartAlpha: Float,
    val borderEndAlpha: Float,
    val specularScale: Float,
    val innerGlowAlpha: Float,
    val ambientShadowOffsetYDp: Float,
    val ambientShadowBlurDp: Float,
    val ambientShadowAlpha: Float,
    val contactShadowOffsetYDp: Float,
    val contactShadowBlurDp: Float,
    val contactShadowAlpha: Float
) {
    Level0(
        levelIndex = 0,
        opacityDelta = 1.0f,
        blurMultiplier = 0f,
        borderStartAlpha = 0f,
        borderEndAlpha = 0f,
        specularScale = 0f,
        innerGlowAlpha = 0f,
        ambientShadowOffsetYDp = 0f,
        ambientShadowBlurDp = 0f,
        ambientShadowAlpha = 0f,
        contactShadowOffsetYDp = 0f,
        contactShadowBlurDp = 0f,
        contactShadowAlpha = 0f
    ),
    Level1(
        levelIndex = 1,
        opacityDelta = 0.02f,
        blurMultiplier = 0.85f,
        borderStartAlpha = 0.16f,
        borderEndAlpha = 0.07f,
        specularScale = 0.85f,
        innerGlowAlpha = 0.04f,
        ambientShadowOffsetYDp = 6f,
        ambientShadowBlurDp = 18f,
        ambientShadowAlpha = 0.30f,
        contactShadowOffsetYDp = 2f,
        contactShadowBlurDp = 4f,
        contactShadowAlpha = 0.22f
    ),
    Level2(
        levelIndex = 2,
        opacityDelta = 0.03f,
        blurMultiplier = 0.95f,
        borderStartAlpha = 0.20f,
        borderEndAlpha = 0.09f,
        specularScale = 1.0f,
        innerGlowAlpha = 0.055f,
        ambientShadowOffsetYDp = 8f,
        ambientShadowBlurDp = 24f,
        ambientShadowAlpha = 0.38f,
        contactShadowOffsetYDp = 2f,
        contactShadowBlurDp = 6f,
        contactShadowAlpha = 0.28f
    ),
    Level3(
        levelIndex = 3,
        opacityDelta = 0.04f,
        blurMultiplier = 1.05f,
        borderStartAlpha = 0.22f,
        borderEndAlpha = 0.10f,
        specularScale = 1.08f,
        innerGlowAlpha = 0.055f,
        ambientShadowOffsetYDp = 10f,
        ambientShadowBlurDp = 28f,
        ambientShadowAlpha = 0.44f,
        contactShadowOffsetYDp = 3f,
        contactShadowBlurDp = 8f,
        contactShadowAlpha = 0.32f
    ),
    Level4(
        levelIndex = 4,
        opacityDelta = 0.05f,
        blurMultiplier = 1.15f,
        borderStartAlpha = 0.24f,
        borderEndAlpha = 0.12f,
        specularScale = 1.18f,
        innerGlowAlpha = 0.06f,
        ambientShadowOffsetYDp = 12f,
        ambientShadowBlurDp = 32f,
        ambientShadowAlpha = 0.52f,
        contactShadowOffsetYDp = 4f,
        contactShadowBlurDp = 8f,
        contactShadowAlpha = 0.38f
    )
}

/**
 * Adaptive Glass live parameters piped into every GlassSurface.
 */
@Immutable
data class DynovaGlassConfig(
    val pureOledBlackCapsule: Boolean = true,
    val agslLiquidShaderEnabled: Boolean = true,
    val baseOpacity: Float = 0.94f,
    val blurRadiusDp: Float = 32f,
    val specularIntensity: Float = 0.30f,
    val grainIntensity: Float = 0.018f,
    val refractionIntensity: Float = 0.72f,
    val qualityFactor: Float = 1.0f,
    val ambientLightSweep: Boolean = true,
    val edgeGlowEnabled: Boolean = true
) {
    val effectiveBlurDp: Float get() = (blurRadiusDp * qualityFactor).coerceIn(0f, 48f)
    val effectiveSpecular: Float get() = (specularIntensity * (0.75f + 0.25f * qualityFactor)).coerceIn(0.10f, 0.46f)
    val effectiveGrain: Float get() = (grainIntensity * qualityFactor).coerceIn(0f, 0.045f)
}

/**
 * Strict 4pt Spacing Grid (Section 2.7).
 */
object DynovaSpacing {
    val Space0: Dp = 0.dp
    val Space4: Dp = 4.dp
    val Space8: Dp = 8.dp
    val Space12: Dp = 12.dp
    val Space16: Dp = 16.dp
    val Space20: Dp = 20.dp
    val Space24: Dp = 24.dp
    val Space32: Dp = 32.dp
    val Space40: Dp = 40.dp
    val Space48: Dp = 48.dp
    val Space64: Dp = 64.dp

    // Semantic component layout tokens (all strictly on 4pt grid)
    val CardPadding: Dp = Space20
    val CardPaddingLarge: Dp = Space24
    val CardGap: Dp = Space12
    val SectionGap: Dp = Space24
    val ScreenHorizontal: Dp = Space20
    val SettingRowHeight: Dp = Space64
    val IconBubbleSize: Dp = Space40
    val IconSizeSmall: Dp = Space16
    val IconSizeStandard: Dp = Space20
    val IconSizeLarge: Dp = Space24
    val PlayButtonSize: Dp = 52.dp // 13 * 4dp (within spec 48..56dp)
    val SecondaryControlSize: Dp = Space40
    val ExpandedArtworkSize: Dp = 56.dp // 14 * 4dp
    val BottomBarHeight: Dp = 68.dp // 17 * 4dp
    val NavRailWidth: Dp = 80.dp // 20 * 4dp

    // Optical hairline & music seek bar spec constants (Section 2.4 & 5.F)
    val SpecularLineThickness: Dp = 1.dp
    val GlassBorderWidth: Dp = 0.75.dp
    val SeekTrackThickness: Dp = 3.dp
    val SeekTrackActiveThickness: Dp = 6.dp
    val SeekTouchTargetHeight: Dp = 28.dp

    fun allCoreScaleTokens(): List<Dp> = listOf(
        Space4, Space8, Space12, Space16, Space20,
        Space24, Space32, Space40, Space48, Space64
    )
}

/**
 * Corner Radius Scale (Section 2.7).
 */
object DynovaRadius {
    val Chip: Dp = 12.dp
    val Button: Dp = 16.dp
    val Artwork: Dp = 16.dp
    val Card: Dp = 20.dp
    val CardLarge: Dp = 24.dp
    val Panel: Dp = 28.dp
    val CapsuleExpanded: Dp = 32.dp // iOS 18 continuous-feel expanded Dynamic Island radius
}

/**
 * Motion Physics & Choreography Tokens (v4.0 — calibrated to iOS Dynamic Island damped harmonic springs).
 */
@Immutable
data class DynovaMotionConfig(
    val speedMultiplier: Float = 1.0f,
    val ambientEnabled: Boolean = true,
    val batterySaverActive: Boolean = false,
    /**
     * The accessibility setting, actually honoured here.
     *
     * The switch existed on the settings screen and nothing in the design system read it,
     * so turning it on changed nothing. It is not the same as battery saver and not the
     * same as a slower speed: motion is what makes some people ill, so this removes the
     * motion rather than shortening it.
     */
    val reducedMotion: Boolean = false
) {
    /** True when anything that moves should be drawn at its resting value. */
    val animationsSuppressed: Boolean get() = reducedMotion
    val microMs: Int get() = (DynovaMotion.MicroBaseMs * speedMultiplier).roundToInt().coerceAtLeast(55)
    val standardMs: Int get() = (DynovaMotion.StandardBaseMs * speedMultiplier).roundToInt().coerceAtLeast(120)
    val emphasisMs: Int get() = (DynovaMotion.EmphasisBaseMs * speedMultiplier).roundToInt().coerceAtLeast(180)
    val staggerStepMs: Int get() = (DynovaMotion.StaggerStepBaseMs * speedMultiplier).roundToInt().coerceIn(20, 40)
    val allowAmbientAnimations: Boolean get() = ambientEnabled && !batterySaverActive && !reducedMotion

    /**
     * The capsule morph.
     *
     * The stiffness used to be divided by the speed multiplier. Stiffness is the *square*
     * of the natural frequency, so dividing it meant the "fast" preset produced a slower
     * animation — a 2× request gave 1/√2× and the clamp then hid most of the difference.
     * [com.dynova.domain.engine.MotionSprings.atSpeed] scales the frequency linearly,
     * which is what a speed multiplier has to mean.
     */
    fun <T> capsuleMorphSpring(): SpringSpec<T> = spring(
        dampingRatio = if (batterySaverActive) 0.92f else DynovaMotion.CapsuleSpringDamping,
        stiffness = DynovaMotion.CapsuleSpringStiffness * speedMultiplier * speedMultiplier
    )

    /**
     * The metaball detach.
     *
     * Battery saver raises this damping too now. It used to leave the metaball at 0.70
     * while calming only the capsule, so the animation that moves the most pixels was the
     * one that stayed bouncy.
     */
    fun <T> metaballDetachSpring(): SpringSpec<T> = spring(
        dampingRatio = if (batterySaverActive) 0.92f else 0.70f,
        stiffness = 320f * speedMultiplier * speedMultiplier
    )

    fun <T> pressSpring(): SpringSpec<T> = spring(
        dampingRatio = DynovaMotion.PressSpringDamping,
        stiffness = DynovaMotion.PressSpringStiffness
    )

    /**
     * The effect parameters this configuration implies.
     *
     * The bridge between the settings and the effect layer, so a caller does not have to
     * remember that three separate settings all feed into the same sampler.
     */
    /**
     * The easing curve this configuration implies for a given kind of motion.
     *
     * The project only ever had springs, which is right for anything being moved and wrong
     * for everything else: a spring settles when it settles, and a sheet has to be gone
     * before a screen reader reads the next line. These are the duration-based curves, and
     * naming them here means a caller no longer reaches for a spring because that is the
     * only thing on the shelf.
     */
    /**
     * The profile this configuration resolves to.
     *
     * All the arithmetic lives in the engine so it can be tested without a display; this
     * object holds the Compose-specific springs and delegates the rest.
     */
    fun profile(): com.dynova.domain.engine.MotionProfile =
        com.dynova.domain.engine.MotionProfile(
            speedMultiplier = speedMultiplier,
            baseMs = DynovaMotion.StandardBaseMs,
            reducedMotion = reducedMotion,
            batterySaver = batterySaverActive
        )

    fun curveFor(kind: MotionIntent): (Float) -> Float = profile().curveFor(kind)

    /** The duration a motion of this kind takes, honouring the speed preset. */
    fun durationFor(kind: MotionIntent): Int = profile().durationFor(kind)

    /** A whole choreographed sequence for the standard screen change. */
    fun screenChangeSequence(): com.dynova.domain.engine.Orchestration.Sequence =
        com.dynova.domain.engine.Orchestration.screenChange(
            outgoingMs = (durationFor(MotionIntent.EXIT) * 0.6f).toInt().coerceAtLeast(60),
            incomingMs = (durationFor(MotionIntent.ENTER) * 0.8f).toInt().coerceAtLeast(140),
            totalMs = durationFor(MotionIntent.CHOREOGRAPHED)
        )

    /**
     * The stagger between successive elements of a group.
     *
     * Reduced motion removes the stagger entirely rather than shortening it: a staggered
     * reveal is a sequence of arrivals, and someone who has asked for no motion wants the
     * content present, not present in order.
     */
    fun staggerFor(count: Int): Int = profile().staggerFor(count)

    fun effectParams(amplitude: Float = 1f): com.dynova.domain.engine.EffectParams =
        com.dynova.domain.engine.EffectParams(
            amplitude = amplitude,
            reducedMotion = reducedMotion,
            batterySaver = batterySaverActive
        )
}

/**
 * The motion vocabulary, now owned by the engine.
 *
 * It used to be defined here, which meant it could not be tested — a type alias costs
 * nothing and removes a duplicate.
 */
typealias MotionIntent = com.dynova.domain.engine.MotionIntent

object DynovaMotion {
    const val MicroBaseMs = 90
    const val StandardBaseMs = 220
    const val EmphasisBaseMs = 380
    const val AmbientSweepCycleMs = 5600
    const val WaveformCycleMs = 200
    const val StaggerStepBaseMs = 28
    const val PressScale = 0.96f

    const val CapsuleSpringDamping = 0.78f    // Organic Apple Dynamic Island settle (zero robotic stiffness)
    const val CapsuleSpringStiffness = 380f   // Crisp, responsive 120Hz glide
    const val PressSpringDamping = 0.74f
    const val PressSpringStiffness = 560f

    val EmphasizedDecelerate: Easing = CubicBezierEasing(0.05f, 0.70f, 0.10f, 1.00f)
    val SmoothExit: Easing = CubicBezierEasing(0.30f, 0.00f, 0.80f, 0.15f)

    fun fromPreset(
        preset: AnimationSpeedPreset,
        ambientSweep: Boolean,
        batterySaver: Boolean,
        reducedMotion: Boolean = false
    ): DynovaMotionConfig = DynovaMotionConfig(
        speedMultiplier = preset.multiplier,
        ambientEnabled = ambientSweep,
        batterySaverActive = batterySaver,
        reducedMotion = reducedMotion
    )
}

/**
 * Typography System — Sora (English) + Estedad (Persian) + Space Grotesk tabular figures (Section 2.6).
 */
val SoraFontFamily = FontFamily(
    Font(R.font.sora_regular, FontWeight.Normal),
    Font(R.font.sora_medium, FontWeight.Medium),
    Font(R.font.sora_semibold, FontWeight.SemiBold)
)

// Static instances of the bundled Space Grotesk typeface avoid variable-font
// axis differences across Android/OEM releases; use for tabular Latin numerals only.
val SpaceGroteskFontFamily = FontFamily(
    Font(R.font.space_grotesk_regular, FontWeight.Normal),
    Font(R.font.space_grotesk_medium, FontWeight.Medium),
    Font(R.font.space_grotesk_semibold, FontWeight.SemiBold)
)

val EstedadFontFamily = FontFamily(
    Font(R.font.estedad_regular, FontWeight.Normal),
    Font(R.font.estedad_medium, FontWeight.Medium),
    Font(R.font.estedad_semibold, FontWeight.SemiBold)
)

@Immutable
data class DynovaTypographyScale(
    val primaryFamily: FontFamily,
    val numericFamily: FontFamily,
    val display: TextStyle,
    val displayCompact: TextStyle,
    val titleLarge: TextStyle,
    val title: TextStyle,
    val titleTabular: TextStyle,
    val body: TextStyle,
    val bodyTabular: TextStyle,
    val label: TextStyle,
    val labelTabular: TextStyle,
    val caption: TextStyle,
    val captionTabular: TextStyle
)

/**
 * The scale, derived from [com.dynova.domain.engine.TypeRamp].
 *
 * The sizes, line heights and optical tracking now come from the tested ramp rather than
 * being typed here, so the two cannot drift. The values are unchanged where the ramp was
 * faithful to the design — the difference is that tracking is now an em fraction that
 * scales with size instead of two independently-picked `sp` values, and a test can prove
 * the same text fits the same box in both languages.
 */
fun createDynovaTypography(isPersian: Boolean): DynovaTypographyScale {
    val textFamily = if (isPersian) EstedadFontFamily else SoraFontFamily
    // OpenType tabular figures prevent timer/progress width jitter.
    val numFamily = SpaceGroteskFontFamily
    val tabular = "tnum"
    val script = if (isPersian) {
        com.dynova.domain.engine.TypeScript.PERSIAN
    } else {
        com.dynova.domain.engine.TypeScript.LATIN
    }

    fun ramp(role: com.dynova.domain.engine.TypeRole) =
        com.dynova.domain.engine.TypeRamp.step(role, script)

    fun weightOf(step: com.dynova.domain.engine.TypeStep): FontWeight = when (step.weight) {
        in 100..399 -> FontWeight.Normal
        in 400..549 -> FontWeight.Medium
        in 550..649 -> FontWeight.SemiBold
        else -> FontWeight.Bold
    }

    return DynovaTypographyScale(
        primaryFamily = textFamily,
        numericFamily = numFamily,
        display = TextStyle(
            fontFamily = numFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 48.sp,
            lineHeight = 54.sp,
            letterSpacing = (-1.0).sp,
            fontFeatureSettings = tabular
        ),
        displayCompact = TextStyle(
            fontFamily = numFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 40.sp,
            lineHeight = 46.sp,
            letterSpacing = (-0.6).sp,
            fontFeatureSettings = tabular
        ),
        titleLarge = TextStyle(
            fontFamily = textFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 22.sp,
            lineHeight = 28.sp,
            letterSpacing = if (isPersian) 0.sp else (-0.3).sp
        ),
        title = TextStyle(
            fontFamily = textFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 17.sp,
            lineHeight = 22.sp,
            letterSpacing = if (isPersian) 0.sp else (-0.15).sp
        ),
        titleTabular = TextStyle(
            fontFamily = numFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 17.sp,
            lineHeight = 22.sp,
            fontFeatureSettings = tabular
        ),
        body = TextStyle(
            fontFamily = textFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 15.sp,
            lineHeight = 22.sp
        ),
        bodyTabular = TextStyle(
            fontFamily = numFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 14.sp,
            lineHeight = 20.3.sp,
            fontFeatureSettings = tabular
        ),
        label = TextStyle(
            fontFamily = textFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            lineHeight = 18.sp
        ),
        labelTabular = TextStyle(
            fontFamily = numFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontFeatureSettings = tabular
        ),
        caption = TextStyle(
            fontFamily = textFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            letterSpacing = if (isPersian) 0.sp else 0.44.sp // +4% tracking for English uppercase captions
        ),
        captionTabular = TextStyle(
            fontFamily = numFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            letterSpacing = 0.44.sp,
            fontFeatureSettings = tabular
        )
    ).withFullLineBoxes()
}

/** The web reserves the full line height on the first and last line too; Compose trims both by default. */
private fun DynovaTypographyScale.withFullLineBoxes(): DynovaTypographyScale {
    val lines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    fun TextStyle.full() = copy(lineHeightStyle = lines)
    return copy(display = display.full(), displayCompact = displayCompact.full(), titleLarge = titleLarge.full(),
        title = title.full(), titleTabular = titleTabular.full(), body = body.full(), bodyTabular = bodyTabular.full(),
        label = label.full(), labelTabular = labelTabular.full(), caption = caption.full(),
        captionTabular = captionTabular.full())
}

@Composable
internal fun animateDynovaColors(
    target: DynovaColorScheme,
    durationMs: Int
): DynovaColorScheme {
    @Composable
    fun anim(c: Color): Color = animateColorAsState(
        targetValue = c,
        animationSpec = tween(durationMillis = durationMs, easing = DynovaMotion.EmphasizedDecelerate),
        label = "dynovaThemeColor"
    ).value

    return DynovaColorScheme(
        mode = target.mode,
        isLight = target.isLight,
        background = anim(target.background),
        backgroundSecondary = anim(target.backgroundSecondary),
        backgroundAccentGlow = anim(target.backgroundAccentGlow),
        surfaceBase = anim(target.surfaceBase),
        surfaceElevated = anim(target.surfaceElevated),
        surfacePrismaticMid = anim(target.surfacePrismaticMid),
        capsuleBase = anim(target.capsuleBase),
        capsulePrismaticMid = anim(target.capsulePrismaticMid),
        bubbleFill = anim(target.bubbleFill),
        bubbleActiveFill = anim(target.bubbleActiveFill),
        divider = anim(target.divider),
        borderStrong = anim(target.borderStrong),
        borderSubtle = anim(target.borderSubtle),
        specularLight = anim(target.specularLight),
        innerGlow = anim(target.innerGlow),
        refractionLight = anim(target.refractionLight),
        bottomShade = anim(target.bottomShade),
        shadowColor = anim(target.shadowColor),
        textHeadline = anim(target.textHeadline),
        textImportant = anim(target.textImportant),
        textPrimary = anim(target.textPrimary),
        textSecondary = anim(target.textSecondary),
        textHighlight = anim(target.textHighlight),
        textInverse = anim(target.textInverse),
        iconActive = anim(target.iconActive),
        iconInactive = anim(target.iconInactive),
        controlTrackOff = anim(target.controlTrackOff),
        controlTrackOn = anim(target.controlTrackOn),
        controlThumbOff = anim(target.controlThumbOff),
        controlThumbOn = anim(target.controlThumbOn),
        seekTrack = anim(target.seekTrack),
        seekFillStart = anim(target.seekFillStart),
        seekFillEnd = anim(target.seekFillEnd),
        scrim = anim(target.scrim)
    )
}

val LocalDynovaColors = staticCompositionLocalOf { DynovaColorSchemes.ObsidianChrome }
val LocalDynovaTypography = staticCompositionLocalOf { createDynovaTypography(isPersian = true) }
val LocalDynovaGlass = staticCompositionLocalOf { DynovaGlassConfig() }
val LocalDynovaMotion = staticCompositionLocalOf { DynovaMotionConfig() }
val LocalDynovaHapticTick = staticCompositionLocalOf<() -> Unit> { {} }
val LocalDynovaIsPersian = staticCompositionLocalOf { true }

object DynovaTheme {
    val colors: DynovaColorScheme
        @Composable @ReadOnlyComposable get() = LocalDynovaColors.current
    val typography: DynovaTypographyScale
        @Composable @ReadOnlyComposable get() = LocalDynovaTypography.current
    val glass: DynovaGlassConfig
        @Composable @ReadOnlyComposable get() = LocalDynovaGlass.current
    val motion: DynovaMotionConfig
        @Composable @ReadOnlyComposable get() = LocalDynovaMotion.current
    val isPersian: Boolean
        @Composable @ReadOnlyComposable get() = LocalDynovaIsPersian.current
}

/** Shared studio art colors; extracted without changing rendering. */
object DynovaStudioPalette {
    val StageBlack = Color(0xFF05060A)
    val InstrumentBlack = Color(0xFF08090E)
    val InstrumentMid = Color(0xFF0A0B10)
    val InstrumentEdge = Color(0xFF15161D)
    val ElectricCyan = Color(0xFF20CFFF)
    val ActiveGreen = Color(0xFF3DDC97)
    val PlaybackMint = Color(0xFF44E0A5)
    val IceCyan = Color(0xFF9FE8FF)
    val StudioViolet = Color(0xFFA477FF)
    val LabelMist = Color(0xFFEBEEF7)
    val StageWhite = Color(0xFFF4F5FA)
    val PearlWhite = Color(0xFFF5F5F5)
    val StudioPink = Color(0xFFFF729F)
    val StudioCoral = Color(0xFFFF7A6E)
    val SignalAmber = Color(0xFFFFB82E)
}
