package com.droidspaces.app.ui.screen

import android.graphics.BitmapFactory
import android.os.Build
import android.util.Base64
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.BrightnessAuto
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeveloperBoard
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.FontDownload
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LowPriority
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.droidspaces.app.BuildConfig
import com.droidspaces.app.R
import com.droidspaces.app.ui.component.AccentColorPicker
import com.droidspaces.app.ui.component.BlockMeaning
import com.droidspaces.app.ui.component.BugReportDialog
import com.droidspaces.app.ui.component.DialogCloseButton
import com.droidspaces.app.ui.component.DialogFooterRow
import com.droidspaces.app.ui.component.DialogListHeight
import com.droidspaces.app.ui.component.DsDialog
import com.droidspaces.app.ui.component.DsSnackbarHost
import com.droidspaces.app.ui.component.DsTopBar
import com.droidspaces.app.ui.component.GroupGap
import com.droidspaces.app.ui.component.GroupHeader
import com.droidspaces.app.ui.component.GroupRow
import com.droidspaces.app.ui.component.NavRow
import com.droidspaces.app.ui.component.RadioRow
import com.droidspaces.app.ui.component.RowGroup
import com.droidspaces.app.ui.component.RowIcon
import com.droidspaces.app.ui.component.SettingsGroup
import com.droidspaces.app.ui.component.SwitchItem
import com.droidspaces.app.ui.component.WarningBlock
import com.droidspaces.app.ui.component.groupRow
import com.droidspaces.app.ui.component.screenGutter
import com.droidspaces.app.ui.component.scrollbar
import com.droidspaces.app.ui.theme.DsIcons
import com.droidspaces.app.ui.theme.rememberThemeState
import com.droidspaces.app.ui.util.showError
import com.droidspaces.app.ui.viewmodel.AppStateViewModel
import com.droidspaces.app.ui.viewmodel.BackendUpdate
import com.droidspaces.app.util.Contributor
import com.droidspaces.app.util.ContributorManager
import com.droidspaces.app.util.DeviceArch
import com.droidspaces.app.util.HostCapabilities
import com.droidspaces.app.util.LocaleHelper
import com.droidspaces.app.util.PreferencesManager
import com.droidspaces.app.util.SymlinkInstaller
import com.droidspaces.app.util.openUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(
    appStateViewModel: AppStateViewModel,
    onBack: () -> Unit,
    onNavigateToInstallation: () -> Unit = {},
    onNavigateToRequirements: () -> Unit = {},
    onNavigateToAutoBootPriority: () -> Unit = {},
    onNavigateToTerminalAppearance: () -> Unit = {}
) {
    val context = LocalContext.current
    val prefsManager = remember { PreferencesManager.getInstance(context) }
    val isRootAvailable = appStateViewModel.isRootAvailable
    // Boot order is pointless when nothing can boot: no root, or a kernel that
    // failed a MUST HAVE probe. Same dimming as the reinstall row above.
    val caps by HostCapabilities.state.collectAsState()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    // Why a row that needs root is grey, in place of what it does
    val noRoot = context.getString(R.string.root_unavailable).takeIf { !isRootAvailable }
    val noKernel = context.getString(R.string.kernel_unsupported).takeIf { caps?.requirementsMet == false }

    val themeState = rememberThemeState()
    val followSystemTheme = themeState.followSystemTheme
    val darkTheme = themeState.darkTheme
    val amoledMode = themeState.amoledMode
    val useDynamicColor = themeState.useDynamicColor

    // About dialog state
    var showAboutDialog by remember { mutableStateOf(false) }

    // Bug Report dialog state
    var showBugReportDialog by remember { mutableStateOf(false) }

    // Language picker state
    var showLanguageDialog by remember { mutableStateOf(false) }
    var chosenLanguage by remember { mutableStateOf<String?>(null) }
    var currentAppLocale by remember { mutableStateOf(LocaleHelper.getCurrentAppLocale(context)) }

    // Collected, as both are also read back from the disk while the page is open
    val isDaemonModeEnabled by prefsManager.daemonModeFlow
        .collectAsStateWithLifecycle(initialValue = prefsManager.isDaemonModeEnabled)
    val isSymlinkEnabled by prefsManager.symlinkEnabledFlow
        .collectAsStateWithLifecycle(initialValue = prefsManager.isSymlinkEnabled)
    // Flips with the tap, and back when the root command behind it fails
    var systemPath by remember(isSymlinkEnabled) { mutableStateOf(isSymlinkEnabled) }
    var systemPathJob by remember { mutableStateOf<Job?>(null) }
    // Not saveable: only for the visit in which the switch was turned on
    var showSystemPathWarning by remember { mutableStateOf(false) }
    val treatAs64Bit by prefsManager.treatAs64BitFlow
        .collectAsStateWithLifecycle(initialValue = prefsManager.treatAs64Bit)

    // Listen for locale changes and sync daemon mode from disk
    LaunchedEffect(Unit) {
        currentAppLocale = LocaleHelper.getCurrentAppLocale(context)
        withContext(Dispatchers.IO) {
            prefsManager.syncDaemonModeFromDisk()
            prefsManager.syncSymlinkFromDisk()
        }
    }

    Scaffold(
        topBar = { DsTopBar(context.getString(R.string.settings), onBack = onBack) },
        snackbarHost = { DsSnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
        ) {
            GroupHeader(context.getString(R.string.backend_section))
            SettingsGroup {
                NavRow(
                    icon = Icons.Outlined.Build,
                    title = context.getString(R.string.reinstall_backend),
                    summary = noRoot ?: context.getString(R.string.reinstall_backend_description),
                    enabled = isRootAvailable,
                    onClick = onNavigateToInstallation
                )
                SwitchItem(
                    icon = DsIcons.Logo,
                    title = context.getString(R.string.daemon_mode),
                    summary = noRoot ?: context.getString(R.string.daemon_mode_summary),
                    checked = isDaemonModeEnabled,
                    enabled = isRootAvailable,
                    onCheckedChange = { checked ->
                        scope.launch { prefsManager.setDaemonModeEnabled(checked) }
                    }
                )
                val isBackendAvailable = appStateViewModel.isBackendAvailable
                SwitchItem(
                    icon = Icons.Outlined.Link,
                    title = context.getString(R.string.system_path),
                    summary = noRoot
                        ?: context.getString(R.string.backend_not_available).takeIf { !isBackendAvailable }
                        ?: context.getString(R.string.system_path_summary),
                    checked = systemPath,
                    enabled = isRootAvailable && isBackendAvailable,
                    onCheckedChange = change@{ checked ->
                        // Two of these at once would remove what the other just made
                        if (systemPathJob?.isActive == true) return@change
                        systemPath = checked
                        showSystemPathWarning = checked
                        systemPathJob = scope.launch {
                            val ok = withContext(Dispatchers.IO) {
                                if (checked) SymlinkInstaller.enable() else SymlinkInstaller.disable()
                            }
                            if (ok) {
                                prefsManager.isSymlinkEnabled = checked
                            } else {
                                systemPath = !checked
                                showSystemPathWarning = false
                                scope.showError(
                                    snackbarHostState,
                                    context.getString(if (checked) R.string.system_path_add_failed else R.string.system_path_remove_failed)
                                )
                            }
                        }
                    }
                )
                val motion = MaterialTheme.motionScheme
                AnimatedVisibility(
                    visible = showSystemPathWarning,
                    enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
                    exit = shrinkVertically(motion.defaultSpatialSpec()) + fadeOut(motion.defaultEffectsSpec())
                ) {
                    WarningBlock(
                        BlockMeaning.Danger,
                        text = context.getString(R.string.system_path_warning),
                        title = context.getString(R.string.system_path_warning_title),
                        icon = Icons.Outlined.WarningAmber,
                        shape = MaterialTheme.shapes.extraSmall
                    )
                }
                NavRow(
                    icon = Icons.Outlined.LowPriority,
                    title = context.getString(R.string.auto_boot_priority),
                    summary = noRoot ?: noKernel ?: context.getString(R.string.auto_boot_priority_description),
                    enabled = noRoot == null && noKernel == null,
                    onClick = onNavigateToAutoBootPriority
                )
                NavRow(
                    icon = Icons.Outlined.Checklist,
                    title = context.getString(R.string.requirements),
                    summary = noKernel ?: context.getString(
                        if (caps?.requirementsMet == true) R.string.requirements_met else R.string.requirements_for_droidspaces
                    ),
                    onClick = onNavigateToRequirements
                )
            }

            GroupHeader(context.getString(R.string.appearance_section))
            SettingsGroup {
                val currentLanguageDisplay = remember(currentAppLocale) {
                    // The same name as in the picker
                    val code = LocaleHelper.getCurrentLanguageCode()
                    LocaleHelper.getAvailableLanguages(context).find { it.code == code }?.nativeName
                        ?: context.getString(R.string.system_default)
                }
                NavRow(
                    icon = Icons.Outlined.Translate,
                    title = context.getString(R.string.language),
                    value = currentLanguageDisplay,
                    onClick = { showLanguageDialog = true },
                )
                SwitchItem(
                    icon = Icons.Outlined.BrightnessAuto,
                    title = context.getString(R.string.follow_system_theme),
                    checked = followSystemTheme,
                    onCheckedChange = { prefsManager.followSystemTheme = it }
                )
                if (!followSystemTheme) {
                    SwitchItem(
                        icon = Icons.Outlined.DarkMode,
                        title = context.getString(R.string.dark_theme),
                        checked = darkTheme,
                        onCheckedChange = { prefsManager.darkTheme = it }
                    )
                }
                if (followSystemTheme || darkTheme) {
                    SwitchItem(
                        icon = Icons.Outlined.Contrast,
                        title = context.getString(R.string.amoled_mode),
                        summary = context.getString(R.string.amoled_mode_summary),
                        checked = amoledMode,
                        onCheckedChange = { prefsManager.amoledMode = it }
                    )
                }
                // Android 12 is the first with colours from the wallpaper
                val hasSystemColors = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                if (hasSystemColors) {
                    SwitchItem(
                        icon = Icons.Outlined.Palette,
                        title = context.getString(R.string.system_colors),
                        summary = context.getString(R.string.system_colors_summary),
                        checked = useDynamicColor,
                        onCheckedChange = { prefsManager.useDynamicColor = it }
                    )
                }
                if (!hasSystemColors || !useDynamicColor) {
                    AccentColorPicker(
                        selectedPalette = themeState.themePalette,
                        onPaletteSelected = { prefsManager.themePalette = it.name }
                    )
                }
                SwitchItem(
                    icon = Icons.Outlined.FontDownload,
                    title = context.getString(R.string.system_font),
                    summary = context.getString(R.string.system_font_summary),
                    checked = themeState.useSystemFont,
                    onCheckedChange = { prefsManager.useSystemFont = it }
                )
                NavRow(
                    icon = Icons.Outlined.Terminal,
                    title = context.getString(R.string.terminal),
                    summary = context.getString(R.string.terminal_settings_summary),
                    onClick = onNavigateToTerminalAppearance
                )
            }

            GroupHeader(context.getString(R.string.updates_section))
            SettingsGroup {
                var checkAppUpdates by remember { mutableStateOf(prefsManager.checkAppUpdates) }
                SwitchItem(
                    icon = Icons.Outlined.SystemUpdate,
                    title = context.getString(R.string.check_app_updates),
                    summary = context.getString(R.string.check_app_updates_description),
                    checked = checkAppUpdates,
                    onCheckedChange = { checked ->
                        checkAppUpdates = checked
                        prefsManager.checkAppUpdates = checked
                        // Hides the Home banner right away, or fetches right away.
                        appStateViewModel.checkAppUpdate()
                    }
                )
            }

            GroupHeader(context.getString(R.string.debugging_section))
            SettingsGroup {
                NavRow(
                    icon = Icons.Outlined.BugReport,
                    title = context.getString(R.string.generate_bug_report),
                    summary = noRoot ?: context.getString(R.string.generate_bug_report_description),
                    enabled = isRootAvailable,
                    onClick = { showBugReportDialog = true },
                )
            }

            // Only for a 32-bit userspace on a 64-bit kernel
            if (DeviceArch.is32Bit()) {
                GroupHeader(context.getString(R.string.experimental_section))
                SettingsGroup {
                    SwitchItem(
                        icon = Icons.Outlined.DeveloperBoard,
                        title = context.getString(R.string.treat_as_64bit),
                        summary = noRoot ?: context.getString(R.string.treat_as_64bit_description),
                        checked = treatAs64Bit,
                        enabled = isRootAvailable && appStateViewModel.backendUpdate != BackendUpdate.Running,
                        onCheckedChange = { checked ->
                            prefsManager.treatAs64Bit = checked
                            // Home's card shows the update
                            appStateViewModel.replaceBackendArch()
                        }
                    )
                }
            }

            GroupHeader(context.getString(R.string.about_section))
            SettingsGroup {
                NavRow(
                    icon = Icons.Outlined.Info,
                    title = context.getString(R.string.about_droidspaces),
                    value = context.getString(R.string.version_with_rev, BuildConfig.VERSION_NAME, BuildConfig.GIT_REV),
                    mono = true,
                    onClick = { showAboutDialog = true },
                )
            }
        }
    }

    // About Dialog
    if (showAboutDialog) {
        AboutDialog(onDismiss = { showAboutDialog = false })
    }

    // Bug Report Dialog
    if (showBugReportDialog) {
        BugReportDialog(onDismiss = { showBugReportDialog = false })
    }

    // Language Picker Dialog
    if (showLanguageDialog) {
        LanguagePickerDialog(
            onDismiss = { showLanguageDialog = false },
            onLanguageSelected = { chosenLanguage = it }
        )
    }
    // Not from the OK button: below Android 13 the change recreates the activity at once. On Android
    // 12 a dialog removed during that relaunch stays on screen for 2 s and keeps the window manager's
    // focus, so the next Back is an ANR. An effect runs after the frame that removed the dialog.
    LaunchedEffect(chosenLanguage) {
        chosenLanguage?.let { LocaleHelper.changeLanguage(it) }
    }
}

