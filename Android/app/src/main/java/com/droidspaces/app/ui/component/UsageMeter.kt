package com.droidspaces.app.ui.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * How much of something is in use: a label and a value over a bar. [stacked] puts the value under
 * its label, for two meters side by side. The bar eases to each new reading, the number just changes.
 * [live] is that of [LiveText]: until then the bar is empty and the value's place free. An [old] value is
 * dimmed there too, and the bar with it.
 */
@Composable
fun UsageMeter(
    label: String, value: String, fraction: Float, modifier: Modifier = Modifier, stacked: Boolean = false, live: Boolean = true, old: Boolean = false
) {
    val shown by animateFloatAsState(
        fraction.coerceIn(0f, 1f), MaterialTheme.motionScheme.defaultSpatialSpec(), label = "usage"
    )
    // Dimmed at once, as the value is in LiveText
    val strength = animateFloatAsState(
        if (old) 0.38f else 1f, if (old) snap() else MaterialTheme.motionScheme.defaultEffectsSpec(), label = "strength"
    )
    Column(modifier.semantics(mergeDescendants = true) {}) {
        if (stacked) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LiveText(value, live, MaterialTheme.typography.titleMedium, Modifier.easeHeight(), sign = false, old = old)
        } else {
            FactLine(label, value, live = live, old = old)
        }
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { shown },
            modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = if (old) 0.38f else strength.value },
            trackColor = MaterialTheme.colorScheme.secondaryContainer,
            // Material adds the round caps to the gap, so this is what makes the track unbroken
            gapSize = (-4).dp,
            drawStopIndicator = {}
        )
    }
}
