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
import com.hadaf.core.designsystem.R
import com.hadaf.domain.psychometrics.catalog.HadafScientificCatalog
import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.ExerciseId
import com.hadaf.domain.psychometrics.model.LaboratoryId
import com.hadaf.domain.psychometrics.model.RenderingTier
import java.util.Locale

/**
 * NEXUS CORE v4.0 — Cinematic Scientific Luxury Palette & Material Tokens.
 * Dual flagship palettes:
 *  1) OBSIDIAN (Dark): Deep Obsidian Black, Layered Charcoal/Graphite, Champagne Gold.
 *  2) WARM EDITORIAL IVORY (Light): Warm Ivory, Porcelain Matte, Espresso Ink, Burnished Champagne.
 */
object NexusPalette {
    val ObsidianBlack = Color(0xFF0C0B0A)
    val LayeredCharcoal = Color(0xFF151412)
    val ControlledGraphite = Color(0xFF1E1C19)
    val FrostedObsidianGlass = Color(0xE025221E)

    val ChampagneGold = Color(0xFFD8B572)
    val BurnishedChampagne = Color(0xFFB5853B)
    val WarmIvory = Color(0xFFF5F0E6)
    val PorcelainMatte = Color(0xFFFCF9F3)
    val PureAlabaster = Color(0xFFFFFFFF)
    val IvorySurfaceSecondary = Color(0xFFEAE2D4)
    val DeepEspressoInk = Color(0xFF1E1A17)

    // Four Distinct Laboratory Identities (Zero Cheap Neon Blue)
    val RawTerracotta = Color(0xFFD9775B)       // LAB 01: VISION — Precision Aperture Coral-Terracotta
    val BotanicalSage = Color(0xFF569478)       // LAB 02: TYPE   — Kinetic Jade Sage
    val WarmHoneyOchre = Color(0xFFD49B49)      // LAB 03: READ   — Editorial Focus Ochre-Champagne
    val DustyPlumMauve = Color(0xFF9876B0)      // LAB 04: BRAIN  — Cognitive Amethyst Mauve

    // Preserved cross-module semantic aliases
    val DeepViolet = ControlledGraphite
    val ElectricViolet = DustyPlumMauve
    val SoftLavender = Color(0xFFCBBAD9)
    val CryoIceBlue = RawTerracotta
    val LaserMint = BotanicalSage
    val AmberReadGold = WarmHoneyOchre
    val BrainRoyalViolet = DustyPlumMauve
    val DeepIndigo = Color(0xFF26221E)
    val AnodizedGraphite = ControlledGraphite
    val WarmParchmentElevated = PorcelainMatte

    // Verification & Diagnostic Pigments
    val VerifiedEmerald = Color(0xFF569478)
    val CautionAmber = Color(0xFFD49B49)
    val GuardrailCrimson = Color(0xFFCE5A50)
    val CrimsonLightMode = Color(0xFFB6453B)

    // Stroop Ink Test Stimuli (Psychometric Task Colors Only)
    val StroopRed = Color(0xFFD15249)
    val StroopBlue = Color(0xFF4E7D8E)
    val StroopGreen = Color(0xFF548C73)
    val StroopYellow = Color(0xFFD49B38)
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
    fun specularBorderBrush(): Brush = Brush.linearGradient(
        colors = listOf(specularEdgeTop, specularEdgeBottom)
    )

    fun champagneMetallicBrush(): Brush = Brush.linearGradient(
        colors = listOf(
            prestigeGold.copy(alpha = 0.65f),
            metallicBorder,
            prestigeGold.copy(alpha = 0.25f)
        )
    )

    fun accentForLab(lab: LaboratoryId): Color = when (lab) {
        LaboratoryId.VISION -> if (isDark) Color(0xFFE3866B) else Color(0xFFC66247)
        LaboratoryId.TYPE -> if (isDark) Color(0xFF6BA88C) else Color(0xFF428065)
        LaboratoryId.READ -> if (isDark) Color(0xFFDFAC5E) else Color(0xFFB57D2C)
        LaboratoryId.BRAIN -> if (isDark) Color(0xFFAC8CC4) else Color(0xFF7D5C96)
    }

    fun secondaryForLab(lab: LaboratoryId): Color = when (lab) {
        LaboratoryId.VISION -> Color(0xFFEDA38D)
        LaboratoryId.TYPE -> Color(0xFF88BEA5)
        LaboratoryId.READ -> Color(0xFFEAC282)
        LaboratoryId.BRAIN -> Color(0xFFC5ABD9)
    }
}

val DarkObsidianColorTokens = NexusColorTokens(
    isDark = true,
    canvasPrimary = NexusPalette.ObsidianBlack,
    surfaceMatte = NexusPalette.LayeredCharcoal,
    surfaceElevated = NexusPalette.ControlledGraphite,
    surfaceRecessed = Color(0xFF080706),
    surfaceFrostedGlass = NexusPalette.FrostedObsidianGlass,
    inkPrimary = Color(0xFFF6F2EA),
    inkSecondary = Color(0xFFC2B9AD),
    inkMuted = Color(0xFF8A8176),
    kineticAccent = Color(0xFFE3866B),
    luminousHighlight = Color(0xFF6BA88C),
    prestigeGold = NexusPalette.ChampagneGold,
    metallicBorder = Color(0xFF3A342D),
    specularEdgeTop = Color(0x42F6F2EA),
    specularEdgeBottom = Color(0x168A8176),
    errorCrimson = NexusPalette.GuardrailCrimson,
    verifiedMint = Color(0xFF6BA88C)
)

val LightEditorialIvoryTokens = NexusColorTokens(
    isDark = false,
    canvasPrimary = NexusPalette.WarmIvory,
    surfaceMatte = NexusPalette.PorcelainMatte,
    surfaceElevated = NexusPalette.PureAlabaster,
    surfaceRecessed = NexusPalette.IvorySurfaceSecondary,
    surfaceFrostedGlass = Color(0xEBFCF9F3),
    inkPrimary = NexusPalette.DeepEspressoInk,
    inkSecondary = Color(0xFF5C5248),
    inkMuted = Color(0xFF8C8073),
    kineticAccent = Color(0xFFC66247),
    luminousHighlight = Color(0xFF428065),
    prestigeGold = NexusPalette.BurnishedChampagne,
    metallicBorder = Color(0xFFDAD0C0),
    specularEdgeTop = Color(0xE6FFFFFF),
    specularEdgeBottom = Color(0x241E1A17),
    errorCrimson = NexusPalette.CrimsonLightMode,
    verifiedMint = Color(0xFF428065)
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

object NexusMotion {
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
        get() = LocalRenderingTier.current == RenderingTier.CHRONOMETRIC_PURE
}

@Composable
fun HadafNexusTheme(
    language: AppLanguage,
    darkTheme: Boolean,
    renderingTier: RenderingTier = RenderingTier.ULTRA,
    fontScaleMultiplier: Float = 1.0f,
    content: @Composable () -> Unit
) {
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
        LocalLayoutDirection provides layoutDirection,
        LocalDensity provides calibratedDensity
    ) {
        MaterialTheme(
            colorScheme = m3Bridge,
            content = content
        )
    }
}
