package com.droidspaces.app.ui.screen

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.droidspaces.app.R
import com.droidspaces.app.ui.component.ConfigPageScaffold
import com.droidspaces.app.ui.component.ContainerTypeFacts
import com.droidspaces.app.ui.component.GroupIntro
import com.droidspaces.app.ui.component.PrimaryActionBottomBar
import com.droidspaces.app.ui.component.SettingsGroup
import com.droidspaces.app.ui.component.RadioRow
import com.droidspaces.app.ui.component.GroupDivider
import com.droidspaces.app.util.HostCapabilities

/**
 * The wizard's second step: a privileged container or an unprivileged one, as a
 * group of radio rows, and under it what the selected type gives and costs.
 * Privileged is first and the default.
 */
@Composable
fun ContainerTypeScreen(
    containerName: String,
    initialUnprivileged: Boolean,
    onNext: (unprivileged: Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val caps by HostCapabilities.state.collectAsState()
    val blocker = HostCapabilities.unprivilegedBlocker(caps)
    var picked by rememberSaveable { mutableStateOf(initialUnprivileged) }
    // An archive can ask for a type this kernel cannot run.
    val unprivileged = picked && blocker == null

    ConfigPageScaffold(
        title = context.getString(R.string.ctype_title),
        onBack = onBack,
        bottomBar = {
            PrimaryActionBottomBar(
                label = context.getString(R.string.next_configuration),
                icon = Icons.AutoMirrored.Filled.ArrowForward,
                onClick = { onNext(unprivileged) }
            )
        }
    ) {
        Spacer(Modifier.height(8.dp))
        GroupIntro(context.getString(R.string.ctype_intro, containerName))

        SettingsGroup(Modifier.selectableGroup()) {
            RadioRow(
                title = context.getString(R.string.privileged_option),
                description = context.getString(R.string.ctype_priv_description),
                selected = !unprivileged,
                onClick = { picked = false }
            )
            GroupDivider()
            RadioRow(
                title = context.getString(R.string.unprivileged_option),
                description = context.getString(blocker ?: R.string.ctype_unpriv_description),
                selected = unprivileged,
                enabled = blocker == null,
                onClick = { picked = true }
            )
        }

        ContainerTypeFacts(unprivileged)
    }
}
