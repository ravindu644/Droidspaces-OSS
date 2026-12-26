package com.droidspaces.app.ui.component

import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GppMaybe
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.droidspaces.app.R
import com.droidspaces.app.ui.theme.DsIcons
import com.droidspaces.app.util.ContainerConfigState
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
 * come back, and the trust is in a container that already exists. Its [current] config
 * leaves out what it never had on, so nobody reads of a loss that is not one.
 */
@Composable
fun ContainerTypeFacts(unprivileged: Boolean, converting: Boolean = false, current: ContainerConfigState? = null) {
    val context = LocalContext.current
    fun s(id: Int) = context.getString(id)

    GroupHeader(s(R.string.ctype_gain))
    SettingsGroup {
        if (unprivileged) {
            FactRow(Icons.Outlined.Tag, s(R.string.ctype_unpriv_gain_root), s(R.string.ctype_unpriv_gain_root_summary))
        } else {
            FactRow(
                Icons.Outlined.Tune,
                s(if (converting) R.string.ctype_priv_gain_options_again else R.string.ctype_priv_gain_options),
                s(R.string.ctype_priv_gain_options_summary)
            )
            FactRow(Icons.Outlined.Folder, s(R.string.ctype_priv_gain_files), s(R.string.ctype_priv_gain_files_summary))
        }
    }

    GroupHeader(s(R.string.ctype_give_up))
    SettingsGroup {
        if (unprivileged) {
            FactRow(Icons.Outlined.Folder, s(R.string.ctype_unpriv_cost_files), s(R.string.ctype_unpriv_cost_files_summary))
        } else {
            FactRow(
                Icons.Outlined.Tag,
                s(R.string.ctype_priv_cost_root),
                s(if (converting) R.string.ctype_priv_cost_root_summary_convert else R.string.ctype_priv_cost_root_summary)
            )
        }
    }

    if (unprivileged) {
        val hardware = current?.enableHwAccess ?: true
        val storage = current?.enableAndroidStorage ?: true
        val hostNet = current == null || current.netMode == "host"
        val cgroupv1 = current?.forceCgroupv1 ?: true
        val privileged = current == null || current.privileged.isNotEmpty()
        if (!(hardware || storage || hostNet || cgroupv1 || privileged)) return

        val caps by HostCapabilities.state.collectAsState()
        // What HostCapabilities.coerce() makes of host networking on this kernel.
        val hostBecomesNat = "nat" in HostCapabilities.netModes(caps, unprivileged = true)
        GroupHeader(s(R.string.ctype_turned_off))
        SettingsGroup {
            // The labels and icons the app uses for these settings, so the list reads as their rows.
            if (hardware) FactRow(Icons.Outlined.Devices, s(R.string.hardware_access), s(R.string.ctype_off_hardware_access))
            if (storage) FactRow(DsIcons.Logo, s(R.string.android_storage), s(R.string.ctype_off_android_storage))
            if (hostNet) {
                FactRow(
                    Icons.Outlined.Public,
                    s(R.string.ctype_host_network_mode),
                    s(if (hostBecomesNat) R.string.ctype_off_host_network else R.string.ctype_off_host_network_no_nat)
                )
            }
            if (cgroupv1) FactRow(Icons.Outlined.Layers, s(R.string.force_cgroupv1), s(R.string.ctype_off_cgroupv1))
            if (privileged) FactRow(Icons.Outlined.GppMaybe, s(R.string.privileged_mode), s(R.string.ctype_off_privileged_mode))
        }
    }
}
