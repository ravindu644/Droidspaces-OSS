package com.droidspaces.app.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.droidspaces.app.R
import com.droidspaces.app.ui.component.ConfigPageScaffold
import com.droidspaces.app.ui.component.ContainerTypeFacts
import com.droidspaces.app.ui.component.GroupIntro
import com.droidspaces.app.ui.component.PrimaryActionBottomBar
import com.droidspaces.app.ui.component.SettingsCard
import com.droidspaces.app.ui.component.screenGutter
import com.droidspaces.app.util.HostCapabilities

/**
 * The wizard's second step: a privileged container or an unprivileged one. Two cards
 * with a radio each, as the storage step offers its locations, and under them what
 * the selected type gives and costs. Privileged is first and the default.
 *
 * It sits at the form's gutter, not the wizard's 24dp edge, so the cards line up with
 * the groups below them.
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
                onClick = { onNext(unprivileged) },
                horizontalPadding = screenGutter()
            )
        }
    ) {
        Spacer(Modifier.height(8.dp))
        GroupIntro(context.getString(R.string.ctype_intro, containerName))

        Column(
            modifier = Modifier.padding(horizontal = screenGutter()).selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TypeCard(
                title = context.getString(R.string.privileged_option),
                description = context.getString(R.string.ctype_priv_description),
                selected = !unprivileged,
                onClick = { picked = false }
            )
            TypeCard(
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

@Composable
private fun TypeCard(
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    SettingsCard(
        title = title,
        onClick = onClick,
        enabled = enabled,
        // SettingsCard dims only its icon. A card that cannot be picked reads like a
        // disabled row of the form, reason included.
        modifier = Modifier.alpha(if (enabled) 1f else 0.5f),
        subtitleContent = {
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
            )
        },
        trailing = { RadioButton(selected = selected, onClick = null, enabled = enabled) }
    )
}
