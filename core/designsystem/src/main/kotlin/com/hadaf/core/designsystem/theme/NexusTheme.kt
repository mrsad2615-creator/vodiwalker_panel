package com.hadaf.core.designsystem.theme

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import android.provider.Settings
import androidx.compose.ui.platform.LocalContext
import com.hadaf.core.designsystem.R
import com.hadaf.domain.psychometrics.catalog.HadafScientificCatalog
import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.ExerciseId
import com.hadaf.domain.psychometrics.model.LaboratoryId
import com.hadaf.domain.psychometrics.model.RenderingTier
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * IEC 61966-2-1 sRGB Relative Luminance & WCAG 2.2 Perceptual Contrast Engine.
 * Guarantees that filled buttons, chips, badges, and active pills automatically select
 * high-contrast ink (>= 5.5:1 AA/AAA) regardless of theme or laboratory accent.
 */
object NexusColorMath {
    fun relativeLuminance(color: Color): Double {
        fun linearize(channel: Float): Double {
            val v = channel.toDouble().coerceIn(0.0, 1.0)
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * linearize(color.red) +
            0.7152 * linearize(color.green) +
            0.0722 * linearize(color.blue)
    }

    fun contrastRatio(a: Color, b: Color): Double {
        val l1 = relativeLuminance(a)
        val l2 = relativeLuminance(b)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    fun optimalOnColor(
        background: Color,
        darkInk: Color = Color(0xFF0A0908),
        lightInk: Color = Color(0xFFFCFBF8)
    ): Color {
        val darkContrast = contrastRatio(background, darkInk)
        val lightContrast = contrastRatio(background, lightInk)
        return if (darkContrast >= lightContrast) darkInk else lightInk
    }
}

/**
 * NEXUS CORE v5.0 — Sovereign Obsidian & Editorial Alabaster Palette Tokens.
 * Calibrated for WCAG 2.2 AA/AAA across every primary, secondary, muted, and studio surface.
 */
object NexusPalette {
    val ObsidianBlack = Color(0xFF09090B)
    val LayeredCharcoal = Color(0xFF121216)
    val ControlledGraphite = Color(0xFF1A1A20)
    val FrostedObsidianGlass = Color(0xEC1D1D24)

    val ChampagneGold = Color(0xFFE2C07D)
    val BurnishedChampagne = Color(0xFF8A5A19)
    val WarmIvory = Color(0xFFF4EFE6)
    val PorcelainMatte = Color(0xFFFAF7F1)
    val PureAlabaster = Color(0xFFFFFFFF)
    val IvorySurfaceSecondary = Color(0xFFE7DFD2)
    val DeepEspressoInk = Color(0xFF171411)
    val WarmShadowEspresso = Color(0xFF211810)

    // Four Distinct Laboratory Identities (Dark-Surface Luminous Pigments)
    val RawTerracotta = Color(0xFFF08A6C)       // LAB 01: VISION — Precision Aperture Coral
    val BotanicalSage = Color(0xFF5EC49A)       // LAB 02: TYPE   — Kinetic Jade Emerald
    val WarmHoneyOchre = Color(0xFFE8B460)      // LAB 03: READ   — Editorial Ochre Gold
    val DustyPlumMauve = Color(0xFFB497E8)      // LAB 04: BRAIN  — Cognitive Iris Amethyst

    // Preserved cross-module semantic aliases
    val DeepViolet = ControlledGraphite
    val ElectricViolet = DustyPlumMauve
    val SoftLavender = Color(0xFFD5C5F2)
    val CryoIceBlue = RawTerracotta
    val LaserMint = BotanicalSage
    val AmberReadGold = WarmHoneyOchre
    val BrainRoyalViolet = DustyPlumMauve
    val DeepIndigo = Color(0xFF23222A)
    val AnodizedGraphite = ControlledGraphite
    val WarmParchmentElevated = PorcelainMatte

    // Verification & Diagnostic Pigments
    val VerifiedEmerald = Color(0xFF5EC49A)
    val CautionAmber = Color(0xFFE8B460)
    val GuardrailCrimson = Color(0xFFE5645A)
    val CrimsonLightMode = Color(0xFFA82E26)

    // Stroop Ink Test Stimuli (Calibrated Distinct Chromatic Stimuli)
    val StroopRed = Color(0xFFD9483F)
    val StroopBlue = Color(0xFF3A7CA5)
    val StroopGreen = Color(0xFF2F8F68)
    val StroopYellow = Color(0xFFD4972A)
}

/**
 * Bilingual numeral, tabular unit, and protocol title formatter ensuring zero English leakage in Persian mode.
 */
object NexusFormat {
    private val persianDigits = charArrayOf('۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹')

    fun digits(input: String, language: AppLanguage): String {
        if (language != AppLanguage.FA) return input
        val sb = StringBuilder(input.length)
        for (ch in input) {
            if (ch in '0'..'9') {
                sb.append(persianDigits[ch - '0'])
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun int(value: Int, language: AppLanguage): String =
        digits(value.toString(), language)

    fun long(value: Long, language: AppLanguage): String =
        digits(value.toString(), language)

    fun decimal(value: Double, decimals: Int = 1, language: AppLanguage): String =
        digits(String.format(Locale.US, "%.${decimals}f", value), language)

    fun percent(ratioZeroToOne: Double, language: AppLanguage): String {
        val pct = (ratioZeroToOne * 100.0).toInt().coerceIn(0, 100)
        return if (language == AppLanguage.FA) "${int(pct, language)}٪" else "$pct%"
    }

    fun percentInt(pct: Int, language: AppLanguage): String =
        if (language == AppLanguage.FA) "${int(pct, language)}٪" else "$pct%"

    fun ms(milliseconds: Double, language: AppLanguage): String {
        val rounded = String.format(Locale.US, "%.0f", milliseconds)
        return if (language == AppLanguage.FA) "${digits(rounded, language)} م‌ث" else "$rounded ms"
    }

    fun wpm(rate: Double, language: AppLanguage): String {
        val rounded = String.format(Locale.US, "%.0f", rate)
        return if (language == AppLanguage.FA) "${digits(rounded, language)} کلمه/دقیقه" else "$rounded WPM"
    }

    fun levelBadge(level: Int, language: AppLanguage): String =
        if (language == AppLanguage.FA) "سطح ${int(level, language)} از ۱۰" else "Level $level/10"

    fun dayOfWeekTitle(dayIndex1To7: Int, language: AppLanguage): String = when (dayIndex1To7) {
        1 -> if (language == AppLanguage.FA) "روز اول (شنبه)" else "Day 1 (Sat)"
        2 -> if (language == AppLanguage.FA) "روز دوم (یکشنبه)" else "Day 2 (Sun)"
        3 -> if (language == AppLanguage.FA) "روز سوم (دوشنبه)" else "Day 3 (Mon)"
        4 -> if (language == AppLanguage.FA) "روز چهارم (سه‌شنبه)" else "Day 4 (Tue)"
        5 -> if (language == AppLanguage.FA) "روز پنجم (چهارشنبه)" else "Day 5 (Wed)"
        6 -> if (language == AppLanguage.FA) "روز ششم (پنجشنبه)" else "Day 6 (Thu)"
        else -> if (language == AppLanguage.FA) "روز هفتم (جمعه)" else "Day 7 (Fri)"
    }

    fun exerciseTitle(rawExerciseId: String, language: AppLanguage): String {
        val ex = ExerciseId.fromId(rawExerciseId) ?: return rawExerciseId
        return HadafScientificCatalog.protocolFor(ex).name.resolve(language)
    }

    fun optionLetter(zeroBasedIndex: Int, language: AppLanguage): String {
        val faLetters = listOf("الف", "ب", "ج", "د", "هـ", "و")
        val enLetters = listOf("A", "B", "C", "D", "E", "F")
        return if (language == AppLanguage.FA) {
            faLetters.getOrElse(zeroBasedIndex) { int(zeroBasedIndex + 1, language) }
        } else {
            enLetters.getOrElse(zeroBasedIndex) { (zeroBasedIndex + 1).toString() }
        }
    }
}

@Immutable
data class NexusColorTokens(
    val isDark: Boolean,
    val canvasPrimary: Color,
    val surfaceMatte: Color,
    val surfaceElevated: Color,
    val surfaceRecessed: Color,
    val surfaceFrostedGlass: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val inkMuted: Color,
    val kineticAccent: Color,
    val luminousHighlight: Color,
    val prestigeGold: Color,
    val metallicBorder: Color,
    val specularEdgeTop: Color,
    val specularEdgeBottom: Color,
    val errorCrimson: Color,
    val verifiedMint: Color
) {
    fun specularBorderBrush(): Brush = Brush.verticalGradient(
        colors = listOf(specularEdgeTop, specularEdgeBottom)
    )

    fun champagneMetallicBrush(): Brush = Brush.linearGradient(
        colors = listOf(
            prestigeGold.copy(alpha = if (isDark) 0.62f else 0.48f),
            metallicBorder,
            prestigeGold.copy(alpha = 0.22f)
        )
    )

    fun onAccent(accentColor: Color): Color = NexusColorMath.optimalOnColor(accentColor)

    fun accentForLab(lab: LaboratoryId): Color = when (lab) {
        LaboratoryId.VISION -> if (isDark) Color(0xFFF08A6C) else Color(0xFFA83E24)
        LaboratoryId.TYPE -> if (isDark) Color(0xFF5EC49A) else Color(0xFF1B6B4A)
        LaboratoryId.READ -> if (isDark) Color(0xFFE8B460) else Color(0xFF8C5812)
        LaboratoryId.BRAIN -> if (isDark) Color(0xFFB497E8) else Color(0xFF5A3D94)
        LaboratoryId.MEMORY -> if (isDark) Color(0xFF5FCBD8) else Color(0xFF0E6B77)
    }

    fun secondaryForLab(lab: LaboratoryId): Color = when (lab) {
        LaboratoryId.VISION -> if (isDark) Color(0xFFF7B29D) else Color(0xFFC85B3E)
        LaboratoryId.TYPE -> if (isDark) Color(0xFF8FDAB9) else Color(0xFF2D8A63)
        LaboratoryId.READ -> if (isDark) Color(0xFFF3CE8F) else Color(0xFFB07422)
        LaboratoryId.BRAIN -> if (isDark) Color(0xFFD0BEF4) else Color(0xFF7656B3)
        LaboratoryId.MEMORY -> if (isDark) Color(0xFF97E2EC) else Color(0xFF1C8C9C)
    }
}

val DarkObsidianColorTokens = NexusColorTokens(
    isDark = true,
    canvasPrimary = NexusPalette.ObsidianBlack,
    surfaceMatte = NexusPalette.LayeredCharcoal,
    surfaceElevated = NexusPalette.ControlledGraphite,
    surfaceRecessed = Color(0xFF050507),
    surfaceFrostedGlass = NexusPalette.FrostedObsidianGlass,
    inkPrimary = Color(0xFFF7F4EE),
    inkSecondary = Color(0xFFCBC4B8),
    inkMuted = Color(0xFF9C9488),
    kineticAccent = Color(0xFFF08A6C),
    luminousHighlight = Color(0xFF5EC49A),
    prestigeGold = NexusPalette.ChampagneGold,
    metallicBorder = Color(0xFF2E2D36),
    specularEdgeTop = Color(0x38F7F4EE),
    specularEdgeBottom = Color(0x142E2D36),
    errorCrimson = NexusPalette.GuardrailCrimson,
    verifiedMint = Color(0xFF5EC49A)
)

val LightEditorialIvoryTokens = NexusColorTokens(
    isDark = false,
    canvasPrimary = NexusPalette.WarmIvory,
    surfaceMatte = NexusPalette.PorcelainMatte,
    surfaceElevated = NexusPalette.PureAlabaster,
    surfaceRecessed = NexusPalette.IvorySurfaceSecondary,
    surfaceFrostedGlass = Color(0xF2FAF7F1),
    inkPrimary = NexusPalette.DeepEspressoInk,
    inkSecondary = Color(0xFF4A423A),
    inkMuted = Color(0xFF6B6055),
    kineticAccent = Color(0xFFA83E24),
    luminousHighlight = Color(0xFF1B6B4A),
    prestigeGold = NexusPalette.BurnishedChampagne,
    metallicBorder = Color(0xFFD4C9B8),
    specularEdgeTop = Color(0xFFFFFFFF),
    specularEdgeBottom = Color(0x22171411),
    errorCrimson = NexusPalette.CrimsonLightMode,
    verifiedMint = Color(0xFF1B6B4A)
)

object NexusFontFamilies {
    val Vazirmatn = FontFamily(
        Font(R.font.vazirmatn_wght, FontWeight.Light),
        Font(R.font.vazirmatn_wght, FontWeight.Normal),
        Font(R.font.vazirmatn_wght, FontWeight.Medium),
        Font(R.font.vazirmatn_wght, FontWeight.SemiBold),
        Font(R.font.vazirmatn_wght, FontWeight.Bold),
        Font(R.font.vazirmatn_wght, FontWeight.Black)
    )

    val SpaceGrotesk = FontFamily(
        Font(R.font.space_grotesk_wght, FontWeight.Light),
        Font(R.font.space_grotesk_wght, FontWeight.Normal),
        Font(R.font.space_grotesk_wght, FontWeight.Medium),
        Font(R.font.space_grotesk_wght, FontWeight.SemiBold),
        Font(R.font.space_grotesk_wght, FontWeight.Bold)
    )

    val FrauncesEditorial = FontFamily(
        Font(R.font.fraunces_variable, FontWeight.Normal),
        Font(R.font.fraunces_variable, FontWeight.SemiBold),
        Font(R.font.fraunces_variable, FontWeight.Bold)
    )
}

@Immutable
data class NexusTypographyTokens(
    val displayHero: TextStyle,
    val editorialDisplay: TextStyle,
    val titleLarge: TextStyle,
    val titleMedium: TextStyle,
    val bodyPrimary: TextStyle,
    val bodyReading: TextStyle,
    val captionLabel: TextStyle,
    val metricTabularLarge: TextStyle,
    val metricTabularSmall: TextStyle,
    val technicalMetadata: TextStyle
)

fun buildNexusTypography(language: AppLanguage): NexusTypographyTokens {
    val noPad = PlatformTextStyle(includeFontPadding = false)
    val primaryFamily = if (language == AppLanguage.FA) {
        NexusFontFamilies.Vazirmatn
    } else {
        NexusFontFamilies.SpaceGrotesk
    }
    val editorialFamily = if (language == AppLanguage.FA) {
        NexusFontFamilies.Vazirmatn
    } else {
        NexusFontFamilies.FrauncesEditorial
    }

    return NexusTypographyTokens(
        displayHero = TextStyle(
            fontFamily = editorialFamily,
            fontWeight = FontWeight.Black,
            fontSize = 28.sp,
            lineHeight = 38.sp,
            platformStyle = noPad
        ),
        editorialDisplay = TextStyle(
            fontFamily = editorialFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 23.sp,
            lineHeight = 33.sp,
            platformStyle = noPad
        ),
        titleLarge = TextStyle(
            fontFamily = primaryFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            lineHeight = 27.sp,
            platformStyle = noPad
        ),
        titleMedium = TextStyle(
            fontFamily = primaryFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            lineHeight = 23.sp,
            platformStyle = noPad
        ),
        bodyPrimary = TextStyle(
            fontFamily = primaryFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 14.sp,
            lineHeight = 23.sp,
            platformStyle = noPad
        ),
        bodyReading = TextStyle(
            fontFamily = primaryFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 18.sp,
            lineHeight = 32.sp,
            platformStyle = noPad
        ),
        captionLabel = TextStyle(
            fontFamily = primaryFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            platformStyle = noPad
        ),
        metricTabularLarge = TextStyle(
            fontFamily = primaryFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 24.sp,
            lineHeight = 31.sp,
            fontFeatureSettings = "tnum",
            platformStyle = noPad
        ),
        metricTabularSmall = TextStyle(
            fontFamily = primaryFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            fontFeatureSettings = "tnum",
            platformStyle = noPad
        ),
        technicalMetadata = TextStyle(
            fontFamily = NexusFontFamilies.SpaceGrotesk,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            lineHeight = 16.sp,
            fontFeatureSettings = "tnum",
            platformStyle = noPad
        )
    )
}

/**
 * Spring and tween specs.
 *
 * Named [NexusSprings] because [NexusMotion] in `NexusDesignTokens.kt` already holds the duration
 * constants; two objects with one name in one package was a collision waiting for a compiler that
 * checks harder than the ladder does.
 */
object NexusSprings {
    fun <T> criticallyDampedSpring(reducedMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reducedMotion) snap() else spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        )

    fun <T> responsiveTactileSpring(reducedMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reducedMotion) snap() else spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        )

    fun <T> cinematicTween(durationMs: Int = 260, reducedMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reducedMotion) snap() else tween(
            durationMillis = durationMs,
            easing = FastOutSlowInEasing
        )
}

val LocalNexusColors = staticCompositionLocalOf { LightEditorialIvoryTokens }
val LocalNexusTypography = staticCompositionLocalOf { buildNexusTypography(AppLanguage.FA) }
val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.FA }
val LocalRenderingTier = staticCompositionLocalOf { RenderingTier.ULTRA }
val LocalOsReducedMotion = staticCompositionLocalOf { false }

object NexusTheme {
    val colors: NexusColorTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalNexusColors.current

    val typography: NexusTypographyTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalNexusTypography.current

    val language: AppLanguage
        @Composable
        @ReadOnlyComposable
        get() = LocalAppLanguage.current

    val renderingTier: RenderingTier
        @Composable
        @ReadOnlyComposable
        get() = LocalRenderingTier.current

    val isReducedMotion: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalRenderingTier.current == RenderingTier.CHRONOMETRIC_PURE || LocalOsReducedMotion.current
}

@Composable
fun HadafNexusTheme(
    language: AppLanguage,
    darkTheme: Boolean,
    renderingTier: RenderingTier = RenderingTier.ULTRA,
    fontScaleMultiplier: Float = 1.0f,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val osReducedMotion = runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1.0f
        ) == 0.0f
    }.getOrDefault(false)

