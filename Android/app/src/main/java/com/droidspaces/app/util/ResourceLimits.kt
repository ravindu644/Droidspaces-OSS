package com.droidspaces.app.util

import android.app.ActivityManager
import android.content.Context
import android.system.Os
import android.system.OsConstants
import com.droidspaces.app.R
import java.text.NumberFormat
import java.util.Locale

object ResourceLimits {
    /** The backend's default CFS period, cpu_quota is microseconds per this. */
    const val CPU_PERIOD_US = 100_000L
    const val MEMORY_STEP_MB = 128
    const val DEFAULT_PIDS = 1024L
    /** The backend's floor (DS_MIN_PIDS_LIMIT): below it there is no room for a shell. */
    const val MIN_PIDS = 16L
    /** The kernel's own ceiling for pids.max, and the backend's. */
    const val MAX_PIDS = 4_194_304L

    /** 0 is "no limit" and always fine. */
    fun isValidPidsLimit(limit: Long): Boolean = limit == 0L || limit >= MIN_PIDS

    fun totalMemoryMb(context: Context): Int {
        val info = ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
        return (info.totalMem / (1024 * 1024)).toInt()
    }

    /** Configured cores, not online ones: availableProcessors() drops cores that are hotplugged off. */
    fun cpuCores(): Int = Os.sysconf(OsConstants._SC_NPROCESSORS_CONF).toInt().coerceAtLeast(1)

    fun formatMemory(context: Context, mb: Int): String =
        if (mb < 1024) context.getString(R.string.memory_mb, mb)
        else context.getString(R.string.memory_gb, String.format(Locale.getDefault(), "%.1f", mb / 1024f))

    /** A byte count for a size chip or a usage line: one decimal, binary units. */
    fun formatBytes(bytes: Long): String = when {
        bytes >= 1L shl 30 -> "%.1f GB".format(Locale.getDefault(), bytes / (1L shl 30).toDouble())
        bytes >= 1L shl 20 -> "%.1f MB".format(Locale.getDefault(), bytes / (1L shl 20).toDouble())
        bytes >= 1L shl 10 -> "%.0f KB".format(Locale.getDefault(), bytes / 1024.0)
        else -> "$bytes B"
    }

    /** A live figure: "3 MB", "412 MB", "10.8 GB". */
    private fun formatUsage(context: Context, kb: Long): String = when {
        kb < 1024 -> context.getString(R.string.memory_kb, kb.toString())
        kb < 1024 * 1024 -> context.getString(R.string.memory_mb, (kb / 1024).toInt())
        else -> context.getString(
            R.string.memory_gb,
            NumberFormat.getInstance().apply { maximumFractionDigits = 1 }.format(kb / 1048576.0)
        )
    }

    /** "412 MB of 1 GB", or "10.8 of 32 GB" where both are in the same unit. Without a [totalKb] only what is used. */
    fun usageLabel(context: Context, usedKb: Long, totalKb: Long?): String {
        val used = formatUsage(context, usedKb)
        val total = formatUsage(context, totalKb ?: return used)
        val sameUnit = used.substringAfter(' ') == total.substringAfter(' ')
        return context.getString(R.string.used_of_total, if (sameUnit) used.substringBefore(' ') else used, total)
    }

    /** The cores in a cpuset list ("0,1,2" or "0-2") as runs of neighbours. */
    fun coreRuns(cpusetCpus: String): List<IntRange> {
        val cores = cpusetCpus.split(",").flatMap { part ->
            val ends = part.trim().split("-").mapNotNull { it.toIntOrNull() }
            if (ends.isEmpty()) emptyList() else (ends.first()..ends.last()).toList()
        }.distinct().sorted()
        return cores.fold(emptyList()) { runs, core ->
            val last = runs.lastOrNull()
            if (last?.last == core - 1) runs.dropLast(1) + listOf(last.first..core) else runs + listOf(core..core)
        }
    }

    /** "0-3", "0-1, 6", "4", for a place that shows a chip beside it. Null when any core will do. */
    fun coresShort(cpusetCpus: String): String? =
        coreRuns(cpusetCpus).ifEmpty { null }?.joinToString { if (it.first == it.last) "${it.first}" else "${it.first}-${it.last}" }

    /** How many cores' worth of time a quota is: "0.5", "2". */
    fun cpuShare(quota: Long): String =
        NumberFormat.getInstance().apply { maximumFractionDigits = 1 }.format(quota / CPU_PERIOD_US.toDouble())

    fun formatCores(context: Context, cores: Float): String {
        val n = if (cores % 1f == 0f) cores.toInt().toString() else String.format(Locale.getDefault(), "%.1f", cores)
        // shortcut: a fraction takes the form of 2, getQuantityString has no decimals. Ask ICU's PluralRules when a language reads wrong.
        return context.resources.getQuantityString(R.plurals.cpu_cores, if (cores % 1f == 0f) cores.toInt() else 2, n)
    }

    /** The limits a container has set, as short display values. Null where unlimited. */
    fun memoryLabel(context: Context, c: ContainerInfo): String? =
        c.memoryLimit.takeIf { it > 0 }?.let { formatMemory(context, (it / (1024 * 1024)).toInt()) }

    fun cpuLabel(context: Context, c: ContainerInfo): String? =
        c.cpuQuota.takeIf { it > 0 }?.let { formatCores(context, it.toFloat() / CPU_PERIOD_US) }

    fun pidsLabel(context: Context, c: ContainerInfo): String? =
        c.pidsLimit.takeIf { it > 0 }?.let { context.getString(R.string.limit_pids_value, it) }

    fun pinLabel(context: Context, cpusetCpus: String): String? =
        coreList(context, cpusetCpus)?.let { context.getString(R.string.limit_pin_value, it) }

    /** "0 to 3", "0 to 1, 6". Null when any core will do. */
    private fun coreList(context: Context, cpusetCpus: String): String? =
        coreRuns(cpusetCpus).ifEmpty { null }?.joinToString(context.getString(R.string.comma) + " ") {
            if (it.first == it.last) "${it.first}" else context.getString(R.string.limit_pin_range, "${it.first}", "${it.last}")
        }
}
