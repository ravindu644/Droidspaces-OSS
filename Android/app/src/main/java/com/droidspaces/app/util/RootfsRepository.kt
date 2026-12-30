package com.droidspaces.app.util

import android.content.Context
import com.droidspaces.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

data class RootfsAsset(
    val name: String,
    val description: String,
    val architecture: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val buildDate: String,
    val author: String,
    val sourceRepoName: String
) {
    // Unique filename derived from metadata - avoids conflicts with generic names like rootfs.tar.xz
    // Includes a short hash of the download URL to guarantee uniqueness even across repos
    val uniqueFilename: String get() {
        val ext = when {
            downloadUrl.endsWith(".tar.xz") -> ".tar.xz"
            downloadUrl.endsWith(".tar.gz")  -> ".tar.gz"
            else -> ".tar.xz"
        }
        val sanitized = "$name $author".trim()
            .replace(Regex("[^a-zA-Z0-9._-]"), "-")
            .replace(Regex("-{2,}"), "-")
            .trimEnd('-')
        val urlHash = java.security.MessageDigest.getInstance("SHA-256")
            .digest(downloadUrl.toByteArray())
            .take(4)
            .joinToString("") { "%02x".format(it) }
        return "$sanitized-$architecture-$buildDate-$urlHash$ext"
    }

    companion object {
        /** Whether [name] is a [uniqueFilename], also with the "(1)" Android adds to a second copy. */
        fun isFileName(name: String) = FILE_NAME.containsMatchIn(name)
        private val FILE_NAME = Regex("-(aarch64|armhf|x86_64|x86)-.*-[0-9a-f]{8}( \\(\\d+\\))?\\.tar( \\(\\d+\\))?\\.[gx]z$")
    }
}

/** [failedUrls] are the feeds that gave nothing, also when others did. */
sealed class RepoResult {
    abstract val failedUrls: Set<String>
    data class Success(val assets: List<RootfsAsset>, override val failedUrls: Set<String> = emptySet()) : RepoResult()
    data class Error(val message: String, override val failedUrls: Set<String> = emptySet()) : RepoResult()
}

object RootfsRepository {

    private const val OFFICIAL_REPO_URL =
        "https://github.com/Droidspaces/Droidspaces-rootfs-builder/raw/refs/heads/main/rootfs.json"
    private const val OFFICIAL_REPO_NAME = "Droidspaces Official"
    private const val CONNECT_TIMEOUT = 10_000
    private const val READ_TIMEOUT    = 15_000

    suspend fun fetchAllAssets(context: Context): RepoResult = withContext(Dispatchers.IO) {
        val prefs = PreferencesManager.getInstance(context)
        val customRepos = prefs.getCustomRepos()

        // Fetch official + all custom repos concurrently
        val results = (listOf(OFFICIAL_REPO_NAME to OFFICIAL_REPO_URL) + customRepos)
            .map { (name, url) -> async { url to fetchSingleRepo(url, name) } }
            .awaitAll()

        val errors = results.mapNotNull { (url, result) -> (result as? RepoResult.Error)?.let { url to it.message } }.toMap()

        val arch = DeviceArch.suffix(context)
        val filtered = results.flatMap { (_, result) -> (result as? RepoResult.Success)?.assets.orEmpty() }
            .filter { it.architecture == arch }
            // Two feeds may offer the same file, and the list needs every URL once
            .distinctBy { it.downloadUrl }

        return@withContext when {
            filtered.isNotEmpty() -> RepoResult.Success(filtered, errors.keys)
            errors.isNotEmpty()    -> RepoResult.Error(errors.values.joinToString("\n"), errors.keys)
            else                   -> RepoResult.Error(context.getString(R.string.repo_error_no_assets))
        }
    }

    private fun fetchSingleRepo(url: String, repoName: String): RepoResult {
        return runCatching {
            val json = httpGet(url)
                ?: return RepoResult.Error("$repoName: network error")
            val assets = parseRootfsJson(json, repoName)
            if (assets.isEmpty()) RepoResult.Error("$repoName: no assets found")
            else RepoResult.Success(assets)
        }.getOrElse { e ->
            RepoResult.Error("$repoName: ${e.message ?: "unknown error"}")
        }
    }

    internal fun httpGet(url: String): String? {
        // Refuse cleartext: the rootfs supply chain must not be MITM-able (V13).
        if (!url.startsWith("https://", ignoreCase = true)) return null
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT
            readTimeout    = READ_TIMEOUT
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        }
        if (conn.responseCode != 200) {
            conn.disconnect()
            return null
        }
        val body = conn.inputStream.bufferedReader().readText()
        conn.disconnect()
        return body
    }

    private fun parseRootfsJson(json: String, repoName: String): List<RootfsAsset> {
        val arr = JSONArray(json)
        return buildList {
            for (i in 0 until arr.length()) {
                val obj         = arr.getJSONObject(i)
                val downloadUrl = obj.optString("download_url", "")
                add(
                    RootfsAsset(
                        name           = obj.optString("name", ""),
                        description    = obj.optString("description", ""),
                        architecture   = obj.optString("architecture", ""),
                        downloadUrl    = downloadUrl,
                        sizeBytes      = obj.optLong("size_bytes", 0L),
                        buildDate      = obj.optString("build_date", ""),
                        author         = obj.optString("author", repoName),
                        sourceRepoName = repoName
                    )
                )
            }
        }
    }
}
