package com.droidspaces.app.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.droidspaces.app.R
import com.droidspaces.app.ui.theme.MonoMedium
import com.droidspaces.app.ui.util.LoadingIndicator
import com.droidspaces.app.ui.util.LoadingSize
import com.droidspaces.app.ui.util.rememberClearFocus
import com.droidspaces.app.util.ContainerCommandBuilder
import com.droidspaces.app.util.Root
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/**
 * A root-aware file and directory picker dialog that allows browsing from the root (/).
 * Lists as root to bypass Android's scoped storage restrictions for administrative tasks.
 */
@Composable
fun FilePickerDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    title: String,
    showFiles: Boolean = true,
    allowRoot: Boolean = true
) {
    var currentPath by remember { mutableStateOf("/") }
    var items by remember { mutableStateOf<List<FileItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var searchQuery by remember { mutableStateOf("") }

    val context = LocalContext.current
    val listState = rememberLazyListState()

    LaunchedEffect(currentPath) {
        isLoading = true
        listState.scrollToItem(0)
        items = fetchItems(currentPath, showFiles)
        isLoading = false
    }

    // Smart filtering
    val filteredItems = remember(items, searchQuery) {
        if (searchQuery.isEmpty()) {
            items
        } else if (searchQuery.startsWith("/")) {
            val lastSegment = searchQuery.substringAfterLast("/")
            if (lastSegment.isEmpty()) items else items.filter { it.name.contains(lastSegment, ignoreCase = true) }
        } else {
            items.filter { it.name.contains(searchQuery, ignoreCase = true) }
        }
    }

    // Typing a path in the search box jumps to that directory. Only set currentPath here
    // and let the effect above do the listing: fetching here as well raced it, and whichever
    // of the two finished last decided what you saw. The delay debounces the root shell
    // probe, since LaunchedEffect cancels the previous run on every keystroke.
    LaunchedEffect(searchQuery) {
        if (searchQuery.startsWith("/") && searchQuery.length > 1) {
            val targetDir = if (searchQuery.endsWith("/")) {
                searchQuery.trimEnd('/')
            } else {
                File(searchQuery).parent ?: "/"
            }
            if (targetDir != currentPath && targetDir.isNotEmpty()) {
                delay(300)
                val exists = withContext(Dispatchers.IO) {
                    val result = Root.read("[ -d ${ContainerCommandBuilder.quote(targetDir)} ] && echo yes")
                    result.isSuccess && result.out.firstOrNull() == "yes"
                }
                if (exists) currentPath = targetDir
            }
        }
    }

    val clearFocus = rememberClearFocus()

    val short = isShortHeight()
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp

    val top: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(currentPath, style = MonoMedium)
            DsSearchBar(searchQuery, { searchQuery = it }, context.getString(R.string.filter_absolute_path_hint), mono = true)
        }
    }
    fun open(path: String) {
        clearFocus()
        searchQuery = ""
        currentPath = path
    }

    DsDialog(
        onDismiss = onDismiss,
        // One height for every folder, so nothing jumps on the way through them. A height and not a
        // fraction of what the keyboard leaves, which would be almost nothing.
        modifier = Modifier.height(if (short) screenHeight else screenHeight * 0.75f),
        scrollableContent = false,
        footer = {
            DialogFooterRow(
                dismissLabel = context.getString(R.string.cancel),
                confirmLabel = context.getString(R.string.select_folder),
                onDismiss = onDismiss,
                onConfirm = { clearFocus(); onConfirm(currentPath) },
                confirmEnabled = allowRoot || currentPath != "/"
            )
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            // A short window has no room for a list under all this, so there it scrolls with the list
            if (!short) top()
        }
        val hasUp = currentPath != "/"
        val rows = if (isLoading) 0 else filteredItems.size + if (hasUp) 1 else 0
        // The box keeps its height for a short list, so the buttons stay where they are
        Box(Modifier.weight(1f)) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .scrollbar(listState)
                    // With the path on top the list has no corner of its own to round
                    .then(if (short) Modifier else Modifier.clip(MaterialTheme.shapes.largeIncreased)),
                verticalArrangement = Arrangement.spacedBy(GroupGap)
            ) {
                if (short) item(key = "/top") { Box(Modifier.padding(bottom = 16.dp)) { top() } }
                if (isLoading) {
                    item(key = "/loading") {
                        Box(
                            Modifier.fillMaxWidth().then(if (short) Modifier.heightIn(min = 96.dp) else Modifier.fillParentMaxHeight()),
                            contentAlignment = Alignment.Center
                        ) {
                            LoadingIndicator(LoadingSize.Large)
                        }
                    }
                    return@LazyColumn
                }
                if (hasUp) {
                    item(key = "/up") {
                        FileRow("..", Icons.Outlined.ArrowUpward, Modifier.groupRow(0, rows)) { open(File(currentPath).parent ?: "/") }
                    }
                }
                // No file name holds a slash, so none can be one of the keys above
                itemsIndexed(filteredItems, key = { _, item -> item.name }) { index, item ->
                    val path = "${currentPath.trimEnd('/')}/${item.name}"
                    FileRow(
                        name = item.name,
                        icon = if (item.isDirectory) Icons.Outlined.Folder else Icons.Outlined.Description,
                        modifier = Modifier.groupRow(index + if (hasUp) 1 else 0, rows)
                    ) {
                        if (item.isDirectory) open(path) else { clearFocus(); onConfirm(path) }
                    }
                }
                if (filteredItems.isEmpty()) {
                    item(key = "/empty") {
                        Text(
                            text = context.getString(if (searchQuery.isNotEmpty()) R.string.no_matches else R.string.empty_directory),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }
        }
    }
}

data class FileItem(val name: String, val isDirectory: Boolean)

@Composable
private fun FileRow(name: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    GroupRow(
        title = name,
        modifier = modifier.clickable(onClick = onClick),
        leading = { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    )
}

private suspend fun fetchItems(path: String, showFiles: Boolean): List<FileItem> = withContext(Dispatchers.IO) {
    // `ls -F` cannot answer "is this a directory". It marks a symlink with @ even when the
    // symlink points at one, so /sdcard was unreachable, and it strips a real trailing
    // *@=|> from a filename. Ask the shell instead: [ -d ] follows symlinks, so a link to
    // a directory is reported as one, and the d/ f/ prefix survives any character in the
    // name. Still one root round-trip. Names containing a newline cannot be represented
    // line-by-line and are dropped rather than splitting into bogus entries.
    val script = """
        cd ${ContainerCommandBuilder.quote(path)} 2>/dev/null || exit 1
        for f in * .*; do
            [ "${'$'}f" = "." ] || [ "${'$'}f" = ".." ] && continue
            [ -e "${'$'}f" ] || [ -L "${'$'}f" ] || continue
            if [ -d "${'$'}f" ]; then echo "d/${'$'}f"; else echo "f/${'$'}f"; fi
        done
    """.trimIndent()

    // Not the shared shell: the user browses any volume, and one that hangs must not take
    // every other root call down with it
    val result = Root.read(script)
    if (!result.isSuccess) return@withContext emptyList()

    result.out.mapNotNull { line ->
        val isDirectory = when {
            line.startsWith("d/") -> true
            line.startsWith("f/") -> false
            else -> return@mapNotNull null
        }
        val name = line.substring(2)
        if (name.isEmpty()) return@mapNotNull null
        if (!showFiles && !isDirectory) return@mapNotNull null
        FileItem(name, isDirectory)
    }.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
}
