package com.droidspaces.app.ui.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.droidspaces.app.ui.theme.ThemePalette

/**
 * One palette in the accent colour picker: the primary over the tertiary at the left and the
 * secondary at the right. The picked one gets a ring and a tick, which fade in.
 */
@Composable
fun ColorPaletteSwatch(palette: ThemePalette, selected: Boolean, onClick: () -> Unit) {
    val (primary, secondary, tertiary) = palette.swatch
    val picked by animateFloatAsState(
        if (selected) 1f else 0f, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "swatch_picked"
    )
    Canvas(
        Modifier
            .size(60.dp)
            .clip(CircleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = palette.displayName }
    ) {
        val edge = 4.dp.toPx()
        val circle = Size(size.width - 2 * edge, size.height - 2 * edge)
        fun slice(color: Color, start: Float, sweep: Float) =
            drawArc(color, start, sweep, useCenter = true, topLeft = Offset(edge, edge), size = circle)
        slice(primary, 180f, 180f)
        slice(secondary, 0f, 90f)
        slice(tertiary, 90f, 90f)

        if (picked == 0f) return@Canvas
        val ring = 3.dp.toPx()
        drawCircle(primary, radius = (size.width - ring) / 2, alpha = picked, style = Stroke(ring))
        // Black and white, not theme roles: the tick stands on the palette's colours, not on the app's
        drawCircle(Color.Black, radius = 12.dp.toPx(), alpha = picked * 0.5f)
        val tick = Path().apply {
            moveTo(24.5.dp.toPx(), 30.5.dp.toPx())
            lineTo(28.5.dp.toPx(), 34.5.dp.toPx())
            lineTo(36.dp.toPx(), 26.5.dp.toPx())
        }
        drawPath(tick, Color.White, alpha = picked, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
