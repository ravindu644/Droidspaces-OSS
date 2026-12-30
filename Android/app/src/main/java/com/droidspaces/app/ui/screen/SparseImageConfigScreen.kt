package com.droidspaces.app.ui.screen

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.droidspaces.app.R
import com.droidspaces.app.ui.component.BlockMeaning
import com.droidspaces.app.ui.component.ConfigPageScaffold
import com.droidspaces.app.ui.component.FilePickerDialog
import com.droidspaces.app.ui.component.GroupHeader
import com.droidspaces.app.ui.component.PrimaryActionBottomBar
import com.droidspaces.app.ui.component.RadioRow
import com.droidspaces.app.ui.component.SettingsGroup
import com.droidspaces.app.ui.component.SwitchBlock
import com.droidspaces.app.ui.component.SwitchItem
import com.droidspaces.app.ui.component.WarningBlock
import com.droidspaces.app.ui.component.errorIcon
import com.droidspaces.app.ui.component.groupRow
import com.droidspaces.app.ui.component.rowInset
import com.droidspaces.app.ui.component.screenGutter
import com.droidspaces.app.ui.theme.JetBrainsMono
import com.droidspaces.app.ui.util.LoadingIndicator
import com.droidspaces.app.ui.util.LoadingSize
import com.droidspaces.app.util.Constants
import com.droidspaces.app.util.StorageChecker
import com.droidspaces.app.util.StorageSupport
import com.droidspaces.app.util.StorageTarget

@Composable
fun SparseImageConfigScreen(
    initialUseSparseImage: Boolean = true,
    initialSizeGB: Int = 8,
    initialStorageDir: String? = null,
    unprivileged: Boolean,
    onNext: (useSparseImage: Boolean, sizeGB: Int, storageDir: String?) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var useSparseImage by remember { mutableStateOf(initialUseSparseImage) }
    var sizeGB by remember { mutableStateOf(initialSizeGB.toString()) }

    var storageDir by remember { mutableStateOf(initialStorageDir) }
    var showStoragePicker by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf<StorageTarget?>(null) }
    var probing by remember { mutableStateOf(true) }

    // The filesystem decides which rootfs layouts are legal, so probe whatever the
    // destination currently is, including the default one.
    LaunchedEffect(storageDir) {
        probing = true
        target = StorageChecker.probe(context, storageDir ?: Constants.CONTAINERS_BASE_PATH, unprivileged)
        probing = false
        // A directory rootfs cannot live on a filesystem without the permission model.
        if (target?.support == StorageSupport.IMAGE_ONLY) useSparseImage = true
    }

    val sizeError = when (val size = sizeGB.toIntOrNull()) {
        null -> context.getString(if (sizeGB.isEmpty()) R.string.size_required else R.string.invalid_number)
        in 4..512 -> null
        else -> context.getString(if (size < 4) R.string.minimum_size_4gb else R.string.maximum_size_512gb)
    }

    val destinationUsable = target != null && target?.support != StorageSupport.UNUSABLE
    // Unknown until the first probe answers, and Next waits for that
    val imageForced = target != null && target?.support != StorageSupport.FULL

    // A volume too small to hold a container is as much a blocker as one that cannot
    // represent it, so it gates Next the same way. Unknown free space is not treated as
    // insufficient; the installer warns and lets the extraction report the real error.
    val spaceShort = target?.run { freeGB != null && freeGB < neededGB } == true

    val isNextEnabled = !probing && destinationUsable && (!useSparseImage || sizeError == null) && !spaceShort

    if (showStoragePicker) {
        FilePickerDialog(
            onDismiss = { showStoragePicker = false },
            onConfirm = { picked ->
                storageDir = picked.trimEnd('/').ifEmpty { "/" }
                showStoragePicker = false
            },
            title = context.getString(R.string.storage_location_pick),
            showFiles = false
        )
    }

    ConfigPageScaffold(
        title = context.getString(R.string.storage_title),
        onBack = onBack,
        bottomBar = {
            PrimaryActionBottomBar(
                label = context.getString(R.string.next_summary),
                icon = Icons.AutoMirrored.Outlined.ArrowForward,
                onClick = { onNext(useSparseImage, if (useSparseImage) sizeGB.toInt() else 8, storageDir) },
                enabled = isNextEnabled
            )
        }
    ) {
        GroupHeader(context.getString(R.string.storage_location))
        SettingsGroup(Modifier.selectableGroup()) {
            RadioRow(
                title = context.getString(R.string.storage_location_default),
                description = context.getString(R.string.storage_location_default_description, Constants.CONTAINERS_BASE_PATH),
                selected = storageDir == null,
                onClick = { storageDir = null }
            )
            RadioRow(
                title = storageDir ?: context.getString(R.string.storage_location_custom),
                description = context.getString(
                    if (storageDir != null) R.string.storage_location_change_hint else R.string.storage_location_custom_description
                ),
                selected = storageDir != null,
                fontFamily = if (storageDir != null) JetBrainsMono else null,
                onClick = { showStoragePicker = true }
            )
        }
        StorageVerdict(target.takeIf { !probing }, spaceShort)

        GroupHeader(context.getString(R.string.sparse_image_section))
        WarningBlock(
            BlockMeaning.Info,
            context.getString(R.string.sparse_images_recommended) + "\n\n" + context.getString(R.string.sparse_images_description),
            boxMargins(),
            title = context.getString(R.string.about_sparse_images)
        )
        SettingsGroup {
            // One row: the size belongs to the switch and opens inside it
            SwitchBlock(
                open = useSparseImage,
                switch = {
                    SwitchItem(
                        icon = ImageVector.vectorResource(R.drawable.ic_disk),
                        title = context.getString(R.string.use_sparse_image),
                        summary = context.getString(
                            if (imageForced) R.string.storage_location_image_forced else R.string.use_sparse_image_description
                        ),
                        checked = useSparseImage,
                        enabled = !imageForced,
                        onCheckedChange = { useSparseImage = it }
                    )
                }
            ) {
                OutlinedTextField(
                    value = sizeGB,
                    onValueChange = { sizeGB = it },
                    label = { Text(context.getString(R.string.size_gb)) },
                    placeholder = { Text(context.getString(R.string.default_size_gb_hint)) },
                    isError = sizeError != null,
                    trailingIcon = errorIcon(sizeError != null),
                    supportingText = { Text(sizeError ?: context.getString(R.string.enter_size_between_4_512_gb)) },
                    modifier = Modifier.fillMaxWidth().padding(start = rowInset(), end = rowInset(), bottom = 16.dp),
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
            }
        }
    }
}