@Composable
private fun AboutDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    // 270 KB of JSON with their pictures, too much to read in the frame the dialog opens in
    val contributors by produceState(emptyList<Contributor>()) { value = withContext(Dispatchers.IO) { ContributorManager.load(context) } }

    // About is an info page, not a decision, so it closes from the header like the
    // log sheet, pinned above the scrolling body, and has no footer.
    DsDialog(
        onDismiss = onDismiss,
        modifier = Modifier.fillMaxHeight(0.85f),
        scrollableContent = false
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                context.getString(R.string.app_name),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f)
            )
            DialogCloseButton(onClick = onDismiss)
        }
        // GroupHeader stands in a page's margin, which a dialog does not have
        val header = Modifier.offset(x = -screenGutter())
        LazyColumn(
            Modifier
                .weight(1f, fill = false)
                .clip(MaterialTheme.shapes.largeIncreased.copy(topStart = ZeroCornerSize, topEnd = ZeroCornerSize)),
            verticalArrangement = Arrangement.spacedBy(GroupGap)
        ) {
            item {
                Text(
                    context.getString(R.string.about_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                GroupHeader(context.getString(R.string.developers), header)
                RowGroup {
                    LinkRow("https://github.com/ravindu644", context.getString(R.string.developer_ravindu644), Modifier.groupRow(), context.getString(R.string.developer_ravindu644_role)) {
                        RowIcon(Icons.Outlined.Person)
                    }
                    LinkRow("https://t.me/Droidspaces", context.getString(R.string.telegram_channel), Modifier.groupRow()) {
                        RowIcon(painterResource(R.drawable.ic_telegram))
                    }
                    LinkRow("https://github.com/ravindu644/Droidspaces-OSS", context.getString(R.string.source_code), Modifier.groupRow()) {
                        RowIcon(Icons.Outlined.Code)
                    }
                }
            }
            item { GroupHeader(context.getString(R.string.contributors), header.padding(top = 12.dp)) }
            itemsIndexed(contributors, key = { _, contributor -> contributor.login }) { index, contributor ->
                LinkRow(
                    contributor.githubUrl,
                    contributor.login,
                    Modifier.groupRow(index, contributors.size),
                    context.resources.getQuantityString(R.plurals.commit_count, contributor.commits, contributor.commits)
                ) { Avatar(contributor) }
            }
        }
    }
}

