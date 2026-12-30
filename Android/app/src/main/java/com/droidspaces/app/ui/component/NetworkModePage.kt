package com.droidspaces.app.ui.component

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.droidspaces.app.R
import com.droidspaces.app.ui.util.FocusUtils
import com.droidspaces.app.util.Constants
import com.droidspaces.app.util.ContainerConfigState
import com.droidspaces.app.util.ContainerInfo
import com.droidspaces.app.util.GatewayErrors
import com.droidspaces.app.util.HostCapabilities
import com.droidspaces.app.util.MacvlanErrors
import com.droidspaces.app.util.ValidationUtils
import kotlinx.coroutines.delay
import sh.calvin.reorderable.ReorderableColumn

/** Network modes in the order the page lists them, most used first. */
private val MODE_ORDER = listOf("nat", "gateway", "macvlan", "host", "none")

/** The macvlan modes the backend accepts, default first. */
private val MACVLAN_MODES = listOf("bridge", "private", "vepa", "passthru")

private const val MAX_UPSTREAMS = 8
private const val MAX_PORT_FORWARDS = 32

fun netModeLabel(mode: String) = when (mode) {
    "nat" -> R.string.network_mode_nat
    "none" -> R.string.network_mode_none
    "gateway" -> R.string.network_mode_gateway
    "macvlan" -> R.string.network_mode_macvlan
    else -> R.string.network_mode_host
}

private fun netModeDescription(mode: String) = when (mode) {
    "nat" -> R.string.network_mode_nat_desc
    "none" -> R.string.network_mode_none_desc
    "gateway" -> R.string.network_mode_gateway_desc
    "macvlan" -> R.string.network_mode_macvlan_desc
    else -> R.string.network_mode_host_desc
}

private fun macvlanModeName(mode: String) = when (mode) {
    "private" -> R.string.macvlan_mode_private
    "vepa" -> R.string.macvlan_mode_vepa
    "passthru" -> R.string.macvlan_mode_passthru
    else -> R.string.macvlan_mode_bridge
}

private fun macvlanModeDescription(mode: String) = when (mode) {
    "private" -> R.string.macvlan_mode_private_desc
    "vepa" -> R.string.macvlan_mode_vepa_desc
    "passthru" -> R.string.macvlan_mode_passthru_desc
    else -> R.string.macvlan_mode_bridge_desc
}

/**
 * The network mode list and, under it, everything the chosen mode needs, as a
 * draft that leaving keeps, unless the chosen mode's settings would not save:
 * a gateway or macvlan error, a static IP another container holds, or an
 * octet out of range or missing its pair. Then leaving asks first, and only
 * then does the page say in red what was never chosen.
 */
@Composable
fun NetworkModePage(
    state: ContainerConfigState,
    onSave: (ContainerConfigState) -> Unit,
    onClose: () -> Unit,
    installedContainers: List<ContainerInfo>,
    selfName: String,
) {
    val context = LocalContext.current
    val caps by HostCapabilities.state.collectAsState()
    val supported = HostCapabilities.netModes(caps, state.unprivileged)
    var draft by remember { mutableStateOf(state) }
    var refused by rememberSaveable { mutableStateOf(false) }
    val set: (ContainerConfigState) -> Unit = { draft = it }

    val errors = ValidationUtils.validateConfig(selfName, draft, installedContainers, context)

    DraftPageScaffold(
        title = context.getString(R.string.network_mode),
        dirty = state.withNetworkOf(draft) != state,
        canSave = errors.networkValid && (draft.netMode != "nat" || natIpValid(draft.staticNatIp)),
        onSave = { onSave(draft) },
        onClose = onClose,
        onRefused = { refused = true }
    ) {
        Spacer(Modifier.height(8.dp))
        SettingsGroup(Modifier.selectableGroup()) {
            MODE_ORDER.filter { it in supported }.forEach { mode ->
                RadioRow(
                    title = context.getString(netModeLabel(mode)),
                    description = context.getString(netModeDescription(mode)),
                    selected = draft.netMode == mode,
                    onClick = { set(draft.copy(netMode = mode)) }
                )
            }
        }

        when (draft.netMode) {
            "nat" -> NatSettings(draft, set, errors.ipHolder)
            "gateway" -> GatewaySettings(draft, set, installedContainers, selfName, errors.gateway, showMissing = refused)
            "macvlan" -> MacvlanSettings(draft, set, errors.macvlan, showMissing = refused)
        }
    }
}

/**
 * This state with the network page's fields taken from [page]. The page edits
 * a copy of the whole state but owns only these, so saving or comparing it
 * never touches what the rest of the screen changed meanwhile.
 */
