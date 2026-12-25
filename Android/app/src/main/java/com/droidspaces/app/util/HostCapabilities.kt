package com.droidspaces.app.util

import android.content.Context
import android.os.Build
import android.util.Log
import com.droidspaces.app.R
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * What the running kernel can do, from one `droidspaces --json check` call.
 * The config form greys out what the host cannot honour, and [coerce] fixes a
 * saved config that already holds such a value.
 */
data class HostCapabilities(
    val flags: Map<String, Boolean>,
    val requirementsMet: Boolean,
    val backendVersion: String
) {
    /** A key the backend did not report means an older build, so the control stays enabled. */
    fun has(key: String): Boolean = flags[key] ?: true

    private val natSupported get() = has("net_ns") && has("veth")

    /**
     * Bind mounts with :owner. Must be reported outright, not assumed like [has]: a backend
     * too old to know the option reads :ro:owner as one unknown flag and drops the :ro.
     */
    val idmappedBinds get() = flags["idmapped_binds"] == true

    /**
     * NAT needs a network namespace and veth, gateway additionally a bridge.
     * Macvlan must be reported outright: a backend too old to know the key
     * would read net_mode=macvlan as unknown and fall back to NAT.
     */
    fun supportedNetModes(): List<String> = ALL_NET_MODES.filter {
        when (it) {
            "nat" -> natSupported
            "gateway" -> natSupported && has("bridge")
            "macvlan" -> has("net_ns") && flags["macvlan"] == true
            else -> true
        }
    }

    /**
     * Every correction collected into one copy: unsupported features off, IPv6
     * forced off in NAT without IPv6 NAT, an unsupported network mode back to host.
     * Limit values are left alone, the backend skips what it cannot apply.
     *
     * [unprivilegedRules] go first. Host networking is not an unprivileged
     * container's to fall back to, so its fallback is NAT, or no network at all.
     */
    fun coerce(config: ContainerConfigState): ContainerConfigState {
        val s = unprivilegedRules(config)
        val mode = when {
            s.netMode in supportedNetModes() -> s.netMode
            !s.unprivileged -> "host"
            natSupported -> "nat"
            else -> "none"
        }
        val hwAccess = s.enableHwAccess && has("devtmpfs")
        // The Android version is the one thing about Zygone that never changes on a phone.
        // A missing module or a stopped daemon is left alone: the backend skips the mount then.
        val zygone = s.enableZygone && has("zygone_os")
        return s.copy(
            netMode = mode,
            enableHwAccess = hwAccess,
            volatileMode = s.volatileMode && has("overlayfs"),
            allowSandboxing = s.allowSandboxing && has("user_ns"),
            forceCgroupv1 = s.forceCgroupv1 && has("cgroup2"),
            // Anland needs the GPU nodes. A config that came with Anland and Zygone both on
            // keeps both: which one was meant is the user's to say, and the backend starts
            // neither until they do.
            enableAnland = s.enableAnland && has("anland") && (hwAccess || s.enableGpuMode),
            enableZygone = zygone,
            disableIPv6 = s.disableIPv6 || (mode == "nat" && !has("ipv6_nat"))
        )
    }

    companion object {
        private const val TAG = "HostCapabilities"
        val ALL_NET_MODES = listOf("nat", "host", "none", "gateway", "macvlan")

        /**
         * The modes to offer. [caps] is null until the first probe, and nothing is held
         * back for the kernel then. The host's network namespace is never an unprivileged
         * container's to share: its root is not root there.
         */
        fun netModes(caps: HostCapabilities?, unprivileged: Boolean): List<String> =
            (caps?.supportedNetModes() ?: ALL_NET_MODES).filter { it != "host" || !unprivileged }

        /**
         * Why this kernel cannot run an unprivileged container, as the string to show,
         * or null when it can. The backend needs user namespaces, a cgroup v2 host
         * and seccomp filters.
         */
        fun unprivilegedBlocker(caps: HostCapabilities?): Int? = when {
            caps == null -> null
            !caps.has("user_ns") -> R.string.allow_userns_description_not_supported
            !caps.has("cgroup2") -> R.string.ctype_unpriv_needs_cgroup2
            !caps.has("seccomp") -> R.string.ctype_unpriv_needs_seccomp
            else -> null
        }

        /**
         * [coerce] for a caller that may have no probe yet. What an unprivileged
         * container cannot have needs no answer from the kernel, so that part always runs.
         */
        fun coerce(caps: HostCapabilities?, s: ContainerConfigState): ContainerConfigState =
            caps?.coerce(s) ?: unprivilegedRules(s)

        /**
         * What the backend takes from an unprivileged container at start, with a warning:
         * host networking becomes NAT, and hardware access, cgroup v1, Android storage
         * and the privileged flags are dropped (ds_unprivileged_fallbacks). Doing the
         * same here keeps the form and the saved config saying what will boot.
         *
         * Anland works in both types but needs the GPU nodes. When Hardware Access was what
         * brought them, GPU Access takes over, or [coerce] would turn Anland off too.
         * [ContainerConfigState.unprivileged] itself never changes here: it follows the
         * rootfs, not the form.
         */
        private fun unprivilegedRules(s: ContainerConfigState): ContainerConfigState =
            if (!s.unprivileged) s else s.copy(
                netMode = if (s.netMode == "host") "nat" else s.netMode,
                enableHwAccess = false,
                enableGpuMode = s.enableGpuMode || (s.enableHwAccess && s.enableAnland),
                enableAndroidStorage = false,
                forceCgroupv1 = false,
                privileged = ""
            )

        private val _state = MutableStateFlow<HostCapabilities?>(null)

        /** Null until the first probe or cache load; nothing is greyed out before then. */
        val state: StateFlow<HostCapabilities?> = _state.asStateFlow()

        private const val BOOT_ID_PATH = "/proc/sys/kernel/random/boot_id"

        /** Read as the app, no root. Vendor SELinux policy may deny it, so empty means unknown. */
        private fun appBootId(): String =
            try { File(BOOT_ID_PATH).readText().trim() } catch (e: Exception) { "" }

        /** Read as root. Only called once root and the backend are known good. */
        private fun rootBootId(): String =
            try { Shell.cmd("cat $BOOT_ID_PATH").exec().out.firstOrNull()?.trim().orEmpty() } catch (e: Exception) { "" }

        /** The app read is free; the root shell is the fallback for a policy that denies it. */
        private fun bootId(): String = appBootId().ifEmpty { rootBootId() }

        /**
         * The backend never knows about the Anland app, so the app folds it into the
         * same flag map and the form, [coerce] and the installer gate on it like any
         * kernel feature. Never cached: a new install must show up on the next look.
         */
        private fun appFlags(context: Context) = mapOf(
            // The Anland 5.x app has minSdk 30. Asked here, so the form and coerce() agree.
            "anland" to (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && installed(context, "com.anland.consumer")),
            // Zygone's daemon does not start below Android 10.
            "zygone_os" to (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        )

        private fun installed(context: Context, pkg: String) =
            try { context.packageManager.getPackageInfo(pkg, 0); true } catch (e: Exception) { false }

        /** Re-reads only the app flags. For a screen that resumes after the user installed the app. */
        fun refreshApps(context: Context) {
            _state.update { it?.copy(flags = it.flags + appFlags(context)) }
        }

        private fun parse(context: Context, json: String): HostCapabilities? = try {
            val obj = JSONObject(json)
            val flags = buildMap {
                for (key in obj.keys()) (obj.opt(key) as? Number)?.let { put(key, it.toInt() != 0) }
                putAll(appFlags(context))
            }
            HostCapabilities(flags, obj.optInt("requirements_met", 1) != 0, obj.optString("version"))
        } catch (e: Exception) {
            null
        }

        /**
         * Fast seed at process start, before root exists: trust the saved copy only
         * if the app can read the boot id itself and it matches. An unreadable id
         * must never match, so a denied read just leaves the seeding to
         * [refreshIfStale].
         */
        fun load(context: Context) {
            val prefs = PreferencesManager.getInstance(context)
            val boot = appBootId()
            if (boot.isEmpty() || prefs.cachedHostCapabilitiesBootId != boot) return
            prefs.cachedHostCapabilities?.let { parse(context, it) }?.let { _state.value = it }
        }

        /**
         * Runs once root and the backend are available, so the boot id can fall
         * back to a root read and SELinux cannot hide a reboot from us. Same boot
         * and same backend version: reuse the saved copy. Anything else: probe.
         */
        suspend fun refreshIfStale(context: Context) = withContext(Dispatchers.IO) {
            val prefs = PreferencesManager.getInstance(context)
            val boot = bootId()
            val sameBoot = boot.isNotEmpty() && boot == prefs.cachedHostCapabilitiesBootId
            val cached = if (sameBoot) prefs.cachedHostCapabilities?.let { parse(context, it) } else null
            val installed = prefs.cachedDroidspacesVersion?.removePrefix("v")
            if (cached != null && (installed == null || installed == cached.backendVersion)) {
                if (_state.value == null) _state.value = cached
                return@withContext
            }
            refresh(context)
        }

        /** One root call. An older backend prints the text report here, which fails to parse and leaves the state alone. */
        suspend fun refresh(context: Context) = withContext(Dispatchers.IO) {
            try {
                val result = Root.read(ContainerCommandBuilder.buildCheckCommand())
                if (!result.isSuccess) return@withContext
                val json = result.out.joinToString("")
                val caps = parse(context, json) ?: return@withContext
                _state.value = caps
                PreferencesManager.getInstance(context).apply {
                    cachedHostCapabilities = json
                    cachedHostCapabilitiesBootId = bootId()
                }
            } catch (e: Exception) {
                Log.w(TAG, "check --json failed", e)
            }
        }
    }
}
