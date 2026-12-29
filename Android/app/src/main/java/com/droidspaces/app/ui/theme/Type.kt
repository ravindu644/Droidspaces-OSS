package com.droidspaces.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.sp
import com.droidspaces.app.R

/** Static cuts, as the full variable file is 3.9 MB. Scripts it lacks fall back to the system font. */
val GoogleSansFlex = FontFamily(
    Font(R.font.google_sans_flex_regular, FontWeight.Normal),
    Font(R.font.google_sans_flex_medium, FontWeight.Medium),
    Font(R.font.google_sans_flex_semibold, FontWeight.SemiBold)
)

val JetBrainsMono = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_bold, FontWeight.Bold),
    Font(R.font.jetbrains_mono_italic, FontWeight.Normal, FontStyle.Italic),
    Font(R.font.jetbrains_mono_bold_italic, FontWeight.Bold, FontStyle.Italic)
)

private fun style(size: Int, lineHeight: Int, weight: FontWeight, family: FontFamily) = TextStyle(
    fontFamily = family,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    // As Material's own styles: without it the first line loses the space above it, the last the one below
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    // Material's positive tracking is tuned for Roboto
    letterSpacing = 0.sp
)

// The weight is part of the style, so a call site names a style and nothing else
private fun typography(family: FontFamily) = Typography(
    displayLarge = style(57, 64, FontWeight.Medium, family),
    displayMedium = style(45, 52, FontWeight.Medium, family),
    displaySmall = style(36, 44, FontWeight.Medium, family),
    headlineLarge = style(32, 40, FontWeight.Medium, family),
    headlineMedium = style(28, 36, FontWeight.Medium, family),
    headlineSmall = style(24, 32, FontWeight.Medium, family),
    titleLarge = style(22, 28, FontWeight.Medium, family),
    titleMedium = style(16, 24, FontWeight.Medium, family),
    titleSmall = style(14, 20, FontWeight.SemiBold, family),
    bodyLarge = style(16, 24, FontWeight.Normal, family),
    bodyMedium = style(14, 20, FontWeight.Normal, family),
    bodySmall = style(12, 16, FontWeight.Normal, family),
    labelLarge = style(14, 20, FontWeight.Medium, family),
    labelMedium = style(12, 16, FontWeight.Medium, family),
    labelSmall = style(11, 16, FontWeight.Medium, family)
)

val Typography = typography(GoogleSansFlex)

/** For "Use system font": the one picked on the phone, not always Roboto. The machine's values stay as they are. */
val SystemTypography = typography(FontFamily.Default)

/**
 * A value a machine wrote: an address, a kernel version, a unit name. Such a value reads from left to
 * right in Arabic and Persian too, where "/srv" would come out as "srv/" and a port rule turned round.
 */
val MonoMedium = style(14, 20, FontWeight.Normal, JetBrainsMono).copy(textDirection = TextDirection.Ltr)

/** The same as a row's supporting text, and for logs and code. */
val MonoSmall = style(12, 16, FontWeight.Normal, JetBrainsMono).copy(textDirection = TextDirection.Ltr)
