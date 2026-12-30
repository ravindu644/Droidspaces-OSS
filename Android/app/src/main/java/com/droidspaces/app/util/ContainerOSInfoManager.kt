package com.droidspaces.app.util

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.droidspaces.app.R
import java.io.IOException
import java.text.NumberFormat
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Live container status (OS name, hostname, IP, uptime, CPU, RAM) from one `show --json` call.
 * The name of the OS and the hostname are kept between starts of the app, the first for the icons
 * and the second for the terminal's tabs. The rest is true for one run of a container only, and
 * ends with it, see [live].
 */
object ContainerOSInfoManager {
    private const val TAG = "ContainerOSInfoManager"

    // In-memory cache for OS info (container name -> OSInfo)
    // The Panel's poll and each container's icon fetch write it from their own threads
    private val cache = ConcurrentHashMap<String, OSInfo>()

    /**
     * The last reading of each container, for as long as that run of it lasts: a new run has another
     * address, uptime and usage.
     */
    val live = mutableStateMapOf<String, OSInfo>()

    /** The last `show` gave no answer. What has no reading says so then, and does not go on waiting. */
    var noAnswer by mutableStateOf(false)
        private set

    // The init pid the backend last gave for each container, and when. Main thread only
    private val told = HashMap<String, Pair<Int?, Long>>()

    // When this visit began. Main thread only
    private var visitBegan = System.nanoTime()

    // Increments every time the icon cache is updated, Composables observe this to re-read icons
    val iconCacheVersion = mutableIntStateOf(0)

    // Context for accessing preferences (set when needed)
    @Volatile
    private var context: Context? = null

    /**
     * One container's status as reported by `show --json`.
     */
    data class OSInfo(
        val prettyName: String?,
        val name: String?,
        val version: String?,
        val versionId: String?,
        val id: String?,
        val hostname: String?,
        val ipAddress: String?,
        /** In seconds, when it was read. */
        private val uptimeThen: Long? = null,
        /** On the clock of [SystemClock.elapsedRealtime], in seconds, so that an older reading still tells the right uptime. */
        private val readAt: Long = 0,
        /** Read in the container's first minute, when the address can still be on its way. */
        val isSettling: Boolean = false,
        val cpuUsage: Double? = null,
        val ramUsedKb: Long? = null,
        val ramPercent: Double? = null,
        /** The memory limit in force. Null when unlimited, and then [ramPercent] is of the host's RAM. */
        val ramLimitKb: Long? = null,
        val anlandSocket: String? = null,
        /** The init's. Another one is another run. */
        val pid: Int? = null,
        /** Read on an earlier visit to the app, and not again since. Shown dimmed. */
        val isOld: Boolean = false
    ) {
        private val uptime: Long? get() = uptimeThen?.let { it + SystemClock.elapsedRealtime() / 1000 - readAt }

        /** "412 MB of 1 GB" under a limit, "412 MB" of the host without one. */
        fun ramLabel(context: Context): String? =
            ramUsedKb?.let { ResourceLimits.usageLabel(context, it, ramLimitKb) }

        fun cpuLabel(): String? = cpuUsage?.let { NumberFormat.getPercentInstance().format(it / 100) }

        /**
         * "Running for 5 h 22 min": the two largest units, and seconds only in the first minute.
         * Just "Running" while the uptime is not known.
         */
        fun runningFor(context: Context): String {
            val seconds = uptime ?: return context.getString(R.string.running)
            val duration = when {
                seconds >= 86400 -> context.getString(R.string.duration_days_hours, seconds / 86400, seconds % 86400 / 3600)
                seconds >= 3600 -> context.getString(R.string.duration_hours_minutes, seconds / 3600, seconds % 3600 / 60)
                seconds >= 60 -> context.getString(R.string.duration_minutes, seconds / 60)
                else -> context.getString(R.string.duration_seconds, seconds)
            }
            return context.getString(R.string.running_for, duration)
        }
    }

    /** One [fetchAll] for [running] containers. The few whose distribution it cannot name are asked themselves. */
    suspend fun readAhead(running: List<String>, appContext: Context) {
        val read = fetchAll(appContext) ?: return
        running.filter { read[it]?.prettyName == null }.forEach { prefetchDistroIcon(it, appContext) }
    }

