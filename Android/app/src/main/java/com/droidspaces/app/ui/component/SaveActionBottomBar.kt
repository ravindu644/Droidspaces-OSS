package com.droidspaces.app.ui.component

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.droidspaces.app.R
import com.droidspaces.app.ui.util.LoadingIndicator
import com.droidspaces.app.ui.util.LoadingSize

/**
 * The save bar used by the edit and auto boot screens: one button that reads
 * "Save changes", then a spinner and "Saving", then a check mark and "Saved", or
 * "Save failed" in red, which tries again.
 *
 * [canSave] gates the click. The saved and saving states are not clickable
 * either, so the caller only has to say which state it is in.
 */
@Composable
fun SaveActionBottomBar(
    isSaved: Boolean,
    isSaving: Boolean,
    canSave: Boolean,
    onSave: () -> Unit,
    saveLabel: String,
    savingLabel: String,
    savedLabel: String,
    modifier: Modifier = Modifier,
    failed: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val (container, content) = when {
        isSaved -> colors.primaryContainer to colors.onPrimaryContainer
        failed && canSave && !isSaving -> colors.errorContainer to colors.onErrorContainer
        isSaving || canSave -> colors.primary to colors.onPrimary
        else -> colors.onSurface.copy(alpha = 0.12f) to colors.onSurface.copy(alpha = 0.38f)
    }
    PrimaryActionBottomBar(
        onClick = onSave,
        containerColor = container,
        contentColor = content,
        modifier = modifier,
        enabled = canSave
    ) {
        when {
            isSaved -> ButtonLabel(savedLabel, Icons.Outlined.Check)
            isSaving -> {
                LoadingIndicator(LoadingSize.Small, color = content)
                Spacer(Modifier.width(8.dp))
                Text(savingLabel)
            }
            failed && canSave -> ButtonLabel(stringResource(R.string.save_failed), Icons.Outlined.ErrorOutline)
            else -> ButtonLabel(saveLabel, Icons.Outlined.Save)
        }
    }
}
