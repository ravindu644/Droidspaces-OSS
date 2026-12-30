package com.droidspaces.app.util

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * What only the inside of a container can tell: its login users from /etc/passwd, its init system
 * and its services. The last [Probe] is kept between runs of the app, but not the services, which
 * are of one run of the container.
 */
object ContainerUsersManager {
    /** [initSystem] is "systemd", "procd", "openrc", "runit" or "none". */
    data class Probe(val initSystem: String, val users: List<String>)

    /** The services from one reading. [isOld] is that of a reading, see [ContainerOSInfoManager.OSInfo]. */
    data class Services(val list: List<ServiceInfo>, val isOld: Boolean = false) {
        /** What the services page counts under Running. */
        val running = list.count { it.isRunning && it.isEnabled && !it.isMasked }
    }

    /**
     * The user names that may go into a root command. Names come out of a container, whose root can
     * write any line into /etc/passwd, so one that does not match is left out of every list here.
     * One that starts with a dash is an option to `droidspaces enter`.
     */
    val SAFE_USER = Regex("^[A-Za-z0-9_.@+][A-Za-z0-9_.@+-]*$")

    /** The last services of each container, for as long as that run of it lasts. */
    val services = mutableStateMapOf<String, Services>()

    // No page's own, because one page waits for what another has asked. Main thread only
    private val readings = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val onItsWay = HashMap<String, Deferred<List<ServiceInfo>>>()

    fun isReadingServices(containerName: String): Boolean = onItsWay[containerName]?.isActive == true

    /**
     * Reads the services with [read] and keeps them in [services]. Who asks while a reading is on its
     * way gets that one, also after the page that began it is gone. [anew] begins another, for after
     * a change that the one on its way may have missed. Throws what [read] throws.
     */
    suspend fun readServices(
        containerName: String, anew: Boolean = false, read: suspend (String) -> List<ServiceInfo>
    ): List<ServiceInfo> {
        val reading = onItsWay[containerName]?.takeIf { it.isActive && !anew } ?: readings.async {
            read(containerName).also {
                // Unless a newer one took its place, or the run or the visit it was of is over
                if (onItsWay[containerName] === coroutineContext[Job]) services[containerName] = Services(it)
            }
        }.also { onItsWay[containerName] = it }
        return reading.await()
    }

    fun forgetServices(containerName: String) {
        services.remove(containerName)
        onItsWay.remove(containerName)
    }

    fun ageServices() {
        services.putAll(services.mapValues { it.value.copy(isOld = true) })
        onItsWay.clear()
    }

    /** The last [Probe] saved, so that a page starts from it and not from "Checking". */
    fun saved(containerName: String, context: Context): Probe? = try {
        PreferencesManager.getInstance(context).getContainerProbe(containerName)?.let {
            val obj = JSONObject(it)
            val users = obj.getJSONArray("users")
            Probe(
                obj.getString("init"),
                (0 until users.length()).map(users::getString).filter(SAFE_USER::matches)
            )
        }
    } catch (e: JSONException) {
        null
    }

    fun save(containerName: String, probe: Probe, context: Context) {
        val obj = JSONObject()
            .put("init", probe.initSystem)
            .put("users", JSONArray(probe.users))
        PreferencesManager.getInstance(context).setContainerProbe(containerName, obj.toString())
    }

    /** The regular users (UID 1000 to 65533) as they are now, or null if the container gave no answer. */
    suspend fun getUsers(containerName: String): List<String>? = withContext(Dispatchers.IO) {
        val result = Root.read(
            "${Constants.DROIDSPACES_BINARY_PATH} --name=${ContainerCommandBuilder.quote(containerName)} run 'awk -F: \"\\\$3 >= 1000 && \\\$3 < 65534 && \\\$1 !~ /^(nixbld)/ {print \\\$1}\" /etc/passwd 2>/dev/null | tr \"\\n\" \",\" | sed \"s/,\\$//\"'"
        )

        if (!result.isSuccess) return@withContext null

        // Empty for a container with only root
        result.out.joinToString("").trim()
            .split(",")
            .map { it.trim() }
            .filter(SAFE_USER::matches)
    }

    // Each `run` joins the container's namespaces, so the details page asks for
    // the init system and the users in one entry instead of four
    private val PROBE_SCRIPT = """
        if command -v systemctl >/dev/null 2>&1; then echo systemd
        elif [ -f /etc/openwrt_release ] && { [ -x /sbin/procd ] || [ -x /sbin/ubusd ] || command -v ubus >/dev/null 2>&1 || command -v service >/dev/null 2>&1; }; then echo procd
        elif command -v rc-service >/dev/null 2>&1; then echo openrc
        elif command -v sv >/dev/null 2>&1; then echo runit
        else echo none; fi
        awk -F: '$3 >= 1000 && $3 < 65534 && $1 !~ /^(nixbld)/ {print $1}' /etc/passwd 2>/dev/null
    """.trimIndent()

    private val INIT_SYSTEMS = setOf("systemd", "procd", "openrc", "runit", "none")

    /** The container's init system and its regular users, from one `run`. Null if the container could not be entered. */
    suspend fun probe(containerName: String): Probe? = withContext(Dispatchers.IO) {
        val result = Root.read(
            "${Constants.DROIDSPACES_BINARY_PATH} --name=${ContainerCommandBuilder.quote(containerName)} run ${ContainerCommandBuilder.quote(PROBE_SCRIPT)}"
        )
        // What a killed probe printed is half an answer
        if (result.timedOut) return@withContext null
        val out = result.out.map { it.trim() }.filter { it.isNotEmpty() }

        val init = out.firstOrNull()?.takeIf { it in INIT_SYSTEMS } ?: return@withContext null
        Probe(init, out.drop(1).filter(SAFE_USER::matches))
    }
}

