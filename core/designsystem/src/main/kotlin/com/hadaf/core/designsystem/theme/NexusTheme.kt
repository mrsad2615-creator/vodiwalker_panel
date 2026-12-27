package com.hadaf.core.designsystem.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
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
 * HADAF v3.0 Atelier Raw Cashmere & Warm Velvet Palette Tokens.
 * Completely eliminates cold robotic neon-blue in favor of multi-layered raw linen,
 * porcelain silk, warm espresso-umber, and soft botanical-terracotta pigments.
 */
object NexusPalette {
    val ObsidianBlack = Color(0xFF161311)       // Warm Velvet Espresso (0% blue)
    val DeepViolet = Color(0xFF221E1B)          // Warm Umber Surface
    val ElectricViolet = Color(0xFF8B6A9F)      // Dusty Plum Mauve
    val SoftLavender = Color(0xFFC9B6D6)        // Soft Iris Mist
    val ChampagneGold = Color(0xFFC88B3E)       // Raw Honey Ochre
    val WarmIvory = Color(0xFFF4EFE6)           // Unbleached Raw Linen Canvas

    // Soft Raw Organic Signature Accents for the 4 Studios (Zero Neon Blue)
    val RawTerracotta = Color(0xFFD4725C)       // VISION — Warm Clay Terracotta
    val BotanicalSage = Color(0xFF548C73)       // TYPE   — Muted Botanical Sage
    val WarmHoneyOchre = Color(0xFFC88B3E)      // READ   — Raw Honey Ochre
    val DustyPlumMauve = Color(0xFF8B6A9F)      // BRAIN  — Dusty Mauve Plum

    // Semantic aliases preserved for cross-module binary/source compatibility
    val CryoIceBlue = RawTerracotta
    val LaserMint = BotanicalSage
    val AmberReadGold = WarmHoneyOchre
    val BrainRoyalViolet = DustyPlumMauve

    val DeepIndigo = Color(0xFF2B2521)
    val AnodizedGraphite = Color(0xFF2E2823)
    val DeepEspressoInk = Color(0xFF231E1A)
    val WarmParchmentElevated = Color(0xFFFCF9F4)
    val IvorySurfaceSecondary = Color(0xFFE9E1D4)

    // Semantic & Stroop Ink Test Colors
    val VerifiedEmerald = Color(0xFF548C73)
    val CautionAmber = Color(0xFFC88B3E)
    val GuardrailCrimson = Color(0xFFC95B50)
    val CrimsonLightMode = Color(0xFFB84A3E)

    val StroopRed = Color(0xFFD15249)
    val StroopBlue = Color(0xFF4E7D8E)          // Muted Mineral Slate-Teal (solely for Stroop ink test)
    val StroopGreen = Color(0xFF548C73)
    val StroopYellow = Color(0xFFD49B38)
}