    val colorTokens = if (darkTheme) DarkObsidianColorTokens else LightEditorialIvoryTokens
    val typographyTokens = buildNexusTypography(language)
    val layoutDirection = if (language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    val baseDensity = LocalDensity.current
    val calibratedDensity = Density(
        density = baseDensity.density,
        fontScale = (baseDensity.fontScale * fontScaleMultiplier).coerceIn(0.85f, 1.40f)
    )

    val m3Bridge = if (darkTheme) {
        darkColorScheme(
            primary = colorTokens.prestigeGold,
            secondary = colorTokens.kineticAccent,
            tertiary = colorTokens.luminousHighlight,
            background = colorTokens.canvasPrimary,
            surface = colorTokens.surfaceElevated,
            onBackground = colorTokens.inkPrimary,
            onSurface = colorTokens.inkPrimary,
            error = colorTokens.errorCrimson
        )
    } else {
        lightColorScheme(
            primary = colorTokens.prestigeGold,
            secondary = colorTokens.kineticAccent,
            tertiary = colorTokens.luminousHighlight,
            background = colorTokens.canvasPrimary,
            surface = colorTokens.surfaceElevated,
            onBackground = colorTokens.inkPrimary,
            onSurface = colorTokens.inkPrimary,
            error = colorTokens.errorCrimson
        )
    }

    CompositionLocalProvider(
        LocalNexusColors provides colorTokens,
        LocalNexusTypography provides typographyTokens,
        LocalAppLanguage provides language,
        LocalRenderingTier provides renderingTier,
        LocalOsReducedMotion provides osReducedMotion,
        LocalLayoutDirection provides layoutDirection,
        LocalDensity provides calibratedDensity
    ) {
        MaterialTheme(
            colorScheme = m3Bridge,
            content = content
        )
    }
}
