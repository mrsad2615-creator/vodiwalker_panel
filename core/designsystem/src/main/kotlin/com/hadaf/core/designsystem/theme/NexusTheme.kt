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
 * NEXUS v2.0 Flagship Palette Tokens — Distinct Domain Signatures & High-Contrast Carbon/Ivory Surfaces.
 */
object NexusPalette {
    val ObsidianBlack = Color(0xFF07090F)
    val DeepViolet = Color(0xFF111624)
    val ElectricViolet = Color(0xFFA855F7)
    val SoftLavender = Color(0xFFC4B5FD)
    val ChampagneGold = Color(0xFFF59E0B)
    val WarmIvory = Color(0xFFF6F4EE)

    // Distinct Signature Accents for the 4 Laboratories
    val CryoIceBlue = Color(0xFF38BDF8)     // VISION
    val LaserMint = Color(0xFF10B981)       // TYPE
    val AmberReadGold = Color(0xFFF59E0B)   // READ
    val BrainRoyalViolet = Color(0xFFA855F7)// BRAIN

    val DeepIndigo = Color(0xFF131A38)
    val AnodizedGraphite = Color(0xFF1A2032)
    val DeepEspressoInk = Color(0xFF111520)
    val WarmParchmentElevated = Color(0xFFFFFFFF)
    val IvorySurfaceSecondary = Color(0xFFECE9E0)

    // Stroop & Semantic High-Contrast Diagnostic Colors
    val VerifiedEmerald = Color(0xFF10B981)
    val CautionAmber = Color(0xFFF59E0B)
    val GuardrailCrimson = Color(0xFFF43F5E)
    val CrimsonLightMode = Color(0xFFDC2626)

    val StroopRed = Color(0xFFEF4444)
    val StroopBlue = Color(0xFF38BDF8)
    val StroopGreen = Color(0xFF10B981)
    val StroopYellow = Color(0xFFFACC15)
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
        LaboratoryId.VISION -> if (isDark) NexusPalette.CryoIceBlue else Color(0xFF0284C7)
        LaboratoryId.TYPE -> if (isDark) NexusPalette.LaserMint else Color(0xFF059669)
        LaboratoryId.READ -> if (isDark) NexusPalette.AmberReadGold else Color(0xFFD97706)
        LaboratoryId.BRAIN -> if (isDark) NexusPalette.BrainRoyalViolet else Color(0xFF7C3AED)
    }

    fun secondaryForLab(lab: LaboratoryId): Color = when (lab) {
        LaboratoryId.VISION -> Color(0xFF0EA5E9)
        LaboratoryId.TYPE -> Color(0xFF34D399)
        LaboratoryId.READ -> Color(0xFFFBBF24)
        LaboratoryId.BRAIN -> Color(0xFFC084FC)
    }
}

val DarkObsidianColorTokens = NexusColorTokens(
    isDark = true,
    canvasPrimary = Color(0xFF07090F),
    surfaceElevated = Color(0xFF111624),
    surfaceRecessed = Color(0xFF0B0E18),
    inkPrimary = Color(0xFFF8FAFC),
    inkSecondary = Color(0xFFCBD5E1),
    inkMuted = Color(0xFF94A3B8),
    kineticAccent = Color(0xFF6366F1),
    luminousHighlight = Color(0xFF38BDF8),
    prestigeGold = Color(0xFFF59E0B),
    specularEdgeTop = Color(0x3894A3B8),
    specularEdgeBottom = Color(0x1494A3B8),
    errorCrimson = NexusPalette.GuardrailCrimson,
    verifiedMint = NexusPalette.LaserMint
)

val LightEditorialIvoryTokens = NexusColorTokens(
    isDark = false,
    canvasPrimary = NexusPalette.WarmIvory,
    surfaceElevated = NexusPalette.WarmParchmentElevated,
    surfaceRecessed = NexusPalette.IvorySurfaceSecondary,
    inkPrimary = NexusPalette.DeepEspressoInk,
    inkSecondary = Color(0xFF334155),
    inkMuted = Color(0xFF64748B),
    kineticAccent = Color(0xFF4F46E5),
    luminousHighlight = Color(0xFF0284C7),
    prestigeGold = Color(0xFFD97706),
    specularEdgeTop = Color(0x260F172A),
    specularEdgeBottom = Color(0x120F172A),
    errorCrimson = Color(0xFFDC2626),
    verifiedMint = Color(0xFF059669)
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

val LocalNexusColors = staticCompositionLocalOf { DarkObsidianColorTokens }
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
