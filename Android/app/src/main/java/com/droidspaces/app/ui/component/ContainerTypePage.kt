package com.droidspaces.app.ui.component

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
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
import com.droidspaces.app.util.HostCapabilities

/**
 * The page behind Edit Container's "Container Type" row: the installer's step for a
 * container that already exists. It opens on the type the container is, and picking the
 * other one says what converting does and turns on the one button. No draft: the
 * conversion is a job of its own with a log screen, and it starts from the saved config,
 * so [unsaved] edits have to be settled first.
 *
 * [pendingTo] is the direction of a conversion that began and did not finish. The
 * page then offers that same conversion again, whatever the config says by now.
 */
@Composable
fun ContainerTypePage(
    containerName: String,
    unprivileged: Boolean,
    pendingTo: Boolean?,
    unsaved: Boolean,
    onConvert: (toUnprivileged: Boolean) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    fun s(id: Int) = context.getString(id)
    val caps by HostCapabilities.state.collectAsState()
    // A kernel that cannot run one only blocks the way in. An unprivileged container
    // must always be able to come back, and a conversion cut off to be finished.
    val blocker = if (unprivileged || pendingTo != null) null else HostCapabilities.unprivilegedBlocker(caps)
    var picked by rememberSaveable { mutableStateOf(unprivileged) }
    // The probe can answer after the pick, and then the pick no longer stands.
    val selected = pendingTo ?: (picked && blocker == null)
    val converting = pendingTo != null || selected != unprivileged
    // Before another type is picked the greyed button names the one there is to convert to.
    val toUnprivileged = if (converting) selected else !unprivileged
    BackHandler(enabled = LocalPageActive.current, onBack = onClose)

    ConfigPageScaffold(
        title = s(R.string.ctype_title),
        onBack = onClose,
        bottomBar = {
            PrimaryActionBottomBar(
                label = s(if (toUnprivileged) R.string.convert_to_unprivileged else R.string.convert_to_privileged),
                icon = Icons.Default.SwapHoriz,
                onClick = { onConvert(toUnprivileged) },
                enabled = converting && !unsaved
            )
        }
    ) {
        Spacer(Modifier.height(8.dp))
        if (pendingTo != null) {
            InlineWarning(
                context.getString(R.string.ctype_unfinished_summary, containerName),
                Modifier.padding(start = screenGutter(), end = screenGutter(), bottom = 12.dp),
                title = s(R.string.ctype_unfinished)
            )
        } else {
            GroupIntro(context.getString(R.string.ctype_intro, containerName))
        }
        if (unsaved) GroupIntro(s(R.string.ctype_save_first))

        ContainerTypeChoice(
            unprivileged = selected,
            onPick = { picked = it },
            blocker = blocker,
            only = pendingTo
        )

        ContainerTypeFacts(selected, converting)

        if (converting) {
            GroupHeader(s(R.string.ctype_what_happens))
            SettingsGroup {
                FactRow(Icons.Default.Stop, s(R.string.ctype_happens_stopped), s(R.string.ctype_happens_stopped_summary))
                GroupDivider()
                if (toUnprivileged) {
                    FactRow(Icons.Default.Person, s(R.string.ctype_happens_shift), s(R.string.ctype_happens_shift_summary))
                    GroupDivider()
                    FactRow(Icons.Default.Replay, s(R.string.ctype_happens_back), s(R.string.ctype_happens_back_summary))
                } else {
                    FactRow(Icons.Default.Person, s(R.string.ctype_happens_unshift), s(R.string.ctype_happens_unshift_summary))
                }
            }
        }
    }
}
