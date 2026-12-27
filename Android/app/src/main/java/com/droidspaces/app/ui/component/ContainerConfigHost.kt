package com.droidspaces.app.ui.component

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.droidspaces.app.R
import com.droidspaces.app.ui.util.rememberClearFocus
import com.droidspaces.app.util.ConfigErrors
import com.droidspaces.app.util.ContainerConfigState
import com.droidspaces.app.util.ContainerInfo

enum class ConfigPage { Root, Network, Env, Privileged, Mounts, Cores, Unprivileged }

/**
 * The container config screen and the pages it opens, shared by the create
 * wizard and the edit screen.
 *
 * The pages are not navigation destinations. Both screens keep the form in
 * plain remember, which a navigation push would dispose, taking every unsaved
 * edit with it. So the pages switch inside this one destination and edit the
 * same [state]. Every page edits a draft and hands it back on the way out,
 * unless the page's own rules fail, in which case leaving asks first. See
 * [DraftPageScaffold].
 */
@Composable
fun ContainerConfigHost(
    title: String,
    onBack: () -> Unit,
    bottomBar: @Composable () -> Unit,
    state: ContainerConfigState,
    onStateChange: (ContainerConfigState) -> Unit,
    installedContainers: List<ContainerInfo>,
    selfName: String,
    errors: ConfigErrors,
    unsaved: Boolean = false,
    leadingContent: @Composable ColumnScope.() -> Unit = {},
    // The page that converts the container between types, handed its own way out.
    // Only an installed container has one: the wizard picks the type on a step of its own.
    typePage: (@Composable (onClose: () -> Unit) -> Unit)? = null,
) {
    val clearFocus = rememberClearFocus()
    var page by rememberSaveable { mutableStateOf(ConfigPage.Root) }
    // Held here, not in the root page, so coming back from a page lands where the user left.
    val rootScroll = rememberScrollState()
    val open: (ConfigPage) -> Unit = { clearFocus(); page = it }
    val close = { clearFocus(); page = ConfigPage.Root }
    // The root leaves composition while a page shows, which would reset its
    // rememberSaveable state (the PIDs switch, an open confirm dialog) on every
    // round trip. The holder keeps it. Only the root: a page's draft starts
    // fresh each time it opens.
    val saved = rememberSaveableStateHolder()
    // Read once as the screen opens, so the Pin to cores page has them the moment it shows.
    var cores by remember { mutableStateOf(emptyList<Core>()) }
    LaunchedEffect(Unit) { cores = readCores() }

    // The motion the navigation graph gives every pushed screen, so a page opens like one: it slides
    // in from the end while the form drifts back a quarter of its width and dims. Back is the reverse.
    val slide = MaterialTheme.motionScheme.slowSpatialSpec<IntOffset>()
    val dim = MaterialTheme.motionScheme.slowEffectsSpec<Float>()
    AnimatedContent(
        targetState = page,
        transitionSpec = {
            if (targetState != ConfigPage.Root) {
                slideIntoContainer(SlideDirection.Start, slide) togetherWith
                    slideOutOfContainer(SlideDirection.Start, slide) { it / 4 } + fadeOut(dim, targetAlpha = 0.6f)
            } else {
                slideIntoContainer(SlideDirection.End, slide) { it / 4 } + fadeIn(dim, initialAlpha = 0.6f) togetherWith
                    slideOutOfContainer(SlideDirection.End, slide)
            }.apply { targetContentZIndex = if (targetState == ConfigPage.Root) 0f else 1f }
        },
        label = "config_page"
    ) { current ->
        // Only the page being shown handles back; one still fading out must not
        // take the press meant for the screen.
        CompositionLocalProvider(LocalPageActive provides (current == page)) {
            when (current) {
                ConfigPage.Root -> saved.SaveableStateProvider(ConfigPage.Root) {
                    // Leaving with edits not saved asks first, as a page with a draft does.
                    // With nothing to lose, back stays the navigation's.
                    var askDiscard by rememberSaveable { mutableStateOf(false) }
                    BackHandler(enabled = unsaved && LocalPageActive.current) { clearFocus(); askDiscard = true }
                    if (askDiscard) {
                        DiscardEditsDialog(
                            explicit = true,
                            onDiscard = { askDiscard = false; onBack() },
                            onKeepEditing = { askDiscard = false }
                        )
                    }
                    ConfigPageScaffold(
                        title = title,
                        onBack = { clearFocus(); if (unsaved) askDiscard = true else onBack() },
                        bottomBar = bottomBar,
                        scrollState = rootScroll
                    ) {
                        Spacer(Modifier.height(8.dp))
                        leadingContent()
                        ContainerConfigForm(
                            state = state,
                            onStateChange = onStateChange,
                            onOpenPage = open,
                            showTypeRow = typePage != null,
                            errors = errors
                        )
                    }
                }
                ConfigPage.Network -> NetworkModePage(
                    state = state,
                    // Only the network fields: the rest of the state may have been
                    // corrected for this kernel while the page was open.
                    onSave = { onStateChange(state.withNetworkOf(it)); close() },
                    onClose = close,
                    installedContainers = installedContainers,
                    selfName = selfName
                )
                ConfigPage.Env -> EnvironmentVariablesPage(
                    initial = state.envFileContent.orEmpty(),
                    onSave = { onStateChange(state.copy(envFileContent = it)); close() },
                    onClose = close
                )
                ConfigPage.Privileged -> PrivilegedModePage(
                    initial = state.privileged,
                    onApply = { onStateChange(state.copy(privileged = it)); close() },
                    onClose = close
                )
                ConfigPage.Cores -> CorePinPage(
                    initial = state.cpusetCpus,
                    cores = cores,
                    onSave = { onStateChange(state.copy(cpusetCpus = it)); close() },
                    onClose = close
                )
                ConfigPage.Unprivileged -> typePage?.invoke(close)
                ConfigPage.Mounts -> BindMountsPage(
                    mounts = state.bindMounts,
                    unprivileged = state.unprivileged,
                    onSave = { onStateChange(state.copy(bindMounts = it)); close() },
                    onClose = close
                )
            }
        }
    }
}

