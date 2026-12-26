package com.droidspaces.app.ui.component

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.droidspaces.app.R
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/** A core as the page lists it, with its top clock in kHz, 0 where the kernel has no cpufreq for it. */
data class Core(val id: Int, val maxKhz: Long)

/**
 * The device's cores. Through the root shell, so no SELinux rule on sysfs decides
 * what the page shows. The config screen reads them as it opens, so the page
 * never draws empty and fills in a moment later.
 */
suspend fun readCores(): List<Core> = withContext(Dispatchers.IO) {
    Shell.cmd(
        "for c in /sys/devices/system/cpu/cpu[0-9]*; do " +
            "echo \"\${c##*/cpu} \$(cat \$c/cpufreq/cpuinfo_max_freq 2>/dev/null)\"; done"
    ).exec().out.mapNotNull { line ->
        val parts = line.trim().split(" ")
        parts[0].toIntOrNull()?.let { Core(it, parts.getOrNull(1)?.toLongOrNull() ?: 0) }
    }.sortedBy { it.id }
}

/** Whether a cpuset_cpus list such as "0-3,6" holds [id]. Ranges are never expanded. */
private fun inCpuList(list: String, id: Int) = list.split(",").any { part ->
    val ends = part.split("-").mapNotNull { it.trim().toIntOrNull() }
    ends.isNotEmpty() && id in ends.first()..ends.last()
}

/** [ids] as the kernel prints a cpu list: 0-3,6. Short however many cores are picked. */
private fun cpuList(ids: List<Int>): String {
    val ranges = mutableListOf<IntRange>()
    for (id in ids.sorted()) {
        val last = ranges.lastOrNull()
        if (last != null && last.last == id - 1) ranges[ranges.size - 1] = last.first..id else ranges += id..id
    }
    return ranges.joinToString(",") { if (it.first == it.last) "${it.first}" else "${it.first}-${it.last}" }
}

/**
 * The cores a container may run on, as a draft. Only the listed cores can be
 * picked, so a saved list never names one this device does not have. None
 * picked is no pin at all.
 */
@Composable
fun CorePinPage(initial: String, cores: List<Core>, onSave: (String) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val initialOn = remember(initial, cores) { cores.map { it.id }.filter { inCpuList(initial, it) } }
    var on by rememberSaveable(cores) { mutableStateOf(initialOn) }

    DraftPageScaffold(
        title = context.getString(R.string.limit_pin),
        dirty = on.toSet() != initialOn.toSet(),
        canSave = true,
        onSave = { onSave(cpuList(on)) },
        onClose = onClose
    ) {
        Spacer(Modifier.height(8.dp))
        GroupIntro(context.getString(R.string.limit_pin_intro))
        if (cores.isNotEmpty()) {
            SettingsGroup {
                cores.forEach { core ->
                    SwitchItem(
                        title = context.getString(R.string.limit_pin_core, core.id),
                        summary = core.maxKhz.takeIf { it > 0 }?.let {
                            context.getString(R.string.limit_pin_clock, String.format(Locale.getDefault(), "%.2f", it / 1e6))
                        },
                        checked = core.id in on,
                        onCheckedChange = { checked -> on = if (checked) on + core.id else on - core.id }
                    )
                }
            }
        }
    }
}