fun ContainerConfigState.withNetworkOf(page: ContainerConfigState) = copy(
    netMode = page.netMode,
    staticNatIp = page.staticNatIp,
    upstreamInterfaces = page.upstreamInterfaces,
    portForwards = page.portForwards,
    gatewayContainer = page.gatewayContainer,
    gatewayNet = page.gatewayNet,
    gatewayIface = page.gatewayIface,
    gatewayBridge = page.gatewayBridge,
    macvlanParent = page.macvlanParent,
    macvlanMode = page.macvlanMode,
)

/** An empty static IP auto-assigns; a set one needs both octets in range. */
private fun natIpValid(ip: String): Boolean {
    if (ip.isEmpty()) return true
    val parts = ip.split(".")
    return parts.size == 4 && parts.drop(2).all { o ->
        o.toIntOrNull()?.let { it in Constants.NAT_OCTET_MIN..Constants.NAT_OCTET_MAX } == true
    }
}

@Composable
private fun NatSettings(
    state: ContainerConfigState,
    onStateChange: (ContainerConfigState) -> Unit,
    collisionContainer: ContainerInfo?,
) {
    val context = LocalContext.current
    var showUpstreamSheet by rememberSaveable { mutableStateOf(false) }
    var showPortSheet by rememberSaveable { mutableStateOf(false) }

    GroupHeader(context.getString(R.string.static_ip_address))
    GroupIntro(context.getString(R.string.static_ip_description))
    SettingsGroup {
        GroupField {
            // An address reads from left to right in Arabic and Persian too
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                StaticIpFields(state, onStateChange, taken = collisionContainer != null)
            }
            if (collisionContainer != null) {
                Text(
                    context.getString(R.string.error_ip_collision, collisionContainer.name),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(start = 16.dp, top = 4.dp)
                )
            }
        }
    }

    GroupHeader(context.getString(R.string.upstream_interface_title))
    GroupIntro(context.getString(R.string.upstream_interface_hint))
    EntryGroup(visible = state.upstreamInterfaces.isNotEmpty()) {
        ReorderableColumn(
            list = state.upstreamInterfaces,
            onSettle = { from, to ->
                onStateChange(state.copy(upstreamInterfaces = state.upstreamInterfaces.toMutableList().apply { add(to, removeAt(from)) }))
            },
            verticalArrangement = Arrangement.spacedBy(GroupGap)
        ) { _, iface, isDragging ->
            key(iface) {
                ReorderableItem {
                    AnimatedRemoval(onRemoved = { onStateChange(state.copy(upstreamInterfaces = state.upstreamInterfaces - iface)) }) { remove ->
                        EntryRow(
                            text = iface,
                            deleteDescription = context.getString(R.string.delete_item, iface),
                            onDelete = remove,
                            // Lifted for as long as the finger is down
                            modifier = if (isDragging) Modifier.shadow(8.dp, MaterialTheme.shapes.extraSmall) else Modifier,
                            leading = {
                                Icon(
                                    Icons.Outlined.DragHandle,
                                    contentDescription = context.getString(R.string.reorder),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    // The slot is 40 wide, so the finger gets the row's height
                                    modifier = Modifier.draggableHandle().size(40.dp, 48.dp).padding(8.dp, 12.dp)
                                )
                            }
                        )
                    }
                }
            }
        }
    }
    if (state.upstreamInterfaces.size < MAX_UPSTREAMS) {
        GroupAddButton(context.getString(R.string.add_upstream_interface), count = state.upstreamInterfaces.size) { showUpstreamSheet = true }
    }

    GroupHeader(context.getString(R.string.port_forwarding))
    GroupIntro(context.getString(R.string.port_forwarding_intro))
    EntryGroup(visible = state.portForwards.isNotEmpty()) {
        state.portForwards.forEach { pf ->
            key(pf) {
                AnimatedRemoval(onRemoved = { onStateChange(state.copy(portForwards = state.portForwards - pf)) }) { remove ->
                    val proto = pf.proto.uppercase()
                    EntryRow(
                        text = if (pf.containerPort != null) "${pf.hostPort} → ${pf.containerPort}" else pf.hostPort,
                        supporting = AnnotatedString(if (pf.containerPort != null) proto else context.getString(R.string.port_forward_same_port, proto)),
                        deleteDescription = context.getString(R.string.delete_item, pf.hostPort),
                        onDelete = remove,
                        leading = { Icon(Icons.Outlined.SwapHoriz, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    )
                }
            }
        }
    }
    if (state.portForwards.size < MAX_PORT_FORWARDS) {
        GroupAddButton(context.getString(R.string.add_port_forward), count = state.portForwards.size) { showPortSheet = true }
    }

    if (showUpstreamSheet) {
        UpstreamPickerSheet(
            current = state.upstreamInterfaces,
            max = MAX_UPSTREAMS,
            onDismiss = { showUpstreamSheet = false },
            onDone = {
                onStateChange(state.copy(upstreamInterfaces = it))
                showUpstreamSheet = false
            }
        )
    }
    if (showPortSheet) {
        AddPortForwardSheet(
            existing = state.portForwards,
            onDismiss = { showPortSheet = false },
            onAdd = {
                onStateChange(state.copy(portForwards = state.portForwards + it))
                showPortSheet = false
            }
        )
    }
}

/**
 * The last two octets of the NAT address after a fixed 172.28. prefix. [taken] marks both, the words stand under the row.
 * A narrow screen has no room for the prefix beside two fields, so there they
 * stand alone under each other, and the text above names the subnet.
 */
@Composable
private fun StaticIpFields(state: ContainerConfigState, onStateChange: (ContainerConfigState) -> Unit, taken: Boolean) {
    val context = LocalContext.current
    val octets = remember(state.staticNatIp) {
        val parts = state.staticNatIp.split(".")
        if (parts.size == 4) parts[2] to parts[3] else "" to ""
    }
    var octet3 by remember(octets) { mutableStateOf(octets.first) }
    var octet4 by remember(octets) { mutableStateOf(octets.second) }
    val update = { o3: String, o4: String ->
        onStateChange(state.copy(staticNatIp = if (o3.isBlank() && o4.isBlank()) "" else "${Constants.NAT_IP_PREFIX}.$o3.$o4"))
    }

    @Composable
    fun OctetField(value: String, n: Int, last: Boolean, modifier: Modifier, onChange: (String) -> Unit) {
        val valid = value.isEmpty() || value.toIntOrNull()?.let { it in Constants.NAT_OCTET_MIN..Constants.NAT_OCTET_MAX } == true
        OutlinedTextField(
            value = value,
            onValueChange = { if (it.length <= 3 && it.all(Char::isDigit)) onChange(it) },
            label = { Text(context.getString(R.string.octet_label, n), maxLines = 1) },
            modifier = modifier,
            singleLine = true,
            shape = MaterialTheme.shapes.large,
            isError = !valid || taken,
            supportingText = if (valid) null else ({ Text(context.getString(R.string.error_octet_range)) }),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = if (last) ImeAction.Done else ImeAction.Next),
            keyboardActions = if (last) FocusUtils.clearFocusKeyboardActions() else KeyboardActions.Default
        )
    }
    val third = @Composable { m: Modifier -> OctetField(octet3, 3, last = false, m) { octet3 = it; update(it, octet4) } }
    val fourth = @Composable { m: Modifier -> OctetField(octet4, 4, last = true, m) { octet4 = it; update(octet3, it) } }

    if (isCompactWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            third(Modifier.fillMaxWidth())
            fourth(Modifier.fillMaxWidth())
        }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // On the fields' own first line: 8 for the label on their outline and 16 inside it. Not
            // centred, because an error under a field makes it taller.
            Text("${Constants.NAT_IP_PREFIX}.", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 24.dp))
            third(Modifier.weight(1f))
            Text(".", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 24.dp))
            fourth(Modifier.weight(1f))
        }
    }
}

