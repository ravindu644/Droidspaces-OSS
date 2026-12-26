package com.droidspaces.app.ui.component

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** Six and a half one-line rows, for a list that stands alone in a dialog: the cut row says that it goes on. */
val DialogListHeight = 376.dp

/**
 * Shows that a list inside a dialog, a sheet or a menu goes on, and is gone when all of it fits.
 * [beside] is how far past the list's edge it stands: in the dialog's own padding, or inside the
 * edge with a negative one. Goes before the clip and the scroll of a Column, or on a LazyColumn.
 */
@Composable
fun Modifier.scrollbar(state: ScrollableState, beside: Dp = 10.dp): Modifier {
    val color = MaterialTheme.colorScheme.outline
    return drawWithContent {
        drawContent()
        val scroll = state.scrollIndicatorState ?: return@drawWithContent
        val content = scroll.contentSize.toFloat()
        // Unknown until the first measure, when both are at their maximum
        if (content <= scroll.viewportSize || scroll.contentSize == Int.MAX_VALUE) return@drawWithContent
        val width = 4.dp.toPx()
        val x = size.width + beside.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(
                x = if (layoutDirection == LayoutDirection.Ltr) x else size.width - x - width,
                y = size.height * scroll.scrollOffset / content
            ),
            size = Size(width, size.height * scroll.viewportSize / content),
            cornerRadius = CornerRadius(width / 2)
        )
    }
}

/** For code that scrolls sideways. It opens at the start of its lines, in Arabic and Persian the far end. */
@Composable
fun rememberCodeScrollState(): ScrollState =
    rememberScrollState(if (LocalLayoutDirection.current == LayoutDirection.Rtl) Int.MAX_VALUE else 0)
