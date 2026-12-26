package com.droidspaces.app.ui.screen

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.droidspaces.app.R
import com.droidspaces.app.service.OperationPhase
import com.droidspaces.app.service.OperationState
import com.droidspaces.app.ui.component.BlockMeaning
import com.droidspaces.app.ui.component.DialogFooterRow
import com.droidspaces.app.ui.component.DistroIcon
import com.droidspaces.app.ui.component.DistroIconState
import com.droidspaces.app.ui.component.PrimaryActionBottomBar
import com.droidspaces.app.ui.component.TerminalConsole
import com.droidspaces.app.ui.component.WarningBlock
import com.droidspaces.app.ui.component.isCompactWidth
import com.droidspaces.app.ui.component.isShortHeight
import com.droidspaces.app.ui.component.screenGutter
import com.droidspaces.app.util.AnsiColorParser
import com.droidspaces.app.util.IconUtils
import com.droidspaces.app.util.copyText

/**
 * The page of an install, an export, a migration, a resize or a conversion. It has no way out until
 * the operation ends. Then back does what the button does, and nothing on the page moves: the bar
 * fades and keeps its place, the word changes, and the button stands where the line was.
 */
@Composable
fun OperationPage(state: OperationState, logs: List<Pair<Int, String>>, onClose: () -> Unit) {
    val running = state.phase == OperationPhase.RUNNING
    BackHandler { if (!running) onClose() }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        Header(state)
        val barAlpha = animateFloatAsState(if (running) 1f else 0f, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "operation_bar")
        // Once it has faded it goes, or it would run on for nobody
        val barShows by remember { derivedStateOf { barAlpha.value > 0f } }
        Box(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp).heightIn(min = 4.dp)) {
            if (barShows) {
                LinearProgressIndicator(Modifier.fillMaxWidth().graphicsLayer { alpha = barAlpha.value })
            }
        }
        BoxWithConstraints(Modifier.weight(1f).padding(horizontal = screenGutter()).padding(top = 8.dp)) {
            val reasonHeight = maxHeight * 2 / 3
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                state.reason?.let {
                    // On a very small screen its first sentence, so that some of the log stays in view. Copy logs has all of it.
                    val shown = if (isShortHeight()) it.substringBefore(". ").removeSuffix(".") + "." else it
                    // A long one, or a large font, scrolls in its box and leaves the log its third
                    Box(Modifier.heightIn(max = reasonHeight).clip(MaterialTheme.shapes.largeIncreased).verticalScroll(rememberScrollState())) {
                        WarningBlock(BlockMeaning.Danger, shown, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                }
                TerminalConsole(logs, Modifier.fillMaxWidth().weight(1f))
            }
        }
        val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
        AnimatedContent(
            targetState = state.phase,
            transitionSpec = { fadeIn(effects) togetherWith fadeOut(effects) using SizeTransform(clip = false) },
            label = "operation_foot"
        ) { phase ->
            when (phase) {
                OperationPhase.RUNNING -> Foot {
                    Text(
                        stringResource(R.string.operation_keep_open),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
                OperationPhase.DONE -> PrimaryActionBottomBar(stringResource(R.string.done), Icons.Outlined.Check, onClose)
                OperationPhase.FAILED -> Foot { FailedActions(state, logs, onClose) }
            }
        }
    }
}

/** The icon, what runs or how it ended, and for which container. */
@Composable
private fun Header(state: OperationState) {
    val title = when (state.phase) {
        OperationPhase.RUNNING -> state.kind.running
        OperationPhase.DONE -> state.kind.done
        OperationPhase.FAILED -> state.kind.failed
    }
    val stopped = state.stopped && state.phase != OperationPhase.RUNNING
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = if (isCompactWidth()) 12.dp else 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        DistroIcon(
            IconUtils.getDistroIcon(state.distro),
            when (state.phase) {
                OperationPhase.RUNNING -> DistroIconState.Changing
                OperationPhase.DONE -> DistroIconState.Stopped
                OperationPhase.FAILED -> DistroIconState.Failed
            },
            ring = false
        )
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
            Text(
                stringResource(title),
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                if (stopped) stringResource(R.string.operation_container_stopped, state.containerName) else state.containerName,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** As tall as [PrimaryActionBottomBar], so that the log above keeps its size when one takes the other's place. */
@Composable
private fun Foot(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = screenGutter(), vertical = if (isShortHeight()) 8.dp else 16.dp)
            .navigationBarsPadding()
            .heightIn(min = 56.dp),
        contentAlignment = Alignment.Center
    ) { content() }
}

@Composable
private fun FailedActions(state: OperationState, logs: List<Pair<Int, String>>, onClose: () -> Unit) {
    val context = LocalContext.current
    DialogFooterRow(
        dismissLabel = stringResource(R.string.close),
        confirmLabel = stringResource(R.string.copy_logs),
        onDismiss = onClose,
        onConfirm = {
            val lines = logs.map { AnsiColorParser.stripAnsi(it.second) } + listOfNotNull(state.reason)
            context.copyText(context.getString(state.kind.failed), lines.joinToString("\n"))
            Toast.makeText(context, R.string.logs_copied, Toast.LENGTH_SHORT).show()
        }
    )
}
