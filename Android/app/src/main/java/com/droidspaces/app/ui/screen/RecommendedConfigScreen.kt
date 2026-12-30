package com.droidspaces.app.ui.screen

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.droidspaces.app.R
import com.droidspaces.app.ui.component.BlockMeaning
import com.droidspaces.app.ui.component.DsTopBar
import com.droidspaces.app.ui.component.PrimaryActionBottomBar
import com.droidspaces.app.ui.component.SetupBody
import com.droidspaces.app.ui.component.SetupHero
import com.droidspaces.app.ui.component.SetupPage
import com.droidspaces.app.ui.component.WarningBlock
import com.droidspaces.app.ui.component.isShortHeight
import com.droidspaces.app.ui.component.screenGutter
import com.droidspaces.app.ui.theme.onWarningContainer
import com.droidspaces.app.ui.theme.warningContainer

/**
 * The first page of the wizard when the archive carried its own container.config. Everything in it
 * is applied as is, hardware access and privileged mode included, so this page is the one gate. It
 * comes before the name, because the name and the type are filled in too.
 */
@Composable
fun RecommendedConfigScreen(onNext: () -> Unit, onClose: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Scaffold(
        containerColor = Color.Transparent,
        topBar = { DsTopBar(stringResource(R.string.container_setup), onBack = onClose, close = true) },
        bottomBar = {
            PrimaryActionBottomBar(
                label = stringResource(R.string.rootfs_config_review),
                icon = Icons.AutoMirrored.Outlined.ArrowForward,
                onClick = onNext
            )
        }
    ) { innerPadding ->
        if (isShortHeight()) {
            // The hero would push the warning off a short window
            Column(Modifier.padding(innerPadding).verticalScroll(rememberScrollState()).padding(horizontal = screenGutter())) {
                WarningBlock(
                    BlockMeaning.Caution,
                    stringResource(R.string.rootfs_config_applied),
                    title = stringResource(R.string.rootfs_config_loaded_title)
                )
            }
            return@Scaffold
        }
        SetupPage(innerPadding = innerPadding) {
            // Not in SetupFrame, whose text block has one height for every state of a page: this page
            // has one state, and nobody should miss the end of what it says
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                SetupHero(
                    loading = false,
                    glyph = Icons.Outlined.WarningAmber,
                    container = scheme.warningContainer,
                    onContainer = scheme.onWarningContainer
                )
                Text(
                    stringResource(R.string.rootfs_config_loaded_title),
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 32.dp, bottom = 12.dp)
                )
                SetupBody(stringResource(R.string.rootfs_config_applied))
            }
        }
    }
}