/** The page's margins for a coloured box, and the gap a group has under it. */
@Composable
private fun boxMargins() = Modifier.padding(horizontal = screenGutter()).padding(bottom = 12.dp)

/**
 * What the check found, under the locations. It is the only place that says why a volume needs an
 * image, or takes nothing at all, so TalkBack reads it out when it changes. Null while checking.
 */
@Composable
private fun StorageVerdict(target: StorageTarget?, spaceShort: Boolean) {
    val context = LocalContext.current
    Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        if (target == null) {
            SettingsGroup {
                Row(
                    modifier = Modifier.groupRow().fillMaxWidth().padding(rowInset(), 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LoadingIndicator(LoadingSize.Small)
                    Text(context.getString(R.string.storage_location_checking), style = MaterialTheme.typography.bodyMedium)
                }
            }
            return@Box
        }
        val found = target.freeGB?.let { context.getString(R.string.storage_location_free, target.fsType, it) }
            ?: context.getString(R.string.storage_location_fs_only, target.fsType)
        val (meaning, why) = when {
            target.support == StorageSupport.UNUSABLE -> BlockMeaning.Danger to target.reason
            // Ranked above IMAGE_ONLY: if the volume is too small, being told
            // it only takes an image is not the thing that needs fixing.
            spaceShort -> BlockMeaning.Danger to
                context.getString(R.string.storage_location_needs_space, target.neededGB)
            target.support == StorageSupport.IMAGE_ONLY -> BlockMeaning.Caution to target.reason
            else -> BlockMeaning.Success to null
        }
        if (why == null) WarningBlock(meaning, found, boxMargins())
        else WarningBlock(meaning, why, boxMargins(), title = found)
    }
}
