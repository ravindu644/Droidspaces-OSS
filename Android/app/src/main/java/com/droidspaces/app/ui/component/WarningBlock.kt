package com.droidspaces.app.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.droidspaces.app.ui.theme.onWarningContainer
import com.droidspaces.app.ui.theme.warningContainer

/** What a [WarningBlock] says before anyone reads it. A wrong value is none of these, it is an error on its field. */
enum class BlockMeaning(val icon: ImageVector) {
    /** Good to know, asks for nothing. */
    Info(Icons.Outlined.Info),
    /** A good result. */
    Success(Icons.Outlined.CheckCircle),
    /** Works, with a risk or a limit. Never blocks anything. */
    Caution(Icons.Outlined.WarningAmber),
    /** Blocked, failed or dangerous. */
    Danger(Icons.Outlined.ErrorOutline),
}

/**
 * The coloured box for what people must not miss. The icon stands at the start of the first line
 * and the text runs under it from edge to edge, so a long one never sits in a narrow column.
 * Without a [title] a short text stands beside the icon. Inside a group, [shape] is a row's.
 */
@Composable
fun WarningBlock(
    meaning: BlockMeaning,
    text: String,
    modifier: Modifier = Modifier,
    title: String? = null,
    icon: ImageVector = meaning.icon,
    // extraSmall for a box that opens under its switch, as one more row of the group
    shape: Shape = MaterialTheme.shapes.largeIncreased,
) {
    val colors = MaterialTheme.colorScheme
    val (container, content) = when (meaning) {
        BlockMeaning.Info -> colors.tertiaryContainer to colors.onTertiaryContainer
        BlockMeaning.Success -> colors.primaryContainer to colors.onPrimaryContainer
        BlockMeaning.Caution -> colors.warningContainer to colors.onWarningContainer
        BlockMeaning.Danger -> colors.errorContainer to colors.onErrorContainer
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(container, shape)
            .padding(rowInset(), 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            // A title that wraps keeps the icon on its first line
            verticalAlignment = if (title != null) Alignment.Top else Alignment.CenterVertically
        ) {
            // As tall as the first line, which a large font makes taller than the icon
            val line = with(LocalDensity.current) { MaterialTheme.typography.titleMedium.lineHeight.toDp() }
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.heightIn(min = line))
            Text(
                title ?: text,
                style = if (title != null) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                color = content,
                modifier = Modifier.weight(1f)
            )
        }
        if (title != null) Text(text, style = MaterialTheme.typography.bodyMedium, color = content)
    }
}
