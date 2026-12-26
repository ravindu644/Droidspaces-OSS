package com.droidspaces.app.ui.theme

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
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

@Composable
fun DroidspacesTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    // Dynamic color is available on Android 12+
    dynamicColor: Boolean = true,
    amoledMode: Boolean = false,
    themePalette: ThemePalette = ThemePalette.BROCCOLI,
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

    // Transparent bars, icons matching the theme. The navigation bar is dark() or
    // light() rather than auto(): auto() hands the OS a MODE_NIGHT_AUTO style, and on
    // API 29+ that turns the navigation-bar contrast scrim back on, a grey band over
    // the app's own bar on three-button phones.
    val activity = context as? ComponentActivity
    SideEffect {
        val transparent = Color.Transparent.toArgb()
        activity?.enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(transparent, transparent) { darkTheme },
            navigationBarStyle = if (darkTheme) SystemBarStyle.dark(transparent) else SystemBarStyle.light(transparent, transparent),
        )
    }

    MaterialTheme(
        colorScheme = colorScheme,
        // Its springs do not visibly overshoot: nothing in this app bounces
        motionScheme = MotionScheme.standard(),
        typography = Typography,
        content = content
    )
}