/** Whether the page reading it is the one on screen, rather than one fading out. */
val LocalPageActive = staticCompositionLocalOf { true }

/**
 * Top bar, optional bottom bar and a scrolling body, with the keyboard handled:
 * the body pads for the IME (less whatever the bottom bar already covers), so
 * a focused field scrolls into view above it. Without a bottom bar the body
 * also clears the navigation bar itself. Set [scrollable] false when the body
 * fills the height with a weighted child instead.
 */
@Composable
fun ConfigPageScaffold(
    title: String,
    onBack: () -> Unit,
    bottomBar: (@Composable () -> Unit)? = null,
    scrollable: Boolean = true,
    scrollState: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    Scaffold(
        topBar = { DsTopBar(title, onBack = onBack) },
        bottomBar = { bottomBar?.invoke() },
        contentWindowInsets = WindowInsets(0)
    ) { inner ->
        Box(
            modifier = Modifier
                .padding(inner)
                .consumeWindowInsets(inner)
                .windowInsetsPadding(
                    if (bottomBar == null) WindowInsets.ime.union(WindowInsets.navigationBars) else WindowInsets.ime
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (scrollable) Modifier.verticalScroll(scrollState) else Modifier),
                content = content
            )
        }
    }
}

/**
 * The shell every config page shares: the page edits a draft, and leaving it
 * keeps the draft when [canSave] says it would save. When it would not, back,
 * from the arrow or the system, asks "Discard edits?" instead, so no page can
 * leave broken settings behind.
 *
 * [confirmLabel] is for the one page whose edits need an explicit go-ahead
 * (privileged mode): it gets a bar with that button, grey until something
 * changed and the page's rules pass, and back never keeps its draft.
 *
 * [onRefused] runs when leaving had to ask, for a page that waits until then to
 * say what is missing.
 */
@Composable
fun DraftPageScaffold(
    title: String,
    dirty: Boolean,
    canSave: Boolean,
    onSave: () -> Unit,
    onClose: () -> Unit,
    scrollable: Boolean = true,
    confirmLabel: String? = null,
    onRefused: () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val clearFocus = rememberClearFocus()
    val back = rememberDraftBack(
        dirty = dirty,
        keep = if (confirmLabel == null && canSave) onSave else null,
        explicit = confirmLabel != null,
        onClose = onClose,
        onRefused = onRefused
    )
    ConfigPageScaffold(
        title = title,
        onBack = { clearFocus(); back() },
        scrollable = scrollable,
        bottomBar = confirmLabel?.let { label ->
            {
                PrimaryActionBottomBar(
                    label = label,
                    icon = Icons.Outlined.Check,
                    onClick = { clearFocus(); onSave() },
                    enabled = dirty && canSave
                )
            }
        },
        content = content
    )
}

/**
 * Asked when leaving a page whose edits will not be kept: [explicit] for a
 * page that was not applied with its button, otherwise one whose settings
 * break its rules.
 */
@Composable
fun DiscardEditsDialog(explicit: Boolean, onDiscard: () -> Unit, onKeepEditing: () -> Unit) {
    val context = LocalContext.current
    DsDialog(
        onDismiss = onKeepEditing,
        footer = {
            DialogFooterRow(
                dismissLabel = context.getString(R.string.keep_editing),
                confirmLabel = context.getString(R.string.discard),
                onDismiss = onKeepEditing,
                onConfirm = onDiscard,
                destructive = true
            )
        }
    ) {
        Text(
            context.getString(R.string.discard_edits_title),
            style = MaterialTheme.typography.titleLarge
        )
        Text(
            context.getString(if (explicit) R.string.discard_edits_body else R.string.discard_invalid_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Back for a page with a draft: close when nothing changed, [keep] the draft
 * when it can be kept, otherwise ask with [DiscardEditsDialog]. Returns the
 * function the top bar's arrow calls, so both paths behave the same.
 */
@Composable
fun rememberDraftBack(dirty: Boolean, keep: (() -> Unit)?, explicit: Boolean, onClose: () -> Unit, onRefused: () -> Unit = {}): () -> Unit {
    var asking by rememberSaveable { mutableStateOf(false) }
    val back = {
        when {
            !dirty -> onClose()
            keep != null -> keep()
            else -> { onRefused(); asking = true }
        }
    }
    BackHandler(enabled = LocalPageActive.current, onBack = back)
    if (asking) {
        DiscardEditsDialog(
            explicit = explicit,
            onDiscard = { asking = false; onClose() },
            onKeepEditing = { asking = false }
        )
    }
    return back
}
