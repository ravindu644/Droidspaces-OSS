package com.droidspaces.app.ui.component

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.droidspaces.app.ui.theme.MonoSmall
import com.droidspaces.app.ui.theme.isDark
import com.droidspaces.app.ui.theme.warning
import com.droidspaces.app.util.AnsiColorParser
import com.droidspaces.app.util.Constants

/**
 * A log, on a row's surface. Lines wrap and keep the colours the backend gave them. It stays on the
 * last line as new ones come, until the reader scrolls up, and again once they are back at the end.
 * It scrolls by itself, so [modifier] has to bound its height.
 */
@Composable
fun TerminalConsole(logs: List<Pair<Int, String>>, modifier: Modifier = Modifier) {
    // A log that is there already opens at its end, without a frame at its start
    val state = rememberLazyListState(initialFirstVisibleItemIndex = logs.lastIndex.coerceAtLeast(0))
    var follow by remember { mutableStateOf(true) }
    LaunchedEffect(state.isScrollInProgress) {
        if (!state.isScrollInProgress) follow = !state.canScrollForward
    }
    LaunchedEffect(logs.size) {
        if (follow && logs.isNotEmpty()) state.scrollToItem(logs.lastIndex)
    }

    LazyColumn(
        state = state,
        modifier = modifier
            .clip(MaterialTheme.shapes.largeIncreased)
            .background(MaterialTheme.colorScheme.surfaceContainer),
        contentPadding = PaddingValues(16.dp)
    ) {
        items(logs) { (level, message) ->
            LogLine(
                message,
                when (level) {
                    Log.ERROR -> MaterialTheme.colorScheme.error
                    Log.WARN -> MaterialTheme.colorScheme.warning
                    else -> MaterialTheme.colorScheme.onSurface
                }
            )
        }
    }
}

@Composable
private fun LogLine(message: String, color: Color) {
    val onLight = !MaterialTheme.colorScheme.isDark
    val text = remember(message, color, onLight) {
        AnsiColorParser.parseAnsi(message.replace(Constants.DROIDSPACES_BINARY_PATH, "droidspaces"), color, onLight)
    }
    // The full width, or in Arabic the short lines would stand at the other side of the long ones
    Text(text, style = MonoSmall, color = color, modifier = Modifier.fillMaxWidth())
}
