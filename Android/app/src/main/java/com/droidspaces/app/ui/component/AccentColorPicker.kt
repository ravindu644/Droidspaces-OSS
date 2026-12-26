package com.droidspaces.app.ui.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Colorize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.droidspaces.app.R
import com.droidspaces.app.ui.theme.ThemePalette

/** One row of a settings group: the picked palette's name over the swatches, which scroll sideways. */
@Composable
fun AccentColorPicker(selectedPalette: ThemePalette, onPaletteSelected: (ThemePalette) -> Unit) {
    Column(Modifier.groupRow()) {
        GroupRow(
            title = stringResource(R.string.accent_color),
            leading = { RowIcon(Icons.Outlined.Colorize) },
            supporting = selectedPalette.displayName
        )
        LazyRow(
            modifier = Modifier.selectableGroup(),
            // A swatch keeps 4 around itself for its ring, so the circles start on the row's own line
            contentPadding = PaddingValues(start = rowInset() - 4.dp, end = rowInset() - 4.dp, bottom = 12.dp)
        ) {
            items(ThemePalette.entries, key = { it.name }) { palette ->
                ColorPaletteSwatch(palette, selected = palette == selectedPalette, onClick = { onPaletteSelected(palette) })
            }
        }
    }
}
