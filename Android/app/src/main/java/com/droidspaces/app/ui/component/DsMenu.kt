package com.droidspaces.app.ui.component

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp

/**
 * Where a menu stops. A menu of actions shows all of them when there is [room]. A menu that picks a
 * value can be any length, so it stops in the middle of its item number [most], the seventh: a cut
 * item says that the menu goes on. With less room than either needs, in the middle of the last item
 * that gets that far. From the [heights] the items really have, which grow with the font and with a
 * label that wraps. The gaps between groups are not counted: they only make the cut item show a
 * little less than half.
 */
internal fun menuCut(heights: IntArray, room: Int, most: Int = Int.MAX_VALUE): Int {
    if (heights.size < most && heights.sum() <= room) return room
    return heights.take(most).mapIndexed { index, height -> heights.take(index).sum() + height / 2 }.lastOrNull { it <= room } ?: room
}

/** Stops a menu at its [menuCut]. Goes before the scroll. */
private fun Modifier.cutWhereItGoesOn(heights: IntArray, most: Int) = layout { measurable, constraints ->
    fun measure(): Placeable =
        measurable.measure(constraints.copy(minHeight = 0, maxHeight = menuCut(heights, constraints.maxHeight, most)))
    // Twice in one pass, so no frame shows the first answer: that one only fills in the heights. The items
    // are not measured again for the second, a scroll never passes its own height on to them
    measure()
    val menu = measure()
    layout(menu.width, menu.height) { menu.place(0, 0) }
}

/** One line of a [DsMenu]. In a menu that picks a value there is no [icon], and [selected] says whether this is the current one. */
class DsMenuItem(val label: String, val icon: Painter?, val selected: Boolean? = null, val onClick: () -> Unit)

/**
 * The menu behind three dots, or the one that picks a value. [items] stand in one group, another
 * kind of action in a second one ([more]); what [destructive] deletes stands last, alone in its own,
 * and still asks before it does. Goes in a Box with the button that opens it.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DsMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    items: List<DsMenuItem>,
    destructive: DsMenuItem? = null,
    more: List<DsMenuItem> = emptyList(),
    labelStyle: TextStyle = MaterialTheme.typography.bodyLarge
) {
    val groups = listOf(items, more, listOfNotNull(destructive)).filter { it.isNotEmpty() }
    val shape = MaterialTheme.shapes.large
    DropdownMenuPopup(expanded = expanded, onDismissRequest = onDismiss) {
        // Measured again when the window changes, or when an open menu gets more items. A scroll cuts off
        // the shadows above and below it, so a menu that turns out to fit goes without one
        val count = groups.sumOf { it.size }
        val scroll = remember(LocalConfiguration.current, count) { ScrollState(0) }
        val heights = remember(count) { IntArray(count) }
        // Six and a half values to pick from, every action there is room for
        val most = if (groups.any { group -> group.any { it.selected != null } }) 7 else Int.MAX_VALUE
        val list = if (scroll.maxValue == 0) Modifier else
            Modifier.cutWhereItGoesOn(heights, most).scrollbar(scroll, beside = (-8).dp).verticalScroll(scroll)
        // One group keeps its corners in place and scrolls inside. Several scroll as they are
        val alone = groups.size == 1
        Column(if (alone) Modifier else list) {
            groups.forEachIndexed { index, group ->
                val before = groups.take(index).sumOf { it.size }
                if (index > 0) Spacer(Modifier.height(4.dp))
                DropdownMenuGroup(
                    shapes = MenuGroupShapes(shape, shape),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
                ) {
                    Column(if (alone) list else Modifier) {
                        group.forEachIndexed { place, item ->
                            val onClick = {
                                onDismiss()
                                item.onClick()
                            }
                            val measured = Modifier.onSizeChanged { heights[before + place] = it.height }
                            if (item.selected != null) {
                                PickMenuItem(item.label, item.selected, labelStyle, measured, onClick)
                            } else {
                                val color = if (item === destructive) MaterialTheme.colorScheme.error else null
                                DropdownMenuItem(
                                    text = { Text(item.label, style = labelStyle) },
                                    onClick = onClick,
                                    modifier = measured,
                                    shape = MaterialTheme.shapes.medium,
                                    leadingIcon = item.icon?.let { { Icon(it, contentDescription = null, modifier = Modifier.size(24.dp)) } },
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
    }
}

/**
 * One value of a menu that picks one, the current one filled, with a tick. Material's selectable item,
 * because TalkBack reads it as selected or not.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PickMenuItem(label: String, selected: Boolean, labelStyle: TextStyle, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    DropdownMenuItem(
        selected = selected,
        onClick = onClick,
        modifier = modifier,
        text = { Text(label, style = labelStyle) },
        shapes = MenuDefaults.itemShapes(MaterialTheme.shapes.medium, MaterialTheme.shapes.medium),
        // Holds the tick's place, so every label starts on one line
        leadingIcon = { Spacer(Modifier.size(24.dp)) },
        selectedLeadingIcon = { Icon(Icons.Outlined.Check, contentDescription = null) },
        colors = MenuDefaults.selectableItemColors(
            textColor = colors.onSurface,
            containerColor = Color.Transparent,
            selectedContainerColor = colors.secondaryContainer,
            selectedTextColor = colors.onSecondaryContainer,
            selectedLeadingIconColor = colors.onSecondaryContainer
        )
    )
}
