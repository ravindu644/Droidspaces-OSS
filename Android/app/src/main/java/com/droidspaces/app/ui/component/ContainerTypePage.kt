package com.droidspaces.app.ui.component

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.droidspaces.app.R

/**
 * The page behind Edit Container's "Unprivileged Container" row. It says what the
 * container is now and what the other type gives and costs, and has the one button
 * that converts it. No draft: the conversion is a job of its own with a log screen,
 * and it starts from the saved config, so [unsaved] edits have to be settled first.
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
    val toUnprivileged = pendingTo ?: !unprivileged
    BackHandler(enabled = LocalPageActive.current, onBack = onClose)

    ConfigPageScaffold(
        title = s(R.string.unprivileged_container),
        onBack = onClose,
        bottomBar = {
            PrimaryActionBottomBar(
                label = s(if (toUnprivileged) R.string.convert_to_unprivileged else R.string.convert_to_privileged),
                icon = Icons.Default.SwapHoriz,
                onClick = { onConvert(toUnprivileged) },
                enabled = !unsaved,
                horizontalPadding = screenGutter()
            )
        }
    ) {
        Spacer(Modifier.height(8.dp))
        // What it is, then in bold what converting does: the facts below are the
        // other type's, and come with the conversion
        GroupIntro(
            buildAnnotatedString {
                append(
                    context.getString(
                        when (pendingTo) {
                            true -> R.string.ctype_unfinished_up
                            false -> R.string.ctype_unfinished_down
                            null -> if (unprivileged) R.string.ctype_is_unprivileged else R.string.ctype_is_privileged
                        },
                        containerName
                    )
                )
                append(' ')
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                    append(s(if (toUnprivileged) R.string.ctype_converting_to_unprivileged else R.string.ctype_converting_to_privileged))
                }
            }
        )
        if (unsaved) GroupIntro(s(R.string.ctype_save_first))

        ContainerTypeFacts(unprivileged = toUnprivileged, converting = true)

        GroupHeader(s(R.string.ctype_what_happens))
        SettingsGroup {
            FactRow(s(R.string.ctype_happens_stopped), s(R.string.ctype_happens_stopped_summary))
            GroupDivider()
            if (!toUnprivileged) {
                FactRow(s(R.string.ctype_happens_unshift), s(R.string.ctype_happens_unshift_summary))
            } else {
                FactRow(s(R.string.ctype_happens_shift), s(R.string.ctype_happens_shift_summary))
                GroupDivider()
                FactRow(s(R.string.ctype_happens_back), s(R.string.ctype_happens_back_summary))
            }
        }
    }
}
