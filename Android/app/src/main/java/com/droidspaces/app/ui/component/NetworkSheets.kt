package com.droidspaces.app.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.droidspaces.app.R
import com.droidspaces.app.ui.theme.JetBrainsMono
import com.droidspaces.app.ui.theme.MonoMedium
import com.droidspaces.app.ui.util.FocusUtils
import com.droidspaces.app.util.ContainerManager
import com.droidspaces.app.util.GatewayErrors
import com.droidspaces.app.util.PortForward
import com.droidspaces.app.util.ValidationUtils

/**
 * Pick upstream interfaces in the order they should be tried: each tap numbers
 * the interface, a second tap takes it out and closes the gap. The list opens
 * with what is already set, ticked in its order, so the sheet edits the whole
 * list rather than only adding to it; names already set but not up right now,
 * a wildcard for instance, are listed too. A typed name, wildcards allowed,
 * goes after the picked ones. [max] caps the list.
 */
@Composable
fun UpstreamPickerSheet(
    current: List<String>,
    max: Int,
    onDismiss: () -> Unit,
    onDone: (List<String>) -> Unit,
) {
    val context = LocalContext.current
    var live by remember { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(Unit) { live = ContainerManager.listUpstreamInterfaces() }
    val picked = remember { mutableStateListOf<String>().apply { addAll(current) } }
    var typed by rememberSaveable { mutableStateOf("") }

    val result = (picked + listOfNotNull(typed.trim().takeIf { it.isNotEmpty() })).distinct()
    val canSave = result != current && result.size <= max

    DsBottomSheet(
        onDismiss = onDismiss,
        title = context.getString(R.string.add_upstream_interface),
        titleAction = { DsRefreshButton(context.getString(R.string.refresh), { live = ContainerManager.listUpstreamInterfaces() }) },
        footer = {
            DialogFooterRow(
                dismissLabel = context.getString(R.string.cancel),
                confirmLabel = context.getString(R.string.ok),
                onDismiss = { close(onDismiss) },
                onConfirm = { close { onDone(result) } },
                confirmEnabled = canSave
            )
        }
    ) {
        SheetIntro(context.getString(R.string.add_interfaces_lead))
        PickList(live?.let { (current + it).distinct() }) { iface ->
            val order = picked.indexOf(iface)
            GroupRow(
                title = iface,
                titleStyle = MonoMedium,
                modifier = Modifier.groupRow().toggleable(value = order >= 0, role = Role.Checkbox) { on ->
                    if (on) { if (picked.size < max) picked.add(iface) } else picked.remove(iface)
                },
                leading = { OrderBox(if (order >= 0) order + 1 else null) }
            )
        }
        val full = picked.size >= max
        RowGroup {
            GroupField {
                MonoField(
                    value = typed,
                    onValueChange = { typed = ValidationUtils.ifaceNameInput(it, wildcards = true) },
                    label = context.getString(R.string.or_type_a_name),
                    placeholder = "v4-rmnet_data*",
                    // At the cap, a tap on another row or a typed name cannot fit; say so
                    // rather than leave OK grey for no visible reason.
                    supporting = if (full) context.getString(R.string.upstream_max, max) else context.getString(R.string.add_interfaces_manual_hint),
                    isError = result.size > max
                )
            }
        }
    }
}

/**
 * Pick the one host interface a macvlan sits on, or type its exact name. A
 * typed name keeps only interface-name characters, because it goes into the
 * config file as a key=value line.
 */
@Composable
fun HostInterfaceSheet(onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val context = LocalContext.current
    var available by remember { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(Unit) { available = ContainerManager.listEthernetInterfaces() }
    var selected by rememberSaveable { mutableStateOf("") }
    var typed by rememberSaveable { mutableStateOf("") }
    val choice = typed.ifBlank { selected }

    DsBottomSheet(
        onDismiss = onDismiss,
        title = context.getString(R.string.macvlan_parent),
        titleAction = { DsRefreshButton(context.getString(R.string.refresh), { available = ContainerManager.listEthernetInterfaces() }) },
        footer = {
            DialogFooterRow(
                dismissLabel = context.getString(R.string.cancel),
                confirmLabel = context.getString(R.string.ok),
                onDismiss = { close(onDismiss) },
                onConfirm = { close { onPick(choice) } },
                confirmEnabled = choice.isNotBlank()
            )
        }
    ) {
        SheetIntro(context.getString(R.string.macvlan_parent_hint))
        PickList(available, Modifier.selectableGroup()) { iface ->
            val on = typed.isBlank() && selected == iface
            GroupRow(
                title = iface,
                titleStyle = MonoMedium,
                modifier = Modifier.groupRow().selectable(selected = on, role = Role.RadioButton) { selected = iface; typed = "" },
                leading = { RadioButton(selected = on, onClick = null) }
            )
        }
        RowGroup {
            GroupField {
                MonoField(
                    value = typed,
                    onValueChange = { typed = ValidationUtils.ifaceNameInput(it) },
                    label = context.getString(R.string.or_type_exact_name),
                    placeholder = "eth1"
                )
            }
        }
    }
}

/**
 * The three values a container plugs into its gateway with, as a draft. They hardly ever change, so
 * the page shows them in one row. [validate] checks all three, also against the other containers,
 * and OK waits until it finds nothing. A field that still says what an empty one means goes back as
 * it came, so opening the sheet never writes a default into the config.
 */
@Composable
fun GatewayLanSheet(
    iface: String,
    net: String,
    bridge: String,
    validate: (iface: String, net: String, bridge: String) -> GatewayErrors,
    onDismiss: () -> Unit,
    onDone: (iface: String, net: String, bridge: String) -> Unit,
) {
    val context = LocalContext.current
    val shownIface = ValidationUtils.effGatewayIface(iface)
    val shownNet = ValidationUtils.effGatewayNet(net)
    var draftIface by rememberSaveable { mutableStateOf(shownIface) }
    var draftNet by rememberSaveable { mutableStateOf(shownNet) }
    var draftBridge by rememberSaveable { mutableStateOf(bridge) }
    val errors = validate(draftIface, draftNet, draftBridge)

    DsBottomSheet(
        onDismiss = onDismiss,
        title = context.getString(R.string.gateway_lan),
        footer = {
            DialogFooterRow(
                dismissLabel = context.getString(R.string.cancel),
                confirmLabel = context.getString(R.string.ok),
                onDismiss = { close(onDismiss) },
                onConfirm = {
                    close {
                        onDone(
                            if (draftIface == shownIface) iface else draftIface,
                            if (draftNet == shownNet) net else draftNet,
                            draftBridge
                        )
                    }
                },
                confirmEnabled = errors.iface == null && errors.net == null && errors.bridge == null
            )
        }
    ) {
        SheetIntro(context.getString(R.string.gateway_lan_intro))

        @Composable
        fun LanField(value: String, label: Int, placeholder: Int, help: Int, error: String?, last: Boolean, onChange: (String) -> Unit) {
            GroupField {
                MonoField(
                    value = value,
                    onValueChange = { onChange(ValidationUtils.ifaceNameInput(it)) },
                    label = context.getString(label),
                    placeholder = context.getString(placeholder),
                    supporting = error ?: context.getString(help),
                    isError = error != null,
                    imeAction = if (last) ImeAction.Done else ImeAction.Next
                )
            }
        }
        RowGroup {
            LanField(draftIface, R.string.gateway_iface_label, R.string.gateway_iface_hint, R.string.gateway_iface_help, errors.iface, last = false) { draftIface = it }
            LanField(draftNet, R.string.gateway_net, R.string.gateway_net_hint, R.string.gateway_net_help, errors.net, last = false) { draftNet = it }
            LanField(draftBridge, R.string.gateway_bridge, R.string.gateway_bridge_hint, R.string.gateway_bridge_help, errors.bridge, last = true) { draftBridge = it }
        }
    }
}

/** Add one port forward, checked against the rules already in the list. */
@Composable
fun AddPortForwardSheet(existing: List<PortForward>, onDismiss: () -> Unit, onAdd: (PortForward) -> Unit) {
    val context = LocalContext.current
    var hostPort by rememberSaveable { mutableStateOf("") }
    var containerPort by rememberSaveable { mutableStateOf("") }
    var proto by rememberSaveable { mutableStateOf("tcp") }
    val errs = ValidationUtils.validatePortForward(hostPort, containerPort, proto, existing, context)
    val valid = hostPort.isNotBlank() && errs.isValid
    val add = { if (valid) onAdd(PortForward(hostPort.trim(), containerPort.trim().ifEmpty { null }, proto)) }

    DsBottomSheet(
        onDismiss = onDismiss,
        title = context.getString(R.string.add_port_forward),
        footer = {
            DialogFooterRow(
                dismissLabel = context.getString(R.string.cancel),
                confirmLabel = context.getString(R.string.add),
                onDismiss = { close(onDismiss) },
                onConfirm = { if (valid) close(add) },
                confirmEnabled = valid
            )
        }
    ) {
        SheetIntro(context.getString(R.string.port_forward_examples))

        @Composable
        fun PortField(value: String, label: String, error: String?, supporting: String?, placeholder: String?, last: Boolean, modifier: Modifier, onChange: (String) -> Unit) {
            OutlinedTextField(
                value = value,
                onValueChange = { if (it.all { c -> c.isDigit() || c == '-' }) onChange(it) },
                label = { Text(label, maxLines = 1) },
                placeholder = placeholder?.let { { Text(it, maxLines = 1) } },
                isError = error != null || (errs.pair != null && value.isNotEmpty()),
                supportingText = (error ?: supporting)?.let { { Text(it) } },
                trailingIcon = errorIcon(error != null),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = JetBrainsMono, textDirection = TextDirection.Ltr),
                shape = MaterialTheme.shapes.large,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = if (last) ImeAction.Done else ImeAction.Next),
                keyboardActions = if (last) FocusUtils.clearFocusKeyboardActions() else KeyboardActions.Default,
                modifier = modifier
            )
        }

        val host = @Composable { m: Modifier ->
            PortField(hostPort, context.getString(R.string.host_port), errs.host, null, null, false, m) { hostPort = it }
        }
        val cont = @Composable { m: Modifier ->
            PortField(
                containerPort, context.getString(R.string.container_port), errs.container,
                context.getString(R.string.optional), context.getString(R.string.same_as_host), true, m
            ) { containerPort = it }
        }
        RowGroup {
            GroupField {
                if (isCompactWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        host(Modifier.fillMaxWidth())
                        cont(Modifier.fillMaxWidth())
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        host(Modifier.weight(1f))
                        cont(Modifier.weight(1f))
                    }
                }
                errs.pair?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(start = 16.dp, top = 4.dp)
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                context.getString(R.string.protocol),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 16.dp)
            )
            ConnectedButtons(listOf("tcp", "udp", "tcp6", "udp6"), proto, label = { it.uppercase() }, onSelect = { proto = it })
        }
    }
}

/** The line of help under a sheet's title. */
@Composable
private fun SheetIntro(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** The interfaces on the phone now, which can be a dozen; a line of text when there are none. */
@Composable
private fun PickList(items: List<String>?, modifier: Modifier = Modifier, row: @Composable (String) -> Unit) {
    if (items == null) return
    if (items.isEmpty()) SheetIntro(LocalContext.current.getString(R.string.no_interfaces_found))
    else CappedRowGroup(modifier) { items.forEach { row(it) } }
}

/** A checkbox that shows the pick order instead of a tick. */
@Composable
private fun OrderBox(order: Int?) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.extraSmall
    Box(
        modifier = Modifier
            .size(24.dp)
            .then(if (order != null) Modifier.background(colors.primary, shape) else Modifier.border(2.dp, colors.onSurfaceVariant, shape)),
        contentAlignment = Alignment.Center
    ) {
        if (order != null) Text(order.toString(), style = MaterialTheme.typography.labelMedium, color = colors.onPrimary)
    }
}
