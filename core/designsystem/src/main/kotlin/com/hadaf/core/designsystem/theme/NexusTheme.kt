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
import com.hadaf.domain.psychometrics.model.AppLanguage
import com.hadaf.domain.psychometrics.model.LaboratoryId
import com.hadaf.domain.psychometrics.model.RenderingTier

/**
 * Strictly enforced NEXUS CORE Palette Tokens (Section 7.1).
 */
object NexusPalette {
    val ObsidianBlack = Color(0xFF090911)
    val DeepViolet = Color(0xFF171326)
    val ElectricViolet = Color(0xFF7546F5)
    val SoftLavender = Color(0xFFB99AFF)
    val ChampagneGold = Color(0xFFD8B66E)
    val WarmIvory = Color(0xFFF1E8D6)

    // Laboratory Signature Accents
    val CryoIceBlue = Color(0xFF38BDF8)
    val DeepIndigo = Color(0xFF131A38)
    val AnodizedGraphite = Color(0xFF1E1E2A)
    val LaserMint = Color(0xFF2DD4BF)
    val DeepEspressoInk = Color(0xFF1A1412)
    val WarmParchmentElevated = Color(0xFFF9F4EA)
    val IvorySurfaceSecondary = Color(0xFFE7DCC6)

    // Semantic High-Contrast Diagnostic Colors (WCAG 2.2 AAA calibrated)
    val VerifiedEmerald = Color(0xFF34D399)
    val CautionAmber = Color(0xFFF59E0B)
    val GuardrailCrimson = Color(0xFFF87171)
    val CrimsonLightMode = Color(0xFFB91C1C)
}

/**
 * Atmospheric Lighting Model Tokens (distinct Dark Obsidian vs Light Warm Ivory physics).
 */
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
        LaboratoryId.VISION -> if (isDark) NexusPalette.CryoIceBlue else Color(0xFF0369A1)
        LaboratoryId.TYPE -> NexusPalette.ElectricViolet
        LaboratoryId.READ -> if (isDark) NexusPalette.ChampagneGold else Color(0xFF92600E)
        LaboratoryId.BRAIN -> if (isDark) NexusPalette.ChampagneGold else NexusPalette.ElectricViolet
    }

    fun secondaryForLab(lab: LaboratoryId): Color = when (lab) {
        LaboratoryId.VISION -> NexusPalette.ElectricViolet
        LaboratoryId.TYPE -> if (isDark) NexusPalette.LaserMint else Color(0xFF0F766E)
        LaboratoryId.READ -> if (isDark) NexusPalette.WarmIvory else NexusPalette.DeepEspressoInk
        LaboratoryId.BRAIN -> if (isDark) NexusPalette.SoftLavender else Color(0xFF5B21B6)
    }
}

val DarkObsidianColorTokens = NexusColorTokens(
    isDark = true,
    canvasPrimary = NexusPalette.ObsidianBlack,
    surfaceElevated = NexusPalette.DeepViolet,
    surfaceRecessed = Color(0xFF100E1B),
    inkPrimary = Color(0xFFF7F5FF),
    inkSecondary = Color(0xFFD0C8E8),
    inkMuted = Color(0xFF8E85AB),
    kineticAccent = NexusPalette.ElectricViolet,
    luminousHighlight = NexusPalette.SoftLavender,
    prestigeGold = NexusPalette.ChampagneGold,
    specularEdgeTop = Color(0x47B99AFF),
    specularEdgeBottom = Color(0x1FD8B66E),
    errorCrimson = NexusPalette.GuardrailCrimson,
    verifiedMint = NexusPalette.LaserMint
)

val LightEditorialIvoryTokens = NexusColorTokens(
    isDark = false,
    canvasPrimary = NexusPalette.WarmIvory,
    surfaceElevated = NexusPalette.WarmParchmentElevated,
    surfaceRecessed = NexusPalette.IvorySurfaceSecondary,
    inkPrimary = NexusPalette.DeepEspressoInk,
    inkSecondary = Color(0xFF423630),
    inkMuted = Color(0xFF6E5E54),
    kineticAccent = Color(0xFF5B2EF0),
    luminousHighlight = Color(0xFF7546F5),
    prestigeGold = Color(0xFF8F6214),
    specularEdgeTop = Color(0x66FFFFFF),
    specularEdgeBottom = Color(0x388F6214),
    errorCrimson = Color(0xFFB91C1C),
    verifiedMint = Color(0xFF0F766E)
)

/**
 * Bundled Local Font Families:
 * - Vazirmatn (Persian RTL primary)
 * - Space Grotesk (English geometric & `tnum` tabular numerals)
 * - Fraunces (Editorial scientific headers & reading titles)
 */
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
            fontSize = 28.sp,
            lineHeight = 38.sp,
            platformStyle = noPad
        ),
        titleLarge = TextStyle(
            fontFamily = primaryFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 21.sp,
            lineHeight = 30.sp,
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
            lineHeight = 22.sp,
            platformStyle = noPad
        ),
        bodyReading = TextStyle(
            fontFamily = primaryFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 18.sp,
            lineHeight = 28.sp, // >1.5x optimal reading line-height multiplier
            platformStyle = noPad
        ),
        captionLabel = TextStyle(
            fontFamily = primaryFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            platformStyle = noPad
        ),
        metricTabularLarge = TextStyle(
            fontFamily = NexusFontFamilies.SpaceGrotesk,
            fontWeight = FontWeight.Bold,
            fontSize = 26.sp,
            lineHeight = 32.sp,
            fontFeatureSettings = "tnum",
            platformStyle = noPad
        ),
        metricTabularSmall = TextStyle(
            fontFamily = NexusFontFamilies.SpaceGrotesk,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontFeatureSettings = "tnum",
            platformStyle = noPad
        )
    )
}

/**
 * Critically Damped Spring Physics — linear interpolations are strictly banned (Section 7.3).
 */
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
val LocalNexusTypography = staticCompositionLocalOf { buildNexusTypography(AppLanguage.EN) }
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