@Composable
private fun GatewaySettings(
    state: ContainerConfigState,
    onStateChange: (ContainerConfigState) -> Unit,
    installedContainers: List<ContainerInfo>,
    selfName: String,
    errors: GatewayErrors,
    showMissing: Boolean,
) {
    val context = LocalContext.current
    var showLanSheet by rememberSaveable { mutableStateOf(false) }
    // Picking Gateway does not start with an error: what is missing is only said once leaving was tried
    val containerError = errors.container.takeIf { state.gatewayContainer.isNotEmpty() || showMissing }
    val candidates = remember(installedContainers, selfName) { installedContainers.map { it.name }.filter { it != selfName } }

    GroupHeader(context.getString(R.string.gateway_container))
    GroupIntro(context.getString(R.string.gateway_settings_description))
    SettingsGroup {
        GroupField {
            DsDropdown(
                label = context.getString(R.string.gateway_container),
                selected = state.gatewayContainer,
                options = candidates,
                displayName = { it },
                onSelect = { onStateChange(state.copy(gatewayContainer = it)) },
                leadingIcon = Icons.Outlined.Router,
                isError = containerError != null,
                supportingText = if (candidates.isEmpty()) context.getString(R.string.error_no_gateway_candidates) else containerError,
                enabled = candidates.isNotEmpty()
            )
        }
    }

    GroupHeader(context.getString(R.string.gateway_lan))
    SettingsGroup {
        NavRow(
            icon = Icons.Outlined.Lan,
            title = context.getString(R.string.gateway_lan_row),
            value = context.getString(
                R.string.gateway_lan_value,
                ValidationUtils.effGatewayIface(state.gatewayIface),
                ValidationUtils.effGatewayNet(state.gatewayNet)
            ),
            error = errors.iface ?: errors.net ?: errors.bridge,
            onClick = { showLanSheet = true }
        )
    }

    if (showLanSheet) {
        GatewayLanSheet(
            iface = state.gatewayIface,
            net = state.gatewayNet,
            bridge = state.gatewayBridge,
            validate = { iface, net, bridge ->
                ValidationUtils.validateGatewayConfig(selfName, state.gatewayContainer, net, iface, bridge, installedContainers, context)
            },
            onDismiss = { showLanSheet = false },
            onDone = { iface, net, bridge ->
                onStateChange(state.copy(gatewayIface = iface, gatewayNet = net, gatewayBridge = bridge))
                showLanSheet = false
            }
        )
    }
}

