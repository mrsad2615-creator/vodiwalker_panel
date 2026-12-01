package ir.hadaf.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * The HADAF palette.
 *
 * These are the only colour values allowed in the application. A composable that needs a colour
 * takes it from [HadafColors], which is provided by the theme. Hard-coded hex values inside a
 * screen are a review defect, because they break the light theme.
 */
object Palette {
    val ObsidianBlack = Color(0xFF090911)
    val DeepViolet = Color(0xFF171326)
    val ElectricViolet = Color(0xFF7546F5)
    val SoftLavender = Color(0xFFB99AFF)
    val ChampagneGold = Color(0xFFD8B66E)
    val WarmIvory = Color(0xFFF1E8D6)
    val Graphite = Color(0xFF23202E)
    val IceBlue = Color(0xFF8FD8F5)

    // Tints used only for borders, dividers, and chart grids. Never for text.
    val VioletLine = Color(0xFF3A2E5C)
    val VioletLineSoft = Color(0xFF2A2140)
    val IvoryMuted = Color(0xFFB8AE9B)
    val SlateMuted = Color(0xFF8C8698)
}

/**
 * The semantic colours that the theme provides.
 *
 * Both themes implement this interface. A screen never reads [Palette] directly; it reads the
 * values from [HadafTheme.colors]. That indirection is the reason the light theme can have its own
 * hierarchy instead of an inverted copy of the dark theme.
 */
data class HadafColors(
    val background: Color,
    val surface: Color,
    val surfaceRaised: Color,
    val border: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val accent: Color,
    val accentSoft: Color,
    val gold: Color,
    val onAccent: Color,
    val success: Color,
    val warning: Color,
    val error: Color,
    val chartGrid: Color,
    val visionA: Color,
    val visionB: Color,
    val typeA: Color,
    val typeB: Color,
    val readA: Color,
    val readB: Color,
    val brainA: Color,
    val brainB: Color,
)

/**
 * Premium Dark: an obsidian field, violet light, and one gold note.
 *
 * The dark theme is not a black theme. The background is a very dark violet-black so that the
 * electric violet has something to sit on, and the raised surfaces step up in small increments so a
 * card is visible without a shadow.
 */
val DarkHadafColors = HadafColors(
    background = Palette.ObsidianBlack,
    surface = Color(0xFF11101A),
    surfaceRaised = Palette.DeepViolet,
    border = Palette.VioletLine,
    textPrimary = Palette.WarmIvory,
    textSecondary = Color(0xFFC9C2D6),
    textTertiary = Palette.SlateMuted,
    accent = Palette.ElectricViolet,
    accentSoft = Palette.SoftLavender,
    gold = Palette.ChampagneGold,
    onAccent = Color(0xFFFBFAFF),
    success = Color(0xFF69D6A5),
    warning = Color(0xFFE9BE72),
    error = Color(0xFFF58A8A),
    chartGrid = Palette.VioletLineSoft,
    visionA = Palette.IceBlue,
    visionB = Palette.SoftLavender,
    typeA = Palette.ElectricViolet,
    typeB = Color(0xFFB7B2C4),
    readA = Palette.WarmIvory,
    readB = Palette.ChampagneGold,
    brainA = Color(0xFF9A6DFF),
    brainB = Palette.ChampagneGold,
)

/**
 * Premium Light: warm paper, ink typography, and violet used sparingly.
 *
 * The light theme is designed from the paper outward. The surface is a warm ivory instead of pure
 * white, because pure white against a dark phone bezel is uncomfortable to read for long sessions,
 * and the gold is darkened so that it still passes contrast on ivory.
 */
val LightHadafColors = HadafColors(
    background = Color(0xFFF6F1E7),
    surface = Color(0xFFFDFBF6),
    surfaceRaised = Color(0xFFFFFFFF),
    border = Color(0xFFDED5C4),
    textPrimary = Color(0xFF14121C),
    textSecondary = Color(0xFF4A4557),
    textTertiary = Color(0xFF6E6879),
    accent = Color(0xFF5B31D6),
    accentSoft = Color(0xFF7B57E8),
    gold = Color(0xFF8A6A2A),
    onAccent = Color(0xFFFBFAFF),
    success = Color(0xFF1F7A55),
    warning = Color(0xFF8A5A00),
    error = Color(0xFFA32323),
    chartGrid = Color(0xFFE7DFD0),
    visionA = Color(0xFF1F6E8C),
    visionB = Color(0xFF5B31D6),
    typeA = Color(0xFF5B31D6),
    typeB = Color(0xFF3D3849),
    readA = Color(0xFF3B3226),
    readB = Color(0xFF8A6A2A),
    brainA = Color(0xFF6A34C9),
    brainB = Color(0xFF8A6A2A),
)
