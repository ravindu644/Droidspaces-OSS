package com.droidspaces.app.ui.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Small "status pill": a bold label in a tinted rounded chip.
 * Previously copy-pasted verbatim in ContainerCard, DroidspacesStatusCard and
 * RootfsRepoSheet. The caller supplies the already-formatted [label] (some sites
 * uppercase it, some don't) and the accent [color].
 *
 * [busy] swaps the label for a spinner while an operation runs. The label stays
 * laid out, only hidden, so the pill keeps its width and nothing beside it moves
 * under the user's finger. The two fade into each other.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StatusPill(
    label: String,
    color: Color,
    modifier: Modifier = Modifier,
    busy: Boolean = false,
) {
    val labelAlpha by animateFloatAsState(
        targetValue = if (busy) 0f else 1f,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "pill_busy"
    )
    Surface(
        modifier = modifier,
        color = color.copy(alpha = 0.1f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.2f))
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.5.sp,
                color = color,
                modifier = Modifier.alpha(labelAlpha)
            )
            if (labelAlpha < 1f) {
                // Not the shared LoadingIndicator: its smallest size is 16.dp, taller
                // than the label, and the morphing shape is unreadable this small.
                CircularProgressIndicator(
                    modifier = Modifier.size(10.dp).alpha(1f - labelAlpha),
                    color = color,
                    strokeWidth = 1.5.dp
                )
            }
        }
    }
}
