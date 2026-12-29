package com.droidspaces.app.ui.util

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.droidspaces.app.R
import com.droidspaces.app.ui.component.DsDialog
import com.droidspaces.app.ui.component.DialogDismissButton
import com.droidspaces.app.ui.component.DialogFooterRow
import com.droidspaces.app.ui.theme.MonoSmall

/** Short work that nobody can leave: a loading indicator, what happens, and to what. It cannot be closed. */
@Composable
fun ProgressDialog(message: String, detail: String = stringResource(R.string.please_wait_hint)) {
    DsDialog(onDismiss = {}) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LoadingIndicator(LoadingSize.Large)
            Column(Modifier.weight(1f)) {
                Text(message, style = MaterialTheme.typography.titleMedium)
                Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** What a failed command printed. [onViewLogs] offers the way to a longer log, where there is one. */
@Composable
fun ErrorLogsDialog(
    logs: List<String>,
    onDismiss: () -> Unit,
    onViewLogs: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val dismiss = context.getString(R.string.dismiss)
    DsDialog(
        onDismiss = onDismiss,
        footer = {
            if (onViewLogs == null) DialogDismissButton(dismiss, onDismiss)
            else DialogFooterRow(dismiss, context.getString(R.string.view_logs), onDismiss, onViewLogs)
        }
    ) {
        Text(context.getString(R.string.operation_failed_title), style = MaterialTheme.typography.titleLarge)
        Column(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.largeIncreased)
                .padding(16.dp)
        ) {
            logs.ifEmpty { listOf(context.getString(R.string.no_output_available)) }.forEach { Text(it, style = MonoSmall, modifier = Modifier.fillMaxWidth()) }
        }
    }
}
