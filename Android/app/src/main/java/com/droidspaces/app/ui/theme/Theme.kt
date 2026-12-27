package com.droidspaces.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext

/** Light: white rows on a tinted screen, as in Android's Settings. Material has it the other way round. */
private fun ColorScheme.withLightRows(): ColorScheme = copy(
    background = surfaceContainer,
    surface = surfaceContainer,
    surfaceContainer = surfaceContainerLowest,
)

/**
 * AMOLED: a black screen with rows one step darker. Dialogs, sheets and menus keep the dark theme's
 * colours: nothing has an outline, so one step darker too, they would hide the rows on them.
 */
private fun ColorScheme.amoled(): ColorScheme = copy(
    background = AMOLED_BLACK,
    surface = AMOLED_BLACK,
    surfaceContainerLowest = AMOLED_BLACK,
    surfaceContainerLow = surfaceContainerLowest,
    surfaceContainer = surfaceContainerLow,
)

/**
 * How many dark themes are on screen: the app's own, and the one a page brings along, like the black
 * terminal's in a light app. The window has one set of system bars, so only its activity sets them,
 * by this. A count, because a page that slides away is still there when the next one is.
 */
val LocalDarkThemes = staticCompositionLocalOf { mutableIntStateOf(0) }

@Composable
fun DroidspacesTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    // Dynamic color is available on Android 12+
    dynamicColor: Boolean = true,
    amoledMode: Boolean = false,
    themePalette: ThemePalette = ThemePalette.BROCCOLI,
    systemFont: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current

    val colorScheme = remember(darkTheme, dynamicColor, amoledMode, themePalette, context) {
        val dynamic = dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        if (darkTheme) {
            val dark = if (dynamic) dynamicDarkColorScheme(context) else themePalette.fixedDark
            if (amoledMode) dark.amoled() else dark
        } else {
            (if (dynamic) dynamicLightColorScheme(context) else themePalette.fixedLight).withLightRows()
        }
    }

    if (darkTheme) {
        val darkThemes = LocalDarkThemes.current
        DisposableEffect(darkThemes) {
            darkThemes.intValue++
            onDispose { darkThemes.intValue-- }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        // Its springs do not visibly overshoot: nothing in this app bounces
        motionScheme = MotionScheme.standard(),
        typography = if (systemFont) SystemTypography else Typography,
        content = content
    )
}
