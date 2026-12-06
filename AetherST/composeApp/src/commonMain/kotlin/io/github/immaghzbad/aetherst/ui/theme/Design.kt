package io.github.immaghzbad.aetherst.shared.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Flagship design tokens for AetherST — "matte graphite".
 *
 * A calm, masculine dark palette: opaque graphite surfaces, hairline borders,
 * one steel-blue accent, muted state colours. No translucency, no neon, no
 * gradients on chrome — the few gradients left are state fills (connect track),
 * everything else is flat.
 *
 * Everything here is a plain constant so it is safe to reference from both
 * composable and non-composable code (e.g. modifier factories).
 */
object Design {
    // ---- Brand / state colours (muted) ----------------------------------------

    /** Primary accent — steel blue. Used for selected pills, chips, nav button. */
    val accent: Color = Color(0xFF4A8CF7)
    /** Darker accent for filled/selected surfaces where text sits on top. */
    val accentDeep: Color = Color(0xFF2F6FDB)
    val green: Color = Color(0xFF3CCF7A)
    val greenDeep: Color = Color(0xFF2FA866)
    val amber: Color = Color(0xFFF2B544)
    val orange: Color = Color(0xFFE8863A)
    val red: Color = Color(0xFFE5484D)
    val crimson: Color = Color(0xFFC2373C)
    val white: Color = Color(0xFFF3F4F6)
    val secondaryText: Color = Color(0xFF9A9CA6)
    /** Neutral slate kept for the ambient background only. */
    val indigo: Color = Color(0xFF33405A)
    val violet: Color = Color(0xFF3A4A66)
    val mint: Color = Color(0xFF2FB77A)

    // ---- Surfaces (opaque, matte) ---------------------------------------------

    /** Top of the app background gradient (graphite). */
    val baseTop: Color = Color(0xFF101216)
    /** Bottom of the app background gradient (near-black). */
    val baseBottom: Color = Color(0xFF07080A)
    /** Card surface. */
    val surface: Color = Color(0xFF171A20)
    /** Raised / nested surface (cards on cards, segmented controls). */
    val surfaceHigh: Color = Color(0xFF1F232B)
    /** Etched well inside a card (insets, pills on the background). */
    val inset: Color = Color(0xFF13161B)
    /** Hairline border for cards and chips (10% white). */
    val border: Color = Color(0x1AFFFFFF)
    /** Fainter hairline (6% white). */
    val borderSoft: Color = Color(0x0FFFFFFF)
    /** Connect-switch track while idle. */
    val trackIdle: Color = Color(0xFF1B1E25)

    // ---- Glass & volumetric depth (v5) ----------------------------------------

    /** Translucent card fill: the volumetric backdrop shows through, so panels read as glass. */
    val glassTint: Color = Color(0xC2171A20)
    /** Denser translucent fill for panels that sit on other panels. */
    val glassTintStrong: Color = Color(0xE6171A20)
    /** Light caught on the top edge of a glass panel. */
    val edgeLight: Color = Color(0x2EFFFFFF)
    /** Gradient hairline for glass edges — bright at the top-left. */
    val glassEdgeTop: Color = Color(0x33FFFFFF)
    /** Gradient hairline for glass edges — faint at the bottom-right. */
    val glassEdgeBottom: Color = Color(0x0AFFFFFF)
    /** Soft light sources behind the panels (all in the graphite family, one accent hue). */
    val orbAccent: Color = Color(0xFF3B6FD9)
    val orbSlate: Color = Color(0xFF2B3650)
    val orbPlum: Color = Color(0xFF3A3450)

    // ---- Legacy aliases (so existing call sites keep compiling) ---------------
    val glassFill: Color = glassTint
    val glassFillStrong: Color = glassTintStrong
    val glassBorder: Color = border
    val glassBorderSoft: Color = borderSoft

    // ---- Gradients (only used for state fills) --------------------------------
    val brandGradient: List<Color> = listOf(accent, accentDeep)
    val accentGradient: List<Color> = listOf(accent, accentDeep)
    val connectedGradient: List<Color> = listOf(green, mint)
    val warningGradient: List<Color> = listOf(amber, orange)
    val dangerGradient: List<Color> = listOf(red, crimson)

    // ---- Shape scale -----------------------------------------------------------
    val radiusSm: Dp = 12.dp
    val radiusMd: Dp = 16.dp
    val radiusLg: Dp = 20.dp
    val radiusXl: Dp = 24.dp
}
