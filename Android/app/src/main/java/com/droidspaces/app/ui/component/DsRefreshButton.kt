package com.droidspaces.app.ui.component

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.droidspaces.app.ui.util.LoadingIndicator
import com.droidspaces.app.ui.util.LoadingSize
import com.droidspaces.app.ui.util.MIN_LOADING_MILLIS
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * A refresh icon button. While [onRefresh] runs, Google's loading indicator stands in the icon's
 * place, and the list under it stays as it is. Most refreshes finish in a few milliseconds, so it
 * stays for [MIN_LOADING_MILLIS] at least, or the tap looks like it did nothing. [refreshing]
 * shows it too, for a reload that something else asked for.
 */
@Composable
fun DsRefreshButton(
    contentDescription: String,
    onRefresh: suspend () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    enabled: Boolean = true,
    refreshing: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var waiting by remember { mutableStateOf(false) }
    val reloading by rememberUpdatedState(refreshing)
    suspend fun waitWhile(more: () -> Boolean) {
        waiting = true
        do delay(MIN_LOADING_MILLIS) while (more())
        waiting = false
    }
    LaunchedEffect(refreshing) {
        // In the button's own scope, so the indicator has had its time after the reload is done
        if (refreshing && !busy) scope.launch { waitWhile { reloading } }
    }
    IconButton(
        onClick = {
            busy = true
            scope.launch {
                var done = false
                val shown = launch { waitWhile { !done } }
                try {
                    onRefresh()
                } finally {
                    done = true
                    shown.join()
                    busy = false
                }
            }
        },
        enabled = enabled && !busy && !refreshing,
        // On the button, so TalkBack still names it while the indicator stands in for the icon
        modifier = modifier.semantics { this.contentDescription = contentDescription },
    ) {
        if (waiting) LoadingIndicator(LoadingSize.Small, color = tint)
        else Icon(Icons.Outlined.Refresh, contentDescription = null, tint = if (enabled) tint else tint.copy(alpha = 0.38f))
    }
}
