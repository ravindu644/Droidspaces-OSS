package com.droidspaces.app.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * The two actions a dialog, a sheet or a failed operation ends with: text buttons at the end edge,
 * the one that goes on last. When both labels do not fit on one line, the second wraps under the
 * first, still at the end.
 *
 * [destructive] is for a delete or a wipe and turns the confirm to the error colour.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DialogFooterRow(
    dismissLabel: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    dismissEnabled: Boolean = true,
    confirmEnabled: Boolean = true,
    destructive: Boolean = false,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
    ) {
        TextButton(onClick = onDismiss, enabled = dismissEnabled) { Text(dismissLabel) }
        TextButton(
            onClick = onConfirm,
            enabled = confirmEnabled,
            colors = if (destructive) {
                ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
            } else {
                ButtonDefaults.textButtonColors()
            }
        ) {
            Text(confirmLabel)
        }
    }
}

/** The same for a dialog or a sheet with one action, mostly to close it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DialogDismissButton(label: String, onDismiss: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = onDismiss, enabled = enabled) { Text(label) }
    }
}
