package com.droidspaces.app.ui.component

import android.graphics.Typeface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.droidspaces.app.R
import com.droidspaces.app.ui.theme.JetBrainsMono
import com.droidspaces.app.util.FilePickerUtils
import com.droidspaces.app.util.FontInfo
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// The formats Typeface.createFromFile can load; .ttc loads its first face
private val FONT_EXTENSIONS = setOf("ttf", "otf", "ttc")

/**
 * Terminal font picker: the bundled default plus everything imported into
 * filesDir/fonts/, with an import action at the bottom. Imports and deletes
 * touch the disk immediately; the radio selection only lands when confirmed.
 */
@Composable
fun TerminalFontDialog(
    initialSelection: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Import order, newest last; name only breaks mtime ties so the order
    // never shifts between visits
    fun listFonts() = FontInfo.fontsDir(context).listFiles()
        ?.filter { it.extension.lowercase() in FONT_EXTENSIONS }
        ?.sortedWith(compareBy({ it.lastModified() }, { it.name.lowercase() }))
        .orEmpty()

    var importedFonts by remember { mutableStateOf(listFonts()) }
    var selected by remember { mutableStateOf(initialSelection) }
    var importError by remember { mutableStateOf<String?>(null) }
    val fontNames = remember(importedFonts) {
        importedFonts.associate { it.name to FontInfo.displayName(it) }
    }
    // Each row previews its own face; a file that no longer loads just
    // falls back to the app's mono, name-only
    val fontFamilies = remember(importedFonts) {
        importedFonts.associate { file ->
            file.name to FontInfo.family(file)
        }
    }
    // A selection pointing at a deleted file behaves as the bundled default
    val effectiveSelection = if (importedFonts.any { it.name == selected }) selected else ""

    val fontPickerLauncher = rememberLauncherForActivityResult(
        // Unfiltered like the tarball picker: font MIME types are unreliable
        // across file managers, the real validation is Typeface.createFromFile
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            importError = null
            val fileName = FilePickerUtils.getFileName(context, uri)
            val safeName = fileName
                ?.takeIf { it.substringAfterLast('.').lowercase() in FONT_EXTENSIONS }
                ?.let { FontInfo.safeFileName(it) }
            if (safeName == null) {
                importError = context.getString(R.string.terminal_font_import_error, fileName ?: uri.toString())
                return@launch
            }
            // ponytail: an existing filename is overwritten, re-importing IS the update path
            val dest = File(FontInfo.fontsDir(context).apply { mkdirs() }, safeName)
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        dest.outputStream().use { input.copyTo(it) }
                    } ?: error("unreadable uri")
                    Typeface.createFromFile(dest) // throws if the bytes are not a font
                }.isSuccess
            }
            if (loaded) {
                selected = safeName
                importedFonts = listFonts()
            } else {
                dest.delete()
                importError = context.getString(R.string.terminal_font_import_error, fileName)
            }
        }
    }

    DsDialog(
        onDismiss = onDismiss,
        scrollableContent = false,
        footer = {
            DialogFooterRow(
                dismissLabel = context.getString(R.string.cancel),
                confirmLabel = context.getString(R.string.ok),
                onDismiss = onDismiss,
                onConfirm = { onConfirm(effectiveSelection) },
            )
        }
    ) {
        Text(context.getString(R.string.terminal_font_family), style = MaterialTheme.typography.titleLarge)
        // The list scrolls by itself, so Import never leaves the screen. A window too low for that
        // scrolls everything under the title as one.
        val short = isShortHeight()
        val listScroll = rememberScrollState()
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .then(if (short) Modifier.verticalScroll(rememberScrollState()) else Modifier),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                context.getString(R.string.terminal_font_description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            RowGroup(
                if (short) {
                    Modifier.selectableGroup()
                } else {
                    Modifier
                        .weight(1f, fill = false)
                        // Five rows and a half: the bins make them taller than DialogListHeight counts with
                        .heightIn(max = 406.dp)
                        .scrollbar(listScroll)
                        .clip(MaterialTheme.shapes.largeIncreased)
                        .verticalScroll(listScroll)
                        .selectableGroup()
                }
            ) {
                RadioRow(
                    title = context.getString(R.string.terminal_font_default),
                    description = null,
                    fontFamily = JetBrainsMono,
                    selected = effectiveSelection.isEmpty(),
                    onClick = { selected = "" }
                )
                importedFonts.forEach { file ->
                    val name = fontNames[file.name] ?: file.nameWithoutExtension
                    RadioRow(
                        title = name,
                        description = null,
                        fontFamily = fontFamilies[file.name] ?: JetBrainsMono,
                        selected = effectiveSelection == file.name,
                        onClick = { selected = file.name },
                        delete = context.getString(R.string.delete_item, name) to {
                            file.delete()
                            if (selected == file.name) selected = ""
                            importedFonts = listFonts()
                        }
                    )
                }
            }
            importError?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
            AddEntryButton(context.getString(R.string.terminal_font_import), onClick = { fontPickerLauncher.launch("*/*") })
        }
    }
}
