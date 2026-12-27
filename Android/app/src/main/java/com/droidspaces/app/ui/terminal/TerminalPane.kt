package com.droidspaces.app.ui.terminal

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Paint
import android.graphics.Typeface
import android.os.IBinder
import android.util.Log
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.KeyboardHide
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.droidspaces.app.R
import com.droidspaces.app.service.TerminalSessionService
import com.droidspaces.app.ui.terminal.virtualkeys.VirtualKeysConstants
import com.droidspaces.app.ui.terminal.virtualkeys.VirtualKeysInfo
import com.droidspaces.app.ui.terminal.virtualkeys.VirtualKeysListener
import com.droidspaces.app.ui.terminal.virtualkeys.VirtualKeysView
import com.droidspaces.app.ui.theme.DroidspacesTheme
import com.droidspaces.app.ui.theme.isDark
import com.droidspaces.app.ui.theme.rememberThemeState
import com.droidspaces.app.util.AnsiColorParser
import com.droidspaces.app.util.FontInfo
import com.droidspaces.app.util.PreferencesManager
import com.termux.terminal.TerminalColorScheme
import com.termux.terminal.TerminalColors
import com.termux.terminal.TerminalSession
import com.termux.terminal.TextStyle
import com.termux.view.TerminalView
import org.json.JSONException
import java.io.File
import java.lang.ref.WeakReference

/**
 * The colours of a terminal's or a console's page: the app's own, or with "Terminal dark mode" the
 * black ones in every theme, bars and keys included. Read once at entry, so re-enter to apply.
 */
@Composable
fun TerminalTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val black = remember { PreferencesManager.getInstance(context).terminalDarkTheme }
    if (!black) {
        content()
        return
    }
    val theme = rememberThemeState()
    DroidspacesTheme(
        darkTheme = true,
        dynamicColor = theme.useDynamicColor,
        amoledMode = true,
        themePalette = theme.themePalette,
        systemFont = theme.useSystemFont,
        content = content
    )
}

/** The service that holds the sessions, null until it is bound. */
@Composable
fun rememberSessionBinder(): TerminalSessionService.SessionBinder? {
    val context = LocalContext.current
    var binder by remember { mutableStateOf<TerminalSessionService.SessionBinder?>(null) }
    DisposableEffect(Unit) {
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                binder = service as? TerminalSessionService.SessionBinder
            }
            override fun onServiceDisconnected(name: ComponentName?) { binder = null }
        }
        context.bindService(Intent(context, TerminalSessionService::class.java), conn, Context.BIND_AUTO_CREATE)
        onDispose { context.unbindService(conn) }
    }
    return binder
}

/**
 * The TerminalView raises the IME itself, so Compose's keyboard controller has no session to hide
 * and leaves it up over the screen we return to. This asks the window.
 */
fun Activity.hideTerminalKeyboard() =
    WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.ime())

// The client on screen for each session, main thread only. A page that is left stays until it has
// slid away, and by then the next one may show the same session.
private val shownBy = HashMap<TerminalSession, TerminalBackEnd>()

/**
 * The picked terminal font. A missing or corrupt custom font falls back to the bundled JetBrains
 * Mono Nerd Font Mono (the plain face has no icon glyphs, so eza/lsd icons showed as crosses), and
 * a null bundled font falls back to the system default.
 */
private fun terminalTypeface(context: Context): Typeface? =
    PreferencesManager.getInstance(context).terminalFontFile
        .takeIf { it.isNotEmpty() }
        ?.let { File(FontInfo.fontsDir(context), it) }
        ?.takeIf { it.isFile }
        ?.let { runCatching { Typeface.createFromFile(it) }.getOrNull() }
        ?: ResourcesCompat.getFont(context, R.font.jetbrains_mono_nerd_regular)

/**
 * The largest text, up to the size from the settings, at which [columns] fit a pane this wide. Not
 * under 6dp, where nobody can read it: lines wrap then.
 */
