package ir.hadaf.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import ir.hadaf.domain.model.Laboratory

/** The theme mode that the user selected. */
enum class ThemeMode(val id: String) {
    DARK("dark"),
    LIGHT("light"),
    SYSTEM("system"),
    ;

    companion object {
        fun fromId(id: String): ThemeMode = entries.firstOrNull { it.id == id } ?: DARK
    }
}

/**
 * Global design tokens that are not colours.
 *
 * Motion is a token, not a per-screen decision: the reduced-motion setting has to change every
 * animation at once, and a screen that hard-codes a 400 ms transition would ignore it.
 */
data class HadafMotion(
    val reduced: Boolean,
    val fastMillis: Int = if (reduced) 0 else 140,
    val mediumMillis: Int = if (reduced) 0 else 260,
    val slowMillis: Int = if (reduced) 0 else 420,
) {
    val scale: Float get() = if (reduced) 0f else 1f
}

/** Spacing scale. Every gap in the application is one of these values. */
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

/** The minimum touch target that HADAF accepts. WCAG 2.2 asks for 24 dp; HADAF uses 48 dp. */
val MinimumTouchTarget = 48.dp

val LocalHadafColors = staticCompositionLocalOf { DarkHadafColors }
val LocalHadafMotion = staticCompositionLocalOf { HadafMotion(reduced = false) }

/** Access to the semantic colours and the motion tokens from any composable. */
object HadafTheme {
    val colors: HadafColors
        @Composable get() = LocalHadafColors.current

    val motion: HadafMotion
        @Composable get() = LocalHadafMotion.current
}

private val HadafShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/**
 * The HADAF theme.
 *
 * Two independently designed colour sets are wrapped in one Material 3 colour scheme so that stock
 * Material components look correct without a per-component override.
 */
@Composable
fun HadafTheme(
    mode: ThemeMode = ThemeMode.DARK,
    reducedMotion: Boolean = false,
    content: @Composable () -> Unit,
) {
    val dark = when (mode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colors = if (dark) DarkHadafColors else LightHadafColors
    val scheme = if (dark) {
        darkColorScheme(
            primary = colors.accent,
            onPrimary = colors.onAccent,
            secondary = colors.accentSoft,
            onSecondary = colors.background,
            tertiary = colors.gold,
            background = colors.background,
            onBackground = colors.textPrimary,
            surface = colors.surface,
            onSurface = colors.textPrimary,
            surfaceVariant = colors.surfaceRaised,
            onSurfaceVariant = colors.textSecondary,
            outline = colors.border,
            error = colors.error,
        )
    } else {
        lightColorScheme(
            primary = colors.accent,
            onPrimary = colors.onAccent,
            secondary = colors.accentSoft,
            onSecondary = colors.onAccent,
            tertiary = colors.gold,
            background = colors.background,
            onBackground = colors.textPrimary,
            surface = colors.surface,
            onSurface = colors.textPrimary,
            surfaceVariant = colors.surfaceRaised,
            onSurfaceVariant = colors.textSecondary,
            outline = colors.border,
            error = colors.error,
        )
    }

    val motion = HadafMotion(reduced = reducedMotion)

    CompositionLocalProvider(
        LocalHadafColors provides colors,
        LocalHadafMotion provides motion,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = HadafTypography,
            shapes = HadafShapes,
            content = content,
        )
    }
}

/** The accent pair of one laboratory. Used for the gradient ribbon and the chart line. */
data class LabAccent(val primary: Color, val secondary: Color)

@Composable
fun laboratoryAccent(laboratory: Laboratory): LabAccent {
    val colors = HadafTheme.colors
    return when (laboratory) {
        Laboratory.VISION -> LabAccent(colors.visionA, colors.visionB)
        Laboratory.TYPE -> LabAccent(colors.typeA, colors.typeB)
        Laboratory.READ -> LabAccent(colors.readA, colors.readB)
        Laboratory.BRAIN -> LabAccent(colors.brainA, colors.brainB)
    }
}
