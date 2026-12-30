package com.droidspaces.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.droidspaces.app.service.LongOperationService
import com.droidspaces.app.service.RootfsDownloadService
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import com.droidspaces.app.ui.util.rememberClearFocus
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import com.droidspaces.app.ui.navigation.DroidspacesNavigation
import com.droidspaces.app.ui.theme.DroidspacesTheme
import com.droidspaces.app.ui.theme.LocalDarkThemes
import com.droidspaces.app.ui.theme.rememberThemeState

class MainActivity : AppCompatActivity() {

    companion object {
        const val ACTION_SHORTCUT_CONTAINERS = "com.droidspaces.app.action.SHORTCUT_CONTAINERS"
        const val ACTION_SHORTCUT_PANEL = "com.droidspaces.app.action.SHORTCUT_PANEL"
        const val ACTION_SHORTCUT_SETTINGS = "com.droidspaces.app.action.SHORTCUT_SETTINGS"
        const val ACTION_INSTALL_ROOTFS = "com.droidspaces.app.action.INSTALL_ROOTFS"
        const val EXTRA_ROOTFS_FILE = "rootfs_file"
    }

    private var isLoading by mutableStateOf(false)

    // Deep-link target from a launcher long-press shortcut ("containers" / "panel"
    // / "settings"), consumed once by DroidspacesNavigation then reset to null.
    private var pendingShortcut by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        // Install splash screen before super.onCreate for faster display
        val splashScreen = installSplashScreen()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        super.onCreate(savedInstanceState)

        // Set condition immediately - UI will hide splash when ready
        // Start with false to show UI immediately (content is ready)
        splashScreen.setKeepOnScreenCondition { isLoading }

        // Skip shortcut handling when the activity is relaunched from Recents or built anew
        // (light and dark, language), otherwise the stale shortcut intent would re-fire the
        // deep link and take the user off their page. A new one comes to onNewIntent().
        if (savedInstanceState == null && (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0) {
            handleIntent(intent)
        }

        // An operation that outlived the app, or ended without it, comes back as its page
        LongOperationService.resume(this)

        // Render UI immediately - no blocking operations
        setContent {
            ThemeWrapper {
                // A tap that no screen content consumes drops the focused text field
                // and the keyboard with it, on every screen, so no screen has to wrap
                // itself. Dialogs and sheets are their own windows and do the same
                // themselves. A gesture detector rather than clickable keeps TalkBack
                // from announcing the whole app as a button.
                val clearFocus = rememberClearFocus()
                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) { detectTapGestures { clearFocus() } },
                    color = MaterialTheme.colorScheme.background
                ) {
                    // On its side a phone has its camera or its three buttons beside the page, on every screen
                    Box(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
                        DroidspacesNavigation(
                            onContentReady = { isLoading = false },
                            pendingShortcut = pendingShortcut,
                            onShortcutHandled = { pendingShortcut = null }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent) {
        pendingShortcut = when (intent.action) {
            ACTION_SHORTCUT_CONTAINERS -> "containers"
            ACTION_SHORTCUT_PANEL -> "panel"
            ACTION_SHORTCUT_SETTINGS -> "settings"
            // The activity is exported, so take a file name, never a URI: the worst a stranger can
            // do is open the installer on a tarball we downloaded ourselves.
            ACTION_INSTALL_ROOTFS -> intent.getStringExtra(EXTRA_ROOTFS_FILE)
                ?.takeIf { '/' !in it }
                ?.let { RootfsDownloadService.findDownloaded(this, it) }
                ?.let { "install:$it" }
                ?: "containers"
            else -> pendingShortcut
        }
    }
}

@Composable
private fun ComponentActivity.ThemeWrapper(content: @Composable () -> Unit) {
    // Use reactive theme state that updates instantly when preferences change
    val themeState = rememberThemeState()
    val darkThemes = remember { mutableIntStateOf(0) }
    // The app's own theme is asked too, because the count is still 0 on the first frame
    val darkBars = themeState.darkTheme || darkThemes.intValue > 0

    // Transparent bars, icons matching the theme. The navigation bar is dark() or
    // light() rather than auto(): auto() hands the OS a MODE_NIGHT_AUTO style, and on
    // API 29+ that turns the navigation-bar contrast scrim back on, a grey band over
    // the app's own bar on three-button phones.
    SideEffect {
        val transparent = Color.Transparent.toArgb()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(transparent, transparent) { darkBars },
            navigationBarStyle = if (darkBars) SystemBarStyle.dark(transparent) else SystemBarStyle.light(transparent, transparent),
        )
    }

    CompositionLocalProvider(LocalDarkThemes provides darkThemes) {
        DroidspacesTheme(
            darkTheme = themeState.darkTheme,
            dynamicColor = themeState.useDynamicColor,
            amoledMode = themeState.amoledMode,
            themePalette = themeState.themePalette,
            systemFont = themeState.useSystemFont,
            content = content
        )
    }
}
