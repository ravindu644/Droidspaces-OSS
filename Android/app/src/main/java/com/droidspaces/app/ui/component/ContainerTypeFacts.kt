package com.droidspaces.app.ui.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GppMaybe
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.droidspaces.app.R
import com.droidspaces.app.ui.theme.DsIcons
import com.droidspaces.app.util.HostCapabilities

/**
 * The two container types as one radio group, for the installer's step and the page that
 * converts a container. [blocker] is the string that says why this kernel cannot run an
 * unprivileged one. [only] leaves a single type to pick, for a conversion that has to be
 * finished the way it began.
 */
@Composable
fun ContainerTypeChoice(
    unprivileged: Boolean,
    onPick: (unprivileged: Boolean) -> Unit,
    blocker: Int?,
    only: Boolean? = null,
) {
    val context = LocalContext.current
    SettingsGroup(Modifier.selectableGroup()) {
        RadioRow(
            title = context.getString(R.string.privileged_option),
            description = context.getString(R.string.ctype_priv_description),
            selected = !unprivileged,
            enabled = only != true,
            onClick = { onPick(false) }
        )
        GroupDivider()
        RadioRow(
            title = context.getString(R.string.unprivileged_option),
            description = context.getString(blocker ?: R.string.ctype_unpriv_description),
            selected = unprivileged,
            enabled = blocker == null && only != false,
            onClick = { onPick(true) }
        )
    }
}

/**
 * What a container type gives and costs, as plain groups under the [ContainerTypeChoice].
 * [converting] is the wording for a container that would change to this type: the options
 * come back, and the trust is in a container that already exists.
 */
@Composable
fun ContainerTypeFacts(unprivileged: Boolean, converting: Boolean = false) {
    val context = LocalContext.current
    fun s(id: Int) = context.getString(id)

    GroupHeader(s(R.string.ctype_gain))
    SettingsGroup {
        if (unprivileged) {
            FactRow(Icons.Default.Tag, s(R.string.ctype_unpriv_gain_root), s(R.string.ctype_unpriv_gain_root_summary))
        } else {
            FactRow(
                Icons.Default.Tune,
                s(if (converting) R.string.ctype_priv_gain_options_again else R.string.ctype_priv_gain_options),
                s(R.string.ctype_priv_gain_options_summary)
            )
            GroupDivider()
            FactRow(Icons.Default.Folder, s(R.string.ctype_priv_gain_files), s(R.string.ctype_priv_gain_files_summary))
        }
    }

    GroupHeader(s(R.string.ctype_give_up))
    SettingsGroup {
        if (unprivileged) {
            FactRow(Icons.Default.Folder, s(R.string.ctype_unpriv_cost_files), s(R.string.ctype_unpriv_cost_files_summary))
        } else {
            FactRow(
                Icons.Default.Tag,
                s(R.string.ctype_priv_cost_root),
                s(if (converting) R.string.ctype_priv_cost_root_summary_convert else R.string.ctype_priv_cost_root_summary)
            )
        }
    }

    if (unprivileged) {
        val caps by HostCapabilities.state.collectAsState()
        // What HostCapabilities.coerce() makes of host networking on this kernel.
        val hostBecomesNat = "nat" in HostCapabilities.netModes(caps, unprivileged = true)
        GroupHeader(s(R.string.ctype_turned_off))
        SettingsGroup {
            // The labels and icons the app uses for these settings, so the list reads as their rows.
            FactRow(Icons.Default.Devices, s(R.string.hardware_access), s(R.string.ctype_off_hardware_access))
            GroupDivider()
            FactRow(DsIcons.Logo, s(R.string.android_storage), s(R.string.ctype_off_android_storage))
            GroupDivider()
            FactRow(
                Icons.Default.Public,
                s(R.string.ctype_host_network_mode),
                s(if (hostBecomesNat) R.string.ctype_off_host_network else R.string.ctype_off_host_network_no_nat)
            )
            GroupDivider()
            FactRow(Icons.Default.Layers, s(R.string.force_cgroupv1), s(R.string.ctype_off_cgroupv1))
            GroupDivider()
            FactRow(Icons.Default.GppMaybe, s(R.string.privileged_mode), s(R.string.ctype_off_privileged_mode))
        }
    }
}

/** A row that only states something: [NavRow]'s metrics and type, nothing to press. */
@Composable
internal fun FactRow(icon: ImageVector, title: String, summary: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
