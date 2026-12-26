package com.droidspaces.app.ui.component

import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.droidspaces.app.R
import com.droidspaces.app.util.AnsiColorParser
import com.droidspaces.app.util.copyText

/**
 * The log of work that may go on without the reader: a container's last action, the bug report,
 * the requirements check. [locked] is for the last two while they run: nothing closes the sheet
 * then. [onClear] is null where the log is not kept.
 */
@Composable
fun LogSheet(
    title: String,
    logs: List<Pair<Int, String>>,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    onClear: (() -> Unit)? = null,
    locked: Boolean = false,
) {
    val context = LocalContext.current
    // Derived, or every new line would draw the whole sheet again and not only the log in it
    val isEmpty by remember(logs) { derivedStateOf { logs.isEmpty() } }
    val hasLog = !isEmpty && !locked
    fun copy() {
        context.copyText(context.getString(R.string.terminal_logs), logs.joinToString("\n") { AnsiColorParser.stripAnsi(it.second) })
        Toast.makeText(context, R.string.logs_copied, Toast.LENGTH_SHORT).show()
    }
    DsBottomSheet(
        onDismiss = onDismiss,
        title = title,
        subtitle = subtitle,
        titleAction = { DialogCloseButton(onClick = { close(onDismiss) }, enabled = !locked) },
        // At 320 tall two thirds are the title and the buttons, with no log between them
        fillFraction = if (isShortHeight()) 1f else 0.66f,
        locked = locked,
        footer = {
            if (onClear != null) {
                DialogFooterRow(
                    dismissLabel = stringResource(R.string.clear_log),
                    confirmLabel = stringResource(R.string.copy),
                    onDismiss = onClear,
                    onConfirm = ::copy,
                    dismissEnabled = hasLog,
                    confirmEnabled = hasLog
                )
            } else {
                DialogDismissButton(stringResource(R.string.copy), onDismiss = ::copy, enabled = hasLog)
            }
        }
    ) {
        TerminalConsole(
            if (isEmpty) listOf(0 to stringResource(R.string.no_output_available)) else logs,
            Modifier.fillMaxWidth().weight(1f)
        )
    }
}
