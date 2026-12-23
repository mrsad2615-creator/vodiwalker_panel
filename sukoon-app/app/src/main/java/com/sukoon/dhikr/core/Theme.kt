package com.sukoon.dhikr.core

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import com.sukoon.dhikr.R

/**
 * Typography: Cormorant Garamond for display, Cinzel for the wordmark,
 * Vazirmatn for UI/body (Persian + Latin), Amiri for Arabic dhikr text.
 */
object SukoonType {
    val Display = FontFamily(Font(R.font.cormorant_garamond))
    val Wordmark = FontFamily(Font(R.font.cinzel))
    val Body = FontFamily(Font(R.font.vazirmatn))
    val Arabic = FontFamily(
        Font(R.font.amiri_regular, FontWeight.Normal),
        Font(R.font.amiri_bold, FontWeight.Bold),
    )
}

/** The full SUKOON surface colors beyond Material's slots. */
data class SukoonSurfaces(
    val deep: Color,
    val raised: Color,
    val elevated: Color,
    val glow: Color,
    val glowSoft: Color,
    val accent: Color,
    val accentBright: Color,
    val copper: Color,
    val onAccent: Color,
    val textMuted: Color,
    val textFaint: Color,
    val divider: Color,
    val success: Color,
    val danger: Color,
)

val LocalSukoonSurfaces = compositionLocalOf {
    SukoonSurfaces(
        deep = SukoonPalette.ObsidianSoft,
        raised = SukoonPalette.SurfaceRaised,
        elevated = SukoonPalette.SurfaceElevated,
        glow = SukoonPalette.WarmAmber,
        glowSoft = SukoonPalette.WarmAmberSoft,
        accent = SukoonPalette.WarmAmber,
        accentBright = SukoonPalette.WarmAmberBright,
        copper = SukoonPalette.RefinedCopper,
        onAccent = Color(0xFF201404),
        textMuted = SukoonPalette.TextMuted,
        textFaint = SukoonPalette.TextFaint,
        divider = SukoonPalette.Divider,
        success = SukoonPalette.Sage,
        danger = SukoonPalette.Danger,
    )
}

private val SukoonDarkColors = darkColorScheme(
    primary = SukoonPalette.WarmAmber,
    onPrimary = Color(0xFF201404),
    primaryContainer = SukoonPalette.WarmAmberSoft,
    onPrimaryContainer = Color(0xFF2A1B06),
    secondary = SukoonPalette.RefinedCopper,
    onSecondary = Color(0xFF231207),
    secondaryContainer = SukoonPalette.RefinedCopperDeep,
    onSecondaryContainer = Color(0xFFF6E4D4),
    tertiary = SukoonPalette.PetrolTealBright,
    onTertiary = Color(0xFFDFF2F4),
    tertiaryContainer = SukoonPalette.PetrolTeal,
    onTertiaryContainer = Color(0xFFCBE7EA),
    background = SukoonPalette.Obsidian,
    onBackground = SukoonPalette.Pearl,
    surface = SukoonPalette.ObsidianSoft,
    onSurface = SukoonPalette.Pearl,
    surfaceVariant = SukoonPalette.SurfaceRaised,
    onSurfaceVariant = SukoonPalette.PearlDim,
    outline = SukoonPalette.Divider,
    outlineVariant = Color(0xFF1A252D),
    error = SukoonPalette.Danger,
    onError = Color(0xFF2A0F0B),
    scrim = Color(0xCC05070A),
)

/**
 * SUKOON theme. Dark is the primary art direction — the app keeps one coherent
 * cinematic appearance for absolute visual consistency.
 */
@Composable
fun SukoonTheme(content: @Composable () -> Unit) {
    val surfaces = LocalSukoonSurfaces.current
    CompositionLocalProvider(LocalSukoonSurfaces provides surfaces) {
        MaterialTheme(
            colorScheme = SukoonDarkColors,
            content = content,
        )
    }
}