    /**
     * Reads /etc/os-release from inside the container, for one where it is a link that `show` cannot
     * follow from outside, as on NixOS.
     */
    private suspend fun prefetchDistroIcon(containerName: String, appContext: Context) = withContext(Dispatchers.IO) {
        context = appContext.applicationContext
        try {
            val result = Root.read(
                "${Constants.DROIDSPACES_BINARY_PATH} --name=${ContainerCommandBuilder.quote(containerName)} run 'cat /etc/os-release 2>/dev/null || echo'"
            )
            if (!result.isSuccess || result.out.isEmpty()) return@withContext
            val osInfo = parseOSRelease(result.out)
            val existing = cache[containerName]
            if (existing != null) {
                // Merge into the existing entry, whose hostname this read does not have
                val updated = existing.copy(
                    prettyName = osInfo.prettyName ?: existing.prettyName,
                    name = osInfo.name ?: existing.name
                )
                // Every card reads its icon again when the version changes, so not for the same answer
                if (updated == existing) return@withContext
                cache[containerName] = updated
                PreferencesManager.getInstance(appContext).saveContainerOSInfo(containerName, updated)
            } else {
                // No existing entry: write to persistent prefs only (for icon rendering on next
                // app start), but skip in-memory cache so getCachedOSInfo returns null and the
                // ViewModel's fetchAll() loop populates a full entry with hostname.
                PreferencesManager.getInstance(appContext).saveContainerOSInfo(containerName, osInfo)
            }
            iconCacheVersion.intValue++
            Log.i(TAG, "Icon prefetch done for $containerName: ${osInfo.prettyName}")
        } catch (e: Exception) {
            Log.w(TAG, "Icon prefetch failed for $containerName", e)
        }
    }

    /** What the installer learned about a new container, so that its card has the icon before the first start. */
    fun saveDistro(containerName: String, distro: String, appContext: Context) {
        val info = OSInfo(null, distro, null, null, null, null, null)
        PreferencesManager.getInstance(appContext).saveContainerOSInfo(containerName, info)
        iconCacheVersion.intValue++
    }

    /**
     * One `show --json` round trip: live status of every running container, keyed by
     * name. A container missing from the result is not running. Null when `show` failed
     * or gave no answer, which says nothing about any container: callers keep what they have.
     */
    suspend fun fetchAll(appContext: Context): Map<String, OSInfo>? = withContext(Dispatchers.IO) {
        context = appContext.applicationContext
        val began = System.nanoTime()
        val readAt = SystemClock.elapsedRealtime() / 1000
        try {
            val result = Root.read(ContainerCommandBuilder.buildShowCommand())
            if (!result.isSuccess) throw IOException("`show` failed")
            val root = JSONObject(result.out.joinToString(""))
            val ramTotalKb = root.optLong("ram_total_kb")
            val running = root.getJSONArray("running")
            val out = (0 until running.length())
                .map { running.getJSONObject(it) }
                .associate { it.getString("name") to toOSInfo(it, ramTotalKb, readAt) }
            val prefs = PreferencesManager.getInstance(appContext)
            var newDistro = false
            out.forEach { (name, info) ->
                val last = getCachedOSInfo(name, appContext)
                // A name that could not be read takes nothing away from the one that is known
                val lasting = OSInfo(info.prettyName ?: last?.prettyName, last?.name, null, null, null, info.hostname, null)
                if (lasting == last) return@forEach
                cache[name] = lasting
                prefs.saveContainerOSInfo(name, lasting)
                if (lasting.prettyName != last?.prettyName) newDistro = true
            }
            withContext(Dispatchers.Main) {
                keep(out, began)
                noAnswer = false
                if (newDistro) iconCacheVersion.intValue++
            }
            out
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching container status", e)
            withContext(Dispatchers.Main) { gaveNoAnswer(began) }
            null
        }
    }

    /**
     * Takes [readings] into [live]. One takes a while, so it can be of a run that ended meanwhile:
     * against an answer about the pid that came after it [began], the pid has to be the same. One
     * that Android froze with the app comes in hours later, and is of the last visit.
     */
    internal fun keep(readings: Map<String, OSInfo>, began: Long) {
        if (began < visitBegan) return
        readings.forEach { (name, info) ->
            val answer = told[name]
            if (answer != null && answer.second >= began && answer.first != info.pid) return@forEach
            heard(name, info.pid, began)
            live[name] = info
        }
    }

    /**
     * Notes the init pid of a container, and ends its count of services with the run it was of. Goes
     * by the last pid heard and not by [live]: a reading can be gone while its run goes on, and
     * nobody counts again for the same run.
     */
    private fun heard(name: String, pid: Int?, at: Long) {
        val last = told.put(name, pid to at)?.first
        if (last != null && last != pid) ContainerUsersManager.forgetServices(name)
    }

    /**
     * A `show` that [began] then failed. What this visit has read stays. What an earlier one read
     * goes: nothing is on its way to replace it, and the pages can then say so.
     */
    internal fun gaveNoAnswer(began: Long) {
        if (began < visitBegan) return
        noAnswer = true
        live.filterValues { it.isOld }.keys.forEach(live::remove)
    }