/**
 * Bilingual numeral, unit, and protocol title formatter ensuring zero English leakage in Persian mode.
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

    fun exerciseTitle(rawExerciseId: String, language: AppLanguage): String {
        val ex = ExerciseId.fromId(rawExerciseId) ?: return rawExerciseId
        return HadafScientificCatalog.protocolFor(ex).name.resolve(language)
    }
}

@Immutable
data class NexusColorTokens(
    val isDark: Boolean,
    val canvasPrimary: Color,
    val surfaceElevated: Color,
    val surfaceRecessed: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val inkMuted: Color,
    val kineticAccent: Color,
    val luminousHighlight: Color,
    val prestigeGold: Color,
    val specularEdgeTop: Color,
    val specularEdgeBottom: Color,
    val errorCrimson: Color,
    val verifiedMint: Color
) {
    fun specularBorderBrush(): Brush = Brush.linearGradient(
        colors = listOf(specularEdgeTop, specularEdgeBottom)
    )

    fun accentForLab(lab: LaboratoryId): Color = when (lab) {
        LaboratoryId.VISION -> if (isDark) Color(0xFFE0826B) else NexusPalette.RawTerracotta
        LaboratoryId.TYPE -> if (isDark) Color(0xFF6DA68C) else NexusPalette.BotanicalSage
        LaboratoryId.READ -> if (isDark) Color(0xFFDBA258) else NexusPalette.WarmHoneyOchre
        LaboratoryId.BRAIN -> if (isDark) Color(0xFFA485B8) else NexusPalette.DustyPlumMauve
    }

    fun secondaryForLab(lab: LaboratoryId): Color = when (lab) {
        LaboratoryId.VISION -> Color(0xFFE69A86)
        LaboratoryId.TYPE -> Color(0xFF83B8A0)
        LaboratoryId.READ -> Color(0xFFE5B675)
        LaboratoryId.BRAIN -> Color(0xFFBCA0CE)
    }
}

val DarkObsidianColorTokens = NexusColorTokens(
    isDark = true,
    canvasPrimary = Color(0xFF161311),
    surfaceElevated = Color(0xFF221E1B),
    surfaceRecessed = Color(0xFF110E0C),
    inkPrimary = Color(0xFFF5EFE6),
    inkSecondary = Color(0xFFBFB3A6),
    inkMuted = Color(0xFF8C8074),
    kineticAccent = Color(0xFFE0826B),
    luminousHighlight = Color(0xFF6DA68C),
    prestigeGold = Color(0xFFDBA258),
    specularEdgeTop = Color(0x38F5EFE6),
    specularEdgeBottom = Color(0x14BFB3A6),
    errorCrimson = NexusPalette.GuardrailCrimson,
    verifiedMint = Color(0xFF6DA68C)
)

val LightEditorialIvoryTokens = NexusColorTokens(
    isDark = false,
    canvasPrimary = Color(0xFFF4EFE6),
    surfaceElevated = Color(0xFFFCF9F4),
    surfaceRecessed = Color(0xFFE9E1D4),
    inkPrimary = Color(0xFF231E1A),
    inkSecondary = Color(0xFF665B50),
    inkMuted = Color(0xFF94877A),
    kineticAccent = NexusPalette.RawTerracotta,
    luminousHighlight = NexusPalette.BotanicalSage,
    prestigeGold = NexusPalette.WarmHoneyOchre,
    specularEdgeTop = Color(0xCCFFFFFF),
    specularEdgeBottom = Color(0x28231E1A),
    errorCrimson = NexusPalette.CrimsonLightMode,
    verifiedMint = NexusPalette.BotanicalSage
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
    val editorialDisplay: TextStyle,
    val titleLarge: TextStyle,
    val titleMedium: TextStyle,
    val bodyPrimary: TextStyle,
    val bodyReading: TextStyle,
    val captionLabel: TextStyle,
    val metricTabularLarge: TextStyle,
    val metricTabularSmall: TextStyle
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
        editorialDisplay = TextStyle(
            fontFamily = editorialFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 24.sp,
            lineHeight = 34.sp,
            platformStyle = noPad
        ),
        titleLarge = TextStyle(
            fontFamily = primaryFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 19.sp,
            lineHeight = 28.sp,
            platformStyle = noPad
        ),
        titleMedium = TextStyle(
            fontFamily = primaryFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
            lineHeight = 24.sp,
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
            lineHeight = 32.sp,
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
        )
    )
}

object NexusMotion {
    fun <T> criticallyDampedSpring(): FiniteAnimationSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    fun <T> responsiveTactileSpring(): FiniteAnimationSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMedium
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
            primary = colorTokens.kineticAccent,
            secondary = colorTokens.prestigeGold,
            tertiary = colorTokens.luminousHighlight,
            background = colorTokens.canvasPrimary,
            surface = colorTokens.surfaceElevated,
            onBackground = colorTokens.inkPrimary,
            onSurface = colorTokens.inkPrimary,
            error = colorTokens.errorCrimson
        )
    } else {
        lightColorScheme(
            primary = colorTokens.kineticAccent,
            secondary = colorTokens.prestigeGold,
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
