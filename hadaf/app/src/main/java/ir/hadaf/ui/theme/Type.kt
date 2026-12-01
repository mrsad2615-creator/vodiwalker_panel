package ir.hadaf.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import ir.hadaf.R

/**
 * HADAF typography.
 *
 * Vazirmatn carries Persian. Space Grotesk carries English text and every numeral, because a
 * Persian numeric metric (a response time in milliseconds) reads better in the Latin face and stays
 * aligned in tables. Fraunces is the editorial accent: it appears only in the scientific library,
 * where a quotation or a study title benefits from a serif.
 *
 * Both font files are bundled. HADAF never downloads a font: a missing glyph must not become a
 * network request, and the application has no network permission anyway.
 */
val Vazirmatn = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_medium, FontWeight.Medium),
    Font(R.font.vazirmatn_bold, FontWeight.Bold),
)

val SpaceGrotesk = FontFamily(
    Font(R.font.space_grotesk_regular, FontWeight.Normal),
    Font(R.font.space_grotesk_medium, FontWeight.Medium),
    Font(R.font.space_grotesk_bold, FontWeight.Bold),
)

val Fraunces = FontFamily(
    Font(R.font.fraunces_regular, FontWeight.Normal),
    Font(R.font.fraunces_italic, FontWeight.Normal),
)

/** Persian line height is larger than Latin: Vazirmatn has deep descenders and tall ascenders. */
private val persianLineHeight = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None,
)

private fun style(
    size: Int,
    lineHeight: Int,
    weight: FontWeight,
    letterSpacing: Double = 0.0,
): TextStyle = TextStyle(
    fontFamily = Vazirmatn,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = letterSpacing.sp,
    lineHeightStyle = persianLineHeight,
)

val HadafTypography = Typography(
    displayLarge = style(56, 64, FontWeight.Bold, 1.0),
    displayMedium = style(44, 52, FontWeight.Bold, 0.8),
    displaySmall = style(36, 44, FontWeight.Bold, 0.4),
    headlineLarge = style(30, 38, FontWeight.Bold, 0.2),
    headlineMedium = style(26, 34, FontWeight.Medium, 0.2),
    headlineSmall = style(22, 30, FontWeight.Medium, 0.2),
    titleLarge = style(20, 28, FontWeight.Medium),
    titleMedium = style(17, 24, FontWeight.Medium),
    titleSmall = style(15, 22, FontWeight.Medium),
    bodyLarge = style(16, 26, FontWeight.Normal),
    bodyMedium = style(14, 23, FontWeight.Normal),
    bodySmall = style(13, 20, FontWeight.Normal),
    labelLarge = style(14, 20, FontWeight.Medium, 0.4),
    labelMedium = style(12, 16, FontWeight.Medium, 0.6),
    labelSmall = style(11, 15, FontWeight.Medium, 0.8),
)

/**
 * The numeral style. Every measured value uses it, so a column of numbers lines up.
 * Tabular figures are not available in Space Grotesk, so the layout uses a fixed-width slot instead.
 */
val NumeralStyle = TextStyle(
    fontFamily = SpaceGrotesk,
    fontWeight = FontWeight.Medium,
    fontSize = 28.sp,
    lineHeight = 34.sp,
    letterSpacing = (-0.4).sp,
)

/** The style for English text inside a Persian screen, for example a DOI. */
val LatinInlineStyle = TextStyle(
    fontFamily = SpaceGrotesk,
    fontWeight = FontWeight.Normal,
    fontSize = 14.sp,
    lineHeight = 20.sp,
)
