package com.droidspaces.app.ui.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AlignHorizontalLeft
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FontDownload
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.droidspaces.app.R
import com.droidspaces.app.ui.component.DsSlider
import com.droidspaces.app.ui.component.DsTopBar
import com.droidspaces.app.ui.component.GroupHeader
import com.droidspaces.app.ui.component.GroupRow
import com.droidspaces.app.ui.component.NavRow
import com.droidspaces.app.ui.component.RowIcon
import com.droidspaces.app.ui.component.SettingsGroup
import com.droidspaces.app.ui.component.SwitchItem
import com.droidspaces.app.ui.component.TerminalFontDialog
import com.droidspaces.app.ui.component.groupRow
import com.droidspaces.app.ui.component.rowInset
import com.droidspaces.app.ui.theme.JetBrainsMono
import com.droidspaces.app.ui.theme.MonoSmall
import com.droidspaces.app.util.FontInfo
import com.droidspaces.app.util.PreferencesManager
import java.io.File
import kotlin.math.roundToInt

// Same bounds pinch-to-zoom enforces in TerminalBackEnd
private const val FONT_SIZE_MIN_PX = 6f
private const val FONT_SIZE_MAX_PX = 72f

/**
 * Terminal customization page, reached from the Appearance section of Settings.
 * Settings that only affect the terminal live here so the root settings page
 * stays flat while more terminal options accumulate.
 */
@Composable
fun TerminalAppearanceScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefsManager = remember { PreferencesManager.getInstance(context) }
    val motion = MaterialTheme.motionScheme

    // Local mirrors so the controls update immediately without waiting on a
    // SharedPreferences listener, same reasoning as the toggles on SettingsScreen.
    var terminalDarkTheme by remember { mutableStateOf(prefsManager.terminalDarkTheme) }
    var confirmClose by remember { mutableStateOf(prefsManager.terminalConfirmClose) }
    var tapKeyboard by remember { mutableStateOf(prefsManager.terminalTapKeyboard) }
    var keyboardLeft by remember { mutableStateOf(prefsManager.terminalKeyboardLeft) }

    var selectedFont by remember { mutableStateOf(prefsManager.terminalFontFile) }
    var showFontDialog by remember { mutableStateOf(false) }
    // Re-resolved when the dialog closes too, since a delete inside it can
    // remove the file the selection points at
    val (fontName, fontFamily) = remember(selectedFont, showFontDialog) {
        val file = selectedFont.takeIf { it.isNotEmpty() }
            ?.let { File(FontInfo.fontsDir(context), it) }
            ?.takeIf { it.isFile }
        if (file == null) context.getString(R.string.terminal_font_default) to JetBrainsMono
        else FontInfo.displayName(file) to (FontInfo.family(file) ?: JetBrainsMono)
    }

    Scaffold(topBar = { DsTopBar(context.getString(R.string.terminal), onBack = onBack) }) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
        ) {
            GroupHeader(context.getString(R.string.terminal_font))
            SettingsGroup {
                NavRow(
                    icon = Icons.Outlined.FontDownload,
                    title = context.getString(R.string.terminal_font_family),
                    value = fontName,
                    mono = true,
                    onClick = { showFontDialog = true },
                )
                FontSizeRow(prefsManager, fontFamily)
            }

            GroupHeader(context.getString(R.string.terminal_section_theme))
            SettingsGroup {
                // Independent of the app-wide theme
                SwitchItem(
                    icon = Icons.Outlined.Terminal,
                    title = context.getString(R.string.terminal_dark_theme),
                    summary = context.getString(R.string.terminal_dark_theme_description),
                    checked = terminalDarkTheme,
                    onCheckedChange = { checked ->
                        prefsManager.terminalDarkTheme = checked
                        terminalDarkTheme = checked
                    }
                )
            }

            GroupHeader(context.getString(R.string.terminal_section_misc))
            SettingsGroup {
                // Opt-in: guards the X on a terminal tab against fat fingers
                SwitchItem(
                    icon = Icons.Outlined.Close,
                    title = context.getString(R.string.terminal_confirm_close),
                    summary = context.getString(R.string.terminal_confirm_close_description),
                    checked = confirmClose,
                    onCheckedChange = { checked ->
                        prefsManager.terminalConfirmClose = checked
                        confirmClose = checked
                    }
                )
                SwitchItem(
                    icon = Icons.Outlined.Keyboard,
                    title = context.getString(R.string.terminal_tap_keyboard),
                    summary = context.getString(R.string.terminal_tap_keyboard_description),
                    checked = tapKeyboard,
                    onCheckedChange = { checked ->
                        prefsManager.terminalTapKeyboard = checked
                        tapKeyboard = checked
                    }
                )
                // Nothing to place while taps still open the keyboard
                AnimatedVisibility(
                    visible = !tapKeyboard,
                    enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
                    exit = shrinkVertically(motion.defaultSpatialSpec()) + fadeOut(motion.defaultEffectsSpec())
                ) {
                    SwitchItem(
                        icon = Icons.AutoMirrored.Outlined.AlignHorizontalLeft,
                        title = context.getString(R.string.terminal_keyboard_left),
                        summary = context.getString(R.string.terminal_keyboard_left_description),
                        checked = keyboardLeft,
                        onCheckedChange = { checked ->
                            prefsManager.terminalKeyboardLeft = checked
                            keyboardLeft = checked
                        }
                    )
                }
            }
        }
    }

    if (showFontDialog) {
        TerminalFontDialog(
            initialSelection = selectedFont,
            onConfirm = { fileName ->
                prefsManager.terminalFontFile = fileName
                selectedFont = fileName
                showFontDialog = false
            },
            onDismiss = { showFontDialog = false }
        )
    }
}

