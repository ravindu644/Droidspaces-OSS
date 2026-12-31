package com.droidspaces.app.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.droidspaces.app.R
import com.droidspaces.app.ui.theme.MonoMedium
import com.droidspaces.app.util.ContainerOSInfoManager
import com.droidspaces.app.util.copyText

/**
 * A running container's address, and folded behind an arrow the ones its bridges have: Docker makes
 * one for every network. A tap opens them, one to a line, and folds them again. Holding an address
 * copies it, and [onCopied] gets it. [live] and [waiting] are those of [RunningContainerCard]. [modifier]
 * is the height and the padding of the first line, inside of what a finger can touch.
 *
 * Holding, and not a SelectionContainer: the Panel is a LazyColumn, and Compose crashes when a
 * selection is dragged after its other end has scrolled away.
 */
@Composable
fun AddressLines(live: ContainerOSInfoManager.OSInfo?, waiting: Boolean, onCopied: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val motion = MaterialTheme.motionScheme
    val label = stringResource(R.string.ip_address)
    val copyLabel = stringResource(R.string.copy)
    val old = live?.isOld == true
    // The backend puts the container's own first
    val addresses = live?.ipAddress?.split(", ").orEmpty()
    val own = addresses.firstOrNull()
    val several = addresses.size > 1
    // Another pid is another run, and that one starts folded
    var open by rememberSaveable(live?.pid) { mutableStateOf(false) }

    fun copy(address: String) {
        context.copyText(label, address)
        onCopied(address)
    }

    fun Modifier.foldOrCopy(address: String) =
        combinedClickable(role = Role.Button, onLongClickLabel = copyLabel, onLongClick = { copy(address) }) { open = !open }
            .foldSemantics(open) { open = it }

    Column {
        FactLine(
            label,
            own ?: stringResource(if (waiting || live?.isSettling == true) R.string.checking else R.string.unknown),
            modifier = when {
                own == null -> Modifier
                several -> Modifier.foldOrCopy(own)
                // A tap has nothing to do here, so no ripple, and TalkBack must not offer one
                else -> Modifier
                    .pointerInput(own) {
                        detectTapGestures(onLongPress = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            copy(own)
                        })
                    }
                    .semantics { onLongClick(copyLabel) { copy(own); true } }
            }.then(modifier),
            mono = own != null,
            live = !waiting && (own != null || live?.isSettling != true),
            // All but the address has been read
            sign = !waiting,
            old = old
        ) {
            // Lies over a line of 20 and does not make it higher
            if (several) FoldArrow(open, Modifier.padding(start = 8.dp).height(20.dp).requiredSize(24.dp))
        }
        AnimatedVisibility(
            several && open,
            enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
            exit = shrinkVertically(motion.defaultSpatialSpec()) + fadeOut(motion.defaultEffectsSpec())
        ) {
            Column {
                addresses.drop(1).forEach { address ->
                    Box(
                        Modifier.fillMaxWidth().foldOrCopy(address).heightIn(min = 48.dp)
                            // Under the first one, and not under its arrow
                            .padding(start = rowInset(), end = rowInset() + 32.dp),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        LiveText(address, live = true, MonoMedium, old = old)
                    }
                }
            }
        }
    }
}
