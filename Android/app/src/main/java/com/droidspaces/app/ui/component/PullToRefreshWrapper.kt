package com.droidspaces.app.ui.component

import androidx.compose.foundation.layout.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.droidspaces.app.ui.util.MIN_LOADING_MILLIS
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Pull to refresh around a scrollable, with Google's loading indicator.
 * [onRefresh] runs in a coroutine; the indicator stays up for [MIN_LOADING_MILLIS] at least, so a refresh
 * that returns instantly still reads as feedback instead of a flicker.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PullToRefreshWrapper(
    onRefresh: suspend () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    var isRefreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val state = rememberPullToRefreshState()

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = {
            if (!isRefreshing) scope.launch {
                isRefreshing = true
                val start = System.currentTimeMillis()
                onRefresh()
                delay((MIN_LOADING_MILLIS - (System.currentTimeMillis() - start)).coerceAtLeast(0))
                isRefreshing = false
            }
        },
        state = state,
        modifier = modifier.fillMaxSize(),
        indicator = {
            PullToRefreshDefaults.LoadingIndicator(
                state = state,
                isRefreshing = isRefreshing,
                modifier = Modifier.align(Alignment.TopCenter),
                elevation = 0.dp
            )
        }
    ) {
        content()
    }
}
