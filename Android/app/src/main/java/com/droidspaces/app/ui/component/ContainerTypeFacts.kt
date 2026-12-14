package com.droidspaces.app.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.droidspaces.app.R

/**
 * What a container type gives and costs, as plain groups under the usual headers.
 * The installer shows it under the choice, and the converter page under its intro,
 * so both say the same thing about a type. [converting] is the converter's wording:
 * the options come back, and the trust is in a container that already exists.
 */
@Composable
fun ContainerTypeFacts(unprivileged: Boolean, converting: Boolean = false) {
    val context = LocalContext.current
    fun s(id: Int) = context.getString(id)

    GroupHeader(s(R.string.ctype_gain))
    SettingsGroup {
        if (unprivileged) {
            FactRow(s(R.string.ctype_unpriv_gain_root), s(R.string.ctype_unpriv_gain_root_summary))
        } else {
            FactRow(
                s(if (converting) R.string.ctype_priv_gain_options_again else R.string.ctype_priv_gain_options),
                s(R.string.ctype_priv_gain_options_summary)
            )
            GroupDivider()
            FactRow(s(R.string.ctype_priv_gain_files), s(R.string.ctype_priv_gain_files_summary))
        }
    }

    GroupHeader(s(R.string.ctype_give_up))
    SettingsGroup {
        if (unprivileged) {
            FactRow(s(R.string.ctype_unpriv_cost_files), s(R.string.ctype_unpriv_cost_files_summary))
        } else {
            FactRow(
                s(R.string.ctype_priv_cost_root),
                s(if (converting) R.string.ctype_priv_cost_root_summary_convert else R.string.ctype_priv_cost_root_summary)
            )
        }
    }

    if (unprivileged) {
        GroupHeader(s(R.string.ctype_turned_off))
        SettingsGroup {
            // The labels the form itself uses, so the list reads as its rows.
            listOf(
                R.string.hardware_access,
                R.string.android_storage,
                R.string.ctype_host_network_mode,
                R.string.force_cgroupv1,
                R.string.privileged_mode
            ).forEachIndexed { i, id ->
                if (i > 0) GroupDivider()
                FactRow(s(id), null)
            }
        }
    }
}

/** A row that only states something: NavRow's metrics and type, nothing to press. */
@Composable
internal fun FactRow(title: String, summary: String?) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = if (summary != null) 72.dp else 56.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (summary != null) {
            Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