/** The slider and what it does to two lines of terminal text. The size lives here, so a drag redraws only this row. */
@Composable
private fun FontSizeRow(prefsManager: PreferencesManager, fontFamily: FontFamily) {
    val context = LocalContext.current
    val title = context.getString(R.string.terminal_font_size)
    var fontSizePx by remember { mutableFloatStateOf(prefsManager.terminalFontSizePx.toFloat()) }
    val size = "${fontSizePx.roundToInt()} px"

    Column(Modifier.groupRow()) {
        GroupRow(
            title = title,
            leading = { RowIcon(Icons.Outlined.FormatSize) },
            supporting = context.getString(R.string.terminal_font_size_description)
        )
        // On the line of the title above it, which starts after the 40 of the icon
        Column(Modifier.padding(start = rowInset() * 2 + 40.dp, end = rowInset())) {
            Text(size, style = MaterialTheme.typography.titleMedium, modifier = Modifier.clearAndSetSemantics { })
            DsSlider(
                value = fontSizePx,
                onValueChange = { fontSizePx = it },
                // Persist on release, not per drag tick
                onValueChangeFinished = { prefsManager.terminalFontSizePx = fontSizePx.roundToInt() },
                valueRange = FONT_SIZE_MIN_PX..FONT_SIZE_MAX_PX,
                modifier = Modifier.semantics {
                    contentDescription = title
                    stateDescription = size
                }
            )
            Row(Modifier.fillMaxWidth().clearAndSetSemantics { }, horizontalArrangement = Arrangement.SpaceBetween) {
                listOf(FONT_SIZE_MIN_PX, FONT_SIZE_MAX_PX).forEach {
                    Text(
                        "${it.roundToInt()} px",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        TerminalSample(fontSizePx.roundToInt(), fontFamily)
    }
}

/** Two lines as a terminal shows them, on the terminal's own background. */
@Composable
private fun TerminalSample(sizePx: Int, fontFamily: FontFamily) {
    val colors = MaterialTheme.colorScheme
    val text = remember(colors) {
        buildAnnotatedString {
            withStyle(SpanStyle(colors.primary)) { append("root@ubuntu") }
            append(":")
            withStyle(SpanStyle(colors.tertiary)) { append("~") }
            append("# ls /srv\n")
            withStyle(SpanStyle(colors.tertiary)) { append("media  projects  www") }
        }
    }
    Text(
        text,
        // The size is what this line shows, in raw pixels like the terminal's own
        style = MonoSmall.copy(
            fontFamily = fontFamily,
            fontSize = with(LocalDensity.current) { sizePx.toSp() },
            lineHeight = TextUnit.Unspecified
        ),
        softWrap = false,
        modifier = Modifier
            .padding(start = rowInset(), end = rowInset(), top = 12.dp, bottom = 16.dp)
            .fillMaxWidth()
            .background(colors.background, MaterialTheme.shapes.large)
            .padding(16.dp, 12.dp)
            .clearAndSetSemantics { }
    )
}
