package io.github.immaghzbad.aetherst.shared.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Flagship design tokens for AetherST.
 *
 * These extend [AppPalette] with the richer, gradient-driven palette used by the
 * "glass + aurora" visual language: deep navy bases, translucent glass surfaces,
 * state-coloured gradients and a consistent corner-radius scale.
 *
 * Everything here is a plain constant so it is safe to reference from both
 * composable and non-composable code (e.g. modifier factories).
 */
object Design {
    // ---- Brand / state colours -------------------------------------------------
    val accent: Color = Color(0xFF0A84FF)
    val indigo: Color = Color(0xFF5E5CE6)
    val violet: Color = Color(0xFFBF5AF2)
    val mint: Color = Color(0xFF00C7BE)
    val green: Color = Color(0xFF30D158)
    val greenDeep: Color = Color(0xFF1DA35A)
    val amber: Color = Color(0xFFFFB340)
    val orange: Color = Color(0xFFFF7A1A)
    val red: Color = Color(0xFFFF453A)
    val crimson: Color = Color(0xFFD7263D)
    val white: Color = Color(0xFFFFFFFF)

    // ---- Surfaces --------------------------------------------------------------
    /** Top of the app background gradient (deep navy). */
    val baseTop: Color = Color(0xFF0C1020)
    /** Bottom of the app background gradient (near-black). */
    val baseBottom: Color = Color(0xFF04050A)
    /** Translucent glass surface used by cards (~90% opaque). */
    val glassFill: Color = Color(0xE61A1D2A)
    /** Slightly more opaque glass for cards that sit on top of other cards. */
    val glassFillStrong: Color = Color(0xF21A1D2A)
    /** Hairline border at the top-left of a glass card (18% white). */
    val glassBorder: Color = Color(0x2EFFFFFF)
    /** Hairline border at the bottom-right of a glass card (4% white). */
    val glassBorderSoft: Color = Color(0x0AFFFFFF)
    /** Dark inset used for grouped rows inside a glass card. */
    val inset: Color = Color(0x1AFFFFFF)
    /** Dark end of the connect-switch track while idle. */
    val trackIdle: Color = Color(0xFF1C1C22)

    // ---- Gradients -------------------------------------------------------------
    val brandGradient: List<Color> = listOf(accent, indigo, violet)
    val accentGradient: List<Color> = listOf(accent, indigo)
    val connectedGradient: List<Color> = listOf(green, mint)
    val warningGradient: List<Color> = listOf(amber, orange)
    val dangerGradient: List<Color> = listOf(red, crimson)

    // ---- Shape scale -----------------------------------------------------------
    val radiusSm: Dp = 12.dp
    val radiusMd: Dp = 16.dp
    val radiusLg: Dp = 22.dp
    val radiusXl: Dp = 28.dp
}
