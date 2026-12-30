package com.droidspaces.app.ui.component

import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import com.droidspaces.app.ui.theme.MonoMedium

/** A setting that is on or off. The whole row is the switch. [mono] is for a title the backend reads, like a flag. */
@Composable
fun SwitchItem(
    icon: ImageVector? = null,
    title: String,
    summary: String? = null,
    checked: Boolean,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    mono: Boolean = false,
    onCheckedChange: (Boolean) -> Unit,
) {
    GroupRow(
        title = title,
        modifier = modifier
            .groupRow()
            .toggleable(value = checked, role = Role.Switch, enabled = enabled, onValueChange = onCheckedChange),
        leading = icon?.let { { RowIcon(it) } },
        supporting = summary,
        enabled = enabled,
        titleStyle = if (mono) MonoMedium else MaterialTheme.typography.titleMedium
    ) {
        // Without its own disabled look: the row is already dimmed as a whole
        Switch(checked = checked, onCheckedChange = null)
    }
}
