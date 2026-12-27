package com.droidspaces.app.ui.util

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/** One card in an animated list. [item] is the last data seen, so a removed card can still draw while it leaves. */
class AnimatedEntry<T>(val key: Any, item: T, visible: Boolean) {
    var item by mutableStateOf(item)
        internal set
    val state = MutableTransitionState(visible).apply { targetState = true }
}

/**
 * The live [items] plus the removed ones still playing their exit, each kept where it
 * was. Lists of cards animate through height rather than Modifier.animateItem(): its
 * placement spec also animates every card pushed by a neighbour's size change, so the
 * cards below an opening drawer chase its edge and overlap it.
 *
 * Cards present on the first composition start shown, so nothing animates on launch. While the page
 * is still [loading] that moment is yet to come.
 */
@Composable
fun <T> rememberAnimatedEntries(items: List<T>, loading: Boolean = false, key: (T) -> Any): List<AnimatedEntry<T>> {
    val holder = remember { EntryHolder<T>() }
    return holder.update(items, loading, key)
}

private class EntryHolder<T> {
    private var entries: List<AnimatedEntry<T>> = emptyList()
    private var first = true

    fun update(items: List<T>, loading: Boolean, key: (T) -> Any): List<AnimatedEntry<T>> {
        val old = entries.associateBy { it.key }
        val merged = items.mapTo(mutableListOf()) { item ->
            val k = key(item)
            old[k]?.also { it.item = item; it.state.targetState = true }
                ?: AnimatedEntry(k, item, visible = first)
        }
        first = first && loading
        val live = merged.mapTo(HashSet()) { it.key }

        // A removed card stays right after whatever preceded it, until its exit ends.
        // Reading the transition state here recomposes us when it does, which prunes it.
        entries.forEachIndexed { i, e ->
            if (e.key in live) return@forEachIndexed
            e.state.targetState = false
            if (e.state.isIdle && !e.state.currentState) return@forEachIndexed
            val before = entries.subList(0, i).lastOrNull { it in merged }
            merged.add(if (before == null) 0 else merged.indexOf(before) + 1, e)
        }
        entries = merged
        return merged
    }
}

/**
 * Grows a card in from the top and shrinks it out the same way, with the drawer's timing.
 * The gap below a card belongs to its [SettingsGroup][com.droidspaces.app.ui.component.SettingsGroup],
 * so it collapses with the card. Lists using this have no spacedBy().
 */
@Composable
fun AnimatedListEntry(entry: AnimatedEntry<*>, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visibleState = entry.state,
        modifier = modifier,
        enter = expandVertically(motion.defaultSpatialSpec(), expandFrom = Alignment.Top) + fadeIn(motion.defaultEffectsSpec()),
        exit = shrinkVertically(motion.defaultSpatialSpec(), shrinkTowards = Alignment.Top) + fadeOut(motion.defaultEffectsSpec())
    ) {
        content()
    }
}
