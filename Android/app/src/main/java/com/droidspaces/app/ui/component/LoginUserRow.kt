package com.droidspaces.app.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.droidspaces.app.R
import com.droidspaces.app.ui.theme.MonoMedium
import com.droidspaces.app.ui.theme.MonoSmall
import com.droidspaces.app.util.Constants
import com.droidspaces.app.util.PreferencesManager
import com.droidspaces.app.util.copyText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Which user a login command is for, with a button that puts that command on the clipboard. The
 * row opens a menu only when there is a user besides root. [users] are those others, null while
 * nothing is known yet, and [onOpen] reads them again. [onCopied] gets the user that was copied.
 */
@Composable
fun LoginUserRow(
    containerName: String,
    users: List<String>?,
    onOpen: () -> Unit,
    onCopied: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Same preselection as the terminal's user picker
    var picked by remember(containerName) {
        mutableStateOf(PreferencesManager.getInstance(context).getLastTerminalUser(containerName) ?: "root")
    }
    // A user deleted since it was picked falls back to root
    val selected = if (users != null && picked in users) picked else "root"
    val canPick = !users.isNullOrEmpty()
    var open by remember { mutableStateOf(false) }
    // The menu fades out after a pick, and a fill that jumps to another line meanwhile flickers:
    // an open menu keeps the selection it opened with
    var shown by remember { mutableStateOf(selected) }

    Box {
        GroupRow(
            title = stringResource(R.string.login_user),
            modifier = Modifier.groupRow().then(
                if (canPick) Modifier.clickable(role = Role.DropdownList) {
                    shown = selected
                    open = true
                    onOpen()
                } else Modifier
            ),
            leading = { RowIcon(Icons.Outlined.Person) },
            supporting = if (users == null) stringResource(R.string.checking) else selected,
            supportingStyle = if (users == null) MaterialTheme.typography.bodyMedium else MonoSmall,
            live = users != null,
            endPadding = iconButtonInset()
        ) {
            val tint = MaterialTheme.colorScheme.onSurfaceVariant
            if (canPick) Icon(Icons.Outlined.UnfoldMore, contentDescription = null, tint = tint, modifier = Modifier.padding(end = 4.dp))
            if (users != null) {
                IconButton(onClick = {
                    scope.launch {
                        val droidspaces = withContext(Dispatchers.IO) { Constants.getDroidspacesCommand() }
                        val name = "\"${containerName.replace("\"", "\\\"")}\""
                        val user = if (selected == "root") "" else " $selected"
                        context.copyText(
                            context.getString(R.string.login_command_copied, selected),
                            "su -c '$droidspaces --name=$name enter$user'"
                        )
                        onCopied(selected)
                    }
                }) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = stringResource(R.string.copy_login_command, containerName), tint = tint)
                }
            }
        }
        // Its anchor is a line as wide as the arrows and the 4 after them, at the row's top. A menu
        // starts or ends where its anchor does, so either way it opens over the arrows and leaves
        // the row's label to read, and it covers the row, or stands on it when there is more room
        // above
        Box(
            Modifier.align(Alignment.TopEnd)
                .padding(end = iconButtonInset() + LocalMinimumInteractiveComponentSize.current)
                .width(28.dp)
        ) {
            DsMenu(
                expanded = open,
                onDismiss = { open = false },
                items = (listOf("root") + users.orEmpty()).map { user -> DsMenuItem(user, null, selected = user == shown) { picked = user } },
                labelStyle = MonoMedium
            )
        }
    }
}
