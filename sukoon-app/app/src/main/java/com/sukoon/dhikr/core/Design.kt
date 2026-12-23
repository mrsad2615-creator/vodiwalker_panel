package com.sukoon.dhikr.core

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * SUKOON design tokens — "Bespoke Cinematic Spiritual Luxury".
 * Obsidian depth, petrol-teal atmosphere, warm amber light, pearl typography.
 */
object SukoonPalette {
    // Foundations
    val Obsidian = Color(0xFF070A0D)
    val ObsidianSoft = Color(0xFF0B1116)
    val SurfaceDeep = Color(0xFF0F151B)
    val SurfaceRaised = Color(0xFF151D25)
    val SurfaceElevated = Color(0xFF1B2530)

    // Atmosphere
    val MidnightBlue = Color(0xFF101B2D)
    val MidnightBlueDeep = Color(0xFF0B1422)
    val PetrolTeal = Color(0xFF0E3B43)
    val PetrolTealBright = Color(0xFF14565F)
    val PetrolMist = Color(0xFF1E4E56)

    // Light
    val WarmAmber = Color(0xFFE8A33D)
    val WarmAmberBright = Color(0xFFF6C268)
    val WarmAmberSoft = Color(0xFFC98F3B)
    val RefinedCopper = Color(0xFFC97B4A)
    val RefinedCopperDeep = Color(0xFFA55F3B)

    // Ink
    val Pearl = Color(0xFFF3EFE7)
    val PearlDim = Color(0xFFD9D3C7)
    val TextMuted = Color(0xFF9AA7B0)
    val TextFaint = Color(0xFF66737D)
    val Divider = Color(0xFF223038)

    // States
    val Sage = Color(0xFF7FBF9E)
    val SageDeep = Color(0xFF2E4A3F)
    val Danger = Color(0xFFD9695C)
    val DangerDeep = Color(0xFF4A2723)
}

object Spacing {
    val xxs = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    val xxxl = 48.dp
}

object Radius {
    val sm = 12.dp
    val md = 20.dp
    val lg = 28.dp
    val xl = 36.dp
    val pill = 999.dp
}

/** Motion tokens. All durations in milliseconds. */
object Motion {
    const val instant = 120
    const val fast = 180
    const val base = 320
    const val slow = 560
    const val cinematic = 900

    /** Cubic-bezier emphasized easing (Material "emphasized"). */
    val emphasizedX1 = 0.2f
    val emphasizedY1 = 0.0f
    val emphasizedX2 = 0.0f
    val emphasizedY2 = 1.0f
}

/** How much animation the user allows. */
enum class MotionLevel { FULL, SUBTLE, REDUCED }

/** Bead material presets for the 3D tasbih. */
enum class BeadStyle(val id: String) { PEARL("pearl"), AMBER("amber"), TEAL("teal") }

/** Feedback intensity. */
enum class HapticLevel { OFF, LIGHT, MEDIUM }

/** Tactile sound design presets (synthesized at runtime — zero assets). */
enum class SoundStyle { OFF, SOFT, WOOD }