fun Density.terminalFontSizeFor(columns: Int, width: Dp, context: Context): Int {
    val room = (width - PanePadding * 2).toPx()
    val smallest = 6.dp.roundToPx()
    val paint = Paint().apply { typeface = terminalTypeface(context) }
    // As the terminal counts them: whole columns of the width of an X
    return (PreferencesManager.getInstance(context).terminalFontSizePx downTo smallest).firstOrNull {
        paint.textSize = it.toFloat()
        paint.measureText("X") * columns <= room
    } ?: smallest
}

/** Beside the terminal, the keys and above the first line. */
private val PanePadding = 4.dp

/**
 * One session on screen: the terminal from edge to edge, and the two rows of keys under it.
 * [session] gives the session, or starts it with the client it is handed. [active] is false for a
 * tab on its way out. [onClosed] runs when Enter is pressed after the session has ended.
 */
@Composable
fun TerminalPane(
    session: (TerminalBackEnd) -> TerminalSession,
    fontSizePx: Int,
    onFontSizeChanged: (Int) -> Unit,
    onClosed: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = true,
) {
    val context = LocalContext.current
    val activity = context as? Activity ?: return
    val prefsManager = remember { PreferencesManager.getInstance(context) }
    // Read once at entry, re-enter to apply
    val terminalTypeface = remember { terminalTypeface(context) }
    // When taps no longer raise the keyboard, the button on the terminal is the
    // only way to get it back, so both are read together at entry.
    val tapOpensKeyboard = remember { prefsManager.terminalTapKeyboard }
    val keyboardButtonLeft = remember { prefsManager.terminalKeyboardLeft }
    // This pane's own client, so that the button and the keys act on the terminal they
    // stand on, rather than on whichever view TerminalScreenState last saw.
    var backEnd by remember { mutableStateOf<TerminalBackEnd?>(null) }
    var attached by remember { mutableStateOf<TerminalSession?>(null) }

    // The session goes on without the pane, and must not hold on to its Activity and view
    DisposableEffect(Unit) {
        onDispose {
            attached?.takeIf { shownBy[it] === backEnd }?.let {
                shownBy.remove(it)
                it.updateTerminalSessionClient(NoOpTerminalSessionClient)
            }
        }
    }

    val colors = MaterialTheme.colorScheme
    val foreground = colors.onSurface.toArgb()
    val background = colors.background.toArgb()
    val ansi = if (colors.isDark) TerminalColorScheme().mDefaultColors else AnsiColorParser.lightPageColors

    Column(modifier.background(colors.background)) {
        // The button rides inside the terminal's own Box, which is what keeps
        // it clear of the keys without hardcoding their height.
        Box(Modifier.fillMaxWidth().weight(1f)) {
            AndroidView(
                factory = { ctx ->
                    TerminalView(ctx, null).apply {
                        TerminalScreenState.terminalView = WeakReference(this)
                        setTextSize(fontSizePx)      // must run first, initializes mRenderer
                        setTypeface(terminalTypeface) // Nerd Font Mono; null = system default
                        keepScreenOn = true
                        isFocusableInTouchMode = true
                        // The renderer paints only the cells that differ from the default background
                        setBackgroundColor(background)

                        val client = TerminalBackEnd(
                            terminal = this,
                            activity = activity,
                            initialFontSizePx = fontSizePx,
                            onSessionFinished = onClosed,
                            onFontSizeChanged = onFontSizeChanged,
                        )
                        val started = session(client)
                        started.updateTerminalSessionClient(client)
                        shownBy[started] = client
                        attachSession(started)
                        setTerminalViewClient(client)
                        backEnd = client
                        attached = started

                        post {
                            requestFocus()
                            client.activate12KeyInputMethodIfNeeded()
                            // The defaults too: the command `reset` goes back to them, white on a light page
                            listOfNotNull(mEmulator?.mColors?.mCurrentColors, TerminalColors.COLOR_SCHEME.mDefaultColors).forEach {
                                ansi.copyInto(it, endIndex = 16)
                                it[TextStyle.COLOR_INDEX_FOREGROUND] = foreground
                                it[TextStyle.COLOR_INDEX_BACKGROUND] = background
                                it[TextStyle.COLOR_INDEX_CURSOR] = foreground
                            }
                            // Drawn once already, in the colours it came with
                            invalidate()
                        }
                    }
                },
                update = { tv ->
                    if (active) {
                        // Re-apply before setTextSize: termux renderer resets typeface on size changes
                        tv.setTypeface(terminalTypeface)
                        tv.setTextSize(fontSizePx)
                        backEnd?.currentFontSizePx = fontSizePx.toFloat()
                        tv.onScreenUpdated()
                        TerminalScreenState.terminalView = WeakReference(tv)
                    }
                },
                modifier = Modifier.fillMaxSize().padding(start = PanePadding, end = PanePadding, top = PanePadding)
            )

            if (!tapOpensKeyboard) {
                KeyboardToggleButton(
                    onToggle = { imeVisible ->
                        if (imeVisible) backEnd?.hideSoftInput() else backEnd?.showSoftInput()
                    },
                    modifier = Modifier
                        .align(if (keyboardButtonLeft) Alignment.BottomStart else Alignment.BottomEnd)
                        .padding(16.dp)
                )
            }
        }

        val keyTypeface = LocalFontFamilyResolver.current
            .resolve(MaterialTheme.typography.labelLarge.fontFamily, FontWeight.Medium).value as Typeface
        val keyColor = colors.onSurfaceVariant.toArgb()
        val heldKeyColor = colors.onSecondaryContainer.toArgb()
        val heldKeyFill = colors.secondaryContainer.toArgb()
        AndroidView(
            factory = { ctx ->
                VirtualKeysView(ctx, null).apply {
                    // A keyboard is not mirrored: in Arabic the left arrow would stand right of the right one
                    layoutDirection = View.LAYOUT_DIRECTION_LTR
                    TerminalScreenState.virtualKeysView = WeakReference(this)
                    setButtonColors(keyColor, heldKeyColor, android.graphics.Color.TRANSPARENT, heldKeyFill)
                    setTypeface(keyTypeface)
                    try {
                        reload(VirtualKeysInfo(VIRTUAL_KEYS_LAYOUT, VirtualKeysConstants.DISPLAY, VirtualKeysConstants.CONTROL_CHARS_ALIASES))
                    } catch (e: JSONException) {
                        Log.e("TerminalPane", "The key layout is not valid JSON", e)
                    }
                }
            },
            update = { keys ->
                if (active) {
                    TerminalScreenState.virtualKeysView = WeakReference(keys)
                    attached?.let { keys.virtualKeysViewClient = VirtualKeysListener(it) }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                .padding(start = PanePadding, end = PanePadding, bottom = PanePadding)
                // Two rows of 36, under the 48dp floor for the lines of text they leave
                .height(72.dp)
        )
    }
}

/**
 * Manual keyboard control for when taps are handed to the terminal instead. It
 * toggles, so the same button also puts the keyboard away.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeyboardToggleButton(onToggle: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val imeVisible = WindowInsets.isImeVisible
    Surface(
        onClick = { onToggle(imeVisible) },
        modifier = modifier.size(56.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.primaryContainer
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = if (imeVisible) Icons.Outlined.KeyboardHide else Icons.Outlined.Keyboard,
                contentDescription = stringResource(R.string.terminal_toggle_keyboard)
            )
        }
    }
}

private val VIRTUAL_KEYS_LAYOUT = """
[
  [
    "ESC",
    {"key": "/", "popup": "\\"},
    {"key": "-", "popup": "|"},
    "HOME",
    "UP",
    "END",
    "PGUP"
  ],
  [
    "TAB",
    "CTRL",
    "ALT",
    "LEFT",
    "DOWN",
    "RIGHT",
    "PGDN"
  ]
]
""".trimIndent()