    /** Drops the reading of every container that has another init pid now, or none. [pids] is by name. */
    fun endRuns(pids: Map<String, Int?>) {
        val now = System.nanoTime()
        pids.forEach { (name, pid) ->
            heard(name, pid, now)
            if (live[name]?.pid != pid) live.remove(name)
        }
    }

    /**
     * For somebody who comes back to the app: the process can outlive a visit by hours, and what it
     * read then may not be true now. It stays, marked as old, until [endRuns] hears that its run is
     * over, a new reading takes its place, or none can be had.
     */
    fun startVisit() {
        live.putAll(live.mapValues { it.value.copy(isOld = true) })
        ContainerUsersManager.ageServices()
        noAnswer = false
        visitBegan = System.nanoTime()
    }

    /**
     * Asks which runs are over, for a page that comes back with old readings on it: a container may
     * have been restarted from outside, or by itself. Much faster than a reading, which measures
     * the CPU for a while. Each answer counts as it comes, so that what is over goes at once.
     */
    suspend fun endRunsThatAreOver() {
        live.keys.toList().forEach { name ->
            ContainerManager.checkContainerStatus(name)?.let { (_, pid) -> endRuns(mapOf(name to pid)) }
        }
    }

    private fun toOSInfo(obj: JSONObject, ramTotalKb: Long, readAt: Long): OSInfo {
        val ramUsedKb = obj.optLong("ram_used_kb")
        // Limits in force, 0 when unlimited or when the backend predates them.
        // Usage is then shown against the container's own allowance instead of
        // the whole host.
        val ramLimitKb = obj.optLong("ram_limit_kb")
        val cpuLimitPermill = obj.optLong("cpu_limit_permill")
        val ramBaseKb = if (ramLimitKb > 0) ramLimitKb else ramTotalKb
        val cpuPermill = obj.optLong("cpu_permill")
        // Negative when the backend could not tell
        val uptime = obj.optLong("uptime_sec", -1)
        return OSInfo(
            prettyName = obj.optString("os").ifEmpty { null },
            name = null,
            version = null,
            versionId = null,
            id = null,
            hostname = obj.optString("hostname").ifEmpty { null },
            ipAddress = obj.optString("ip").ifEmpty { null },
            anlandSocket = obj.optString("anland_sock").ifEmpty { null },
            uptimeThen = uptime.takeIf { it >= 0 },
            readAt = readAt,
            isSettling = uptime in 0..59,
            cpuUsage = (if (cpuLimitPermill > 0) cpuPermill * 100.0 / cpuLimitPermill else cpuPermill / 10.0).coerceIn(0.0, 100.0),
            ramUsedKb = if (ramTotalKb > 0) ramUsedKb else null,
            ramPercent = if (ramTotalKb > 0) (ramUsedKb.toDouble() / ramBaseKb * 100.0).coerceIn(0.0, 100.0) else null,
            ramLimitKb = ramLimitKb.takeIf { it > 0 },
            pid = obj.optInt("pid").takeIf { it > 0 }
        )
    }

    /**
     * Get cached OS info without fetching (returns null if not cached).
     * Checks both in-memory and persistent cache.
     */
    fun getCachedOSInfo(containerName: String, appContext: Context? = null): OSInfo? {
        // Check in-memory cache first
        cache[containerName]?.let { return it }

        // Check persistent cache
        val ctx = appContext ?: context
        if (ctx != null) {
            val prefsManager = PreferencesManager.getInstance(ctx)
            val cachedInfo = prefsManager.loadContainerOSInfo(containerName)
            if (cachedInfo != null) {
                // Restore to in-memory cache
                cache[containerName] = cachedInfo
                return cachedInfo
            }
        }

        return null
    }

    /** Forgets one container, in memory and in the persistent cache. */
    fun clearCache(containerName: String, appContext: Context? = null) {
        cache.remove(containerName)
        live.remove(containerName)
        (appContext ?: context)?.let { PreferencesManager.getInstance(it).clearContainerOSInfo(containerName) }
    }

    /** KEY=value lines, quotes stripped; the five fields the card shows. */
    private fun parseOSRelease(output: List<String>): OSInfo {
        val kv = output.filter { "=" in it }.associate {
            it.substringBefore("=").trim() to
                it.substringAfter("=").trim().removeSurrounding("\"").removeSurrounding("'").ifEmpty { null }
        }
        return OSInfo(kv["PRETTY_NAME"], kv["NAME"], kv["VERSION"], kv["VERSION_ID"], kv["ID"], null, null, null)
    }
}
