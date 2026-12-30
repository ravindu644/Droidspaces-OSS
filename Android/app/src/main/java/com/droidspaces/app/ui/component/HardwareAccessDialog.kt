package com.droidspaces.app.ui.component

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.droidspaces.app.R

@Composable
fun HardwareAccessDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current

    var confirmText by remember { mutableStateOf("") }
    val isConfirmed = confirmText == context.getString(R.string.i_understand_caps)

    DsDialog(
        onDismiss = onDismiss,
        footer = {
            DialogFooterRow(
                dismissLabel = context.getString(R.string.cancel),
                confirmLabel = context.getString(R.string.ok),
                onDismiss = onDismiss,
                onConfirm = onConfirm,
                confirmEnabled = isConfirmed
            )
        }
    ) {
        Text(
            text = context.getString(R.string.hardware_access),
            style = MaterialTheme.typography.titleLarge
        )

        WarningBlock(
            BlockMeaning.Danger,
            title = context.getString(R.string.privileged_warning_title),
            text = context.getString(R.string.hw_access_disclaimer),
            icon = Icons.Outlined.WarningAmber
        )

        ConfirmPhraseField(
            value = confirmText,
            onValueChange = { confirmText = it }
        )
    }
}