/** The GitHub picture that ships with the app, or a plain icon for somebody without one. */
@Composable
private fun Avatar(contributor: Contributor) {
    val picture = remember(contributor) {
        runCatching {
            val bytes = Base64.decode(contributor.avatarB64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }
    if (picture != null) Image(picture, contentDescription = null, modifier = Modifier.size(40.dp).clip(CircleShape))
    else RowIcon(Icons.Outlined.Person)
}

/** A row that opens [url]. [modifier] carries the row's surface. */
@Composable
private fun LinkRow(url: String, title: String, modifier: Modifier, subtitle: String? = null, leading: @Composable () -> Unit) {
    val context = LocalContext.current
    GroupRow(
        title = title,
        modifier = modifier.clickable { context.openUrl(url) },
        leading = leading,
        supporting = subtitle
    ) {
        Icon(
            Icons.AutoMirrored.Outlined.OpenInNew,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Language Picker Dialog - Modern implementation using AppCompatDelegate.setApplicationLocales()
 * Works on ALL Android versions (API 24+) and ALL devices including Samsung One UI 8+
 */
@Composable
private fun LanguagePickerDialog(
    onDismiss: () -> Unit,
    onLanguageSelected: (String) -> Unit
) {
    val context = LocalContext.current
    val options = remember {
        listOf("system" to context.getString(R.string.system_default)) +
            LocaleHelper.getAvailableLanguages(context).map { it.code to it.nativeName }
    }
    var selected by remember { mutableStateOf(LocaleHelper.getCurrentLanguageCode()) }
    val listState = rememberLazyListState()

    DsDialog(
        onDismiss = onDismiss,
        scrollableContent = false,
        footer = {
            DialogFooterRow(
                dismissLabel = context.getString(R.string.cancel),
                confirmLabel = context.getString(R.string.ok),
                onDismiss = onDismiss,
                onConfirm = {
                    onLanguageSelected(selected)
                    onDismiss()
                }
            )
        }
    ) {
        Text(context.getString(R.string.language), style = MaterialTheme.typography.titleLarge)
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f, fill = false)
                .heightIn(max = DialogListHeight)
                .scrollbar(listState)
                .clip(MaterialTheme.shapes.largeIncreased)
                .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(GroupGap)
        ) {
            items(options, key = { it.first }) { (code, name) ->
                RadioRow(title = name, description = null, selected = code == selected, onClick = { selected = code })
            }
        }
    }
}
