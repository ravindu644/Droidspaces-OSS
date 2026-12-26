package com.droidspaces.app.ui.component

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.droidspaces.app.R

/** The cross beside the title of what closes from the top: a log sheet, the About page. */
@Composable
fun DialogCloseButton(onClick: () -> Unit, enabled: Boolean = true) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.close))
    }
}