@Composable
private fun MacvlanSettings(
    state: ContainerConfigState,
    onStateChange: (ContainerConfigState) -> Unit,
    errors: MacvlanErrors,
    showMissing: Boolean,
) {
    val context = LocalContext.current
    var showPicker by rememberSaveable { mutableStateOf(false) }

    GroupHeader(context.getString(R.string.macvlan_parent))
    GroupIntro(context.getString(R.string.macvlan_parent_hint))
    // Two containers may share an interface and take turns, so this only warns
    errors.warning?.let {
        WarningBlock(BlockMeaning.Caution, it, Modifier.padding(start = screenGutter(), end = screenGutter(), bottom = 12.dp))
    }
    // Swapping the interface for the choose button crossfades and eases the
    // height between them, instead of the section snapping to its new size.
    val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    AnimatedContent(
        targetState = state.macvlanParent,
        transitionSpec = { fadeIn(fade) togetherWith fadeOut(fade) },
        label = "macvlan_parent"
    ) { parent ->
        Column {
            if (parent.isBlank()) {
                GroupAddButton(context.getString(R.string.macvlan_parent_choose)) { showPicker = true }
                if (showMissing && errors.parent != null) {
                    Text(
                        errors.parent,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(start = screenGutter() + 16.dp, end = screenGutter() + 16.dp, bottom = 12.dp)
                    )
                }
            } else {
                SettingsGroup {
                    EntryRow(
                        text = parent,
                        deleteDescription = context.getString(R.string.delete_item, parent),
                        onDelete = { onStateChange(state.copy(macvlanParent = "")) },
                        leading = { Icon(Icons.Outlined.Lan, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    )
                }
            }
        }
    }

    GroupHeader(context.getString(R.string.macvlan_mode))
    val selected = state.macvlanMode.ifBlank { "bridge" }
    SettingsGroup(Modifier.selectableGroup()) {
        MACVLAN_MODES.forEach { mode ->
            RadioRow(
                title = context.getString(macvlanModeName(mode)),
                description = context.getString(macvlanModeDescription(mode)),
                selected = selected == mode,
                onClick = { onStateChange(state.copy(macvlanMode = mode)) }
            )
        }
    }

    if (showPicker) {
        HostInterfaceSheet(
            onDismiss = { showPicker = false },
            onPick = {
                onStateChange(state.copy(macvlanParent = it))
                showPicker = false
            }
        )
    }
}

/**
 * The add button under a list, outside the group so it reads as an action
 * rather than another entry. When the list above grows by [count], the page
 * scrolls the button back into view, so adding a fourth interface does not
 * leave the user hunting for the button.
 */
@Composable
fun GroupAddButton(label: String, count: Int = 0, onClick: () -> Unit) {
    val requester = remember { BringIntoViewRequester() }
    var last by remember { mutableIntStateOf(count) }
    LaunchedEffect(count) {
        if (count > last) {
            // The new entry expands in from zero height. A request made now is already
            // satisfied, the button is still on screen, and the entry then grows and
            // pushes it off. Ask once the entry has its height.
            delay(300)
            requester.bringIntoView()
        }
        last = count
    }
    AddEntryButton(
        label = label,
        onClick = onClick,
        modifier = Modifier
            .bringIntoViewRequester(requester)
            .padding(start = screenGutter(), end = screenGutter(), bottom = 12.dp)
    )
}

/**
 * The group a list's entries sit in. It folds away with the last entry and opens
 * with the first, instead of popping in and out of the page.
 */
@Composable
fun EntryGroup(visible: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
        exit = shrinkVertically(motion.defaultSpatialSpec()) + fadeOut(motion.defaultEffectsSpec())
    ) {
        // Remembered inside the group, so entries composed while the group
        // itself expands in ride its animation instead of adding their own.
        var settled by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { settled = true }
        CompositionLocalProvider(LocalEntryGroupSettled provides settled) {
            SettingsGroup(content = content)
        }
    }
}
