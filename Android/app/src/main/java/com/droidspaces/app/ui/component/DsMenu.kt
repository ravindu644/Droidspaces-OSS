package com.droidspaces.app.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.MenuGroupShapes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.dp

/** One line of a [DsMenu]. In a menu that picks a value, the current one is [selected]: filled, with a tick. */
class DsMenuItem(val label: String, val icon: Painter?, val selected: Boolean = false, val onClick: () -> Unit)

/**
 * The menu behind three dots. [items] stand in one group, another kind of action in a second one
 * ([more]); what [destructive] deletes stands last, alone in its own, and still asks before it does.
 * Goes in a Box with the button that opens it.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DsMenu(expanded: Boolean, onDismiss: () -> Unit, items: List<DsMenuItem>, destructive: DsMenuItem? = null, more: List<DsMenuItem> = emptyList()) {
    val groups = listOf(items, more, listOfNotNull(destructive)).filter { it.isNotEmpty() }
    val picked = items.any { it.selected }
    val shape = MaterialTheme.shapes.large
    DropdownMenuPopup(expanded = expanded, onDismissRequest = onDismiss) {
        // The popup squeezes a menu that is taller than the window, so there it scrolls
        Column(if (isShortHeight()) Modifier.verticalScroll(rememberScrollState()) else Modifier) {
            groups.forEachIndexed { index, group ->
                if (index > 0) Spacer(Modifier.height(4.dp))
                DropdownMenuGroup(
                    shapes = MenuGroupShapes(shape, shape),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
                ) {
                    group.forEach { item ->
                        val color = when {
                            item === destructive -> MaterialTheme.colorScheme.error
                            item.selected -> MaterialTheme.colorScheme.onSecondaryContainer
                            else -> null
                        }
                        DropdownMenuItem(
                            text = { Text(item.label, style = MaterialTheme.typography.bodyLarge) },
                            onClick = {
                                onDismiss()
                                item.onClick()
                            },
                            modifier = if (item.selected) Modifier.background(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.medium) else Modifier,
                            shape = MaterialTheme.shapes.medium,
                            leadingIcon = when {
                                item.icon != null -> { { Icon(item.icon, contentDescription = null, modifier = Modifier.size(24.dp)) } }
                                item.selected -> { { Icon(Icons.Outlined.Check, contentDescription = null) } }
                                // The labels stay on one line, with the tick or without
                                picked -> { { Spacer(Modifier.size(24.dp)) } }
                                else -> null
                            },
                            colors = MenuDefaults.itemColors(
                                textColor = color ?: MaterialTheme.colorScheme.onSurface,
                                leadingIconColor = color ?: MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                    }
                }
            }
        }
    }
}
