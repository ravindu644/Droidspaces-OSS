package com.droidspaces.app.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.droidspaces.app.service.AssetDownloadState
import com.droidspaces.app.service.RootfsDownloadService
import com.droidspaces.app.util.PreferencesManager
import com.droidspaces.app.util.RepoResult
import com.droidspaces.app.util.RootfsAsset
import com.droidspaces.app.util.RootfsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed class RepoUiState {
    data object Idle    : RepoUiState()
    // carries previous assets so UI can stay expanded while refreshing
    data class  Loading(val previousAssets: List<RootfsAsset> = emptyList()) : RepoUiState()
    data class  Success(val assets: List<RootfsAsset>) : RepoUiState()
    data class  Error(val message: String) : RepoUiState()
}

class RootfsRepoViewModel(application: Application) : AndroidViewModel(application) {

    var uiState by mutableStateOf<RepoUiState>(RepoUiState.Idle)
        private set

    // per-asset download progress keyed by download URL
    var downloadStates by mutableStateOf<Map<String, AssetDownloadState>>(emptyMap())
        private set

    /** The feeds the last load got nothing from, by URL. */
    var failedFeeds by mutableStateOf<Set<String>>(emptySet())
        private set

    // Assets already sitting in Downloads, live service state overrides these
    private var found: Map<String, AssetDownloadState> = emptyMap()

    init {
        viewModelScope.launch {
            RootfsDownloadService.states.collect { downloadStates = found + it }
        }
    }

    private var loading: Job? = null

    /** Starts over if a load is running, which has read the list of feeds already. */
    fun load(): Job {
        loading?.cancel()
        val prev = when (val state = uiState) {
            is RepoUiState.Success -> state.assets
            is RepoUiState.Loading -> state.previousAssets
            else -> emptyList()
        }
        uiState = RepoUiState.Loading(prev)
        return viewModelScope.launch {
            val result = RootfsRepository.fetchAllAssets(getApplication())
            failedFeeds = result.failedUrls
            when (result) {
                is RepoResult.Success -> {
                    // Emit Success immediately so the UI renders and the
                    // loading spinner stops and cards appear without delay.
                    uiState = RepoUiState.Success(result.assets)

                    // Heavy filesystem scan runs off the main thread so the
                    // Compose frame loop stays unblocked during the lookup.
                    val ctx = getApplication<Application>()
                    found = withContext(Dispatchers.IO) {
                        result.assets.mapNotNull { asset ->
                            val uri = RootfsDownloadService.findDownloaded(ctx, asset.uniqueFilename)
                                ?.takeIf { isUriValidAndNotEmpty(ctx, it) }
                            if (uri != null) asset.downloadUrl to AssetDownloadState.Done(uri) else null
                        }.toMap()
                    }
                    // A finished download is re-derived from disk like everything else, so a
                    // tarball deleted since then reverts to Download instead of a dead Install
                    RootfsDownloadService.states.value
                        .filterValues { it is AssetDownloadState.Done }
                        .keys.forEach { RootfsDownloadService.set(it, null) }
                    downloadStates = found + RootfsDownloadService.states.value
                }
                is RepoResult.Error -> uiState = RepoUiState.Error(result.message)
            }
        }.also { loading = it }
    }

    private fun isUriValidAndNotEmpty(ctx: android.content.Context, uri: Uri): Boolean {
        return try {
            ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { fd ->
                fd.length > 0 || fd.length == android.content.res.AssetFileDescriptor.UNKNOWN_LENGTH
            } ?: false
        } catch (e: Exception) {
            false
        }
    }

    fun startDownload(asset: RootfsAsset) {
        if (downloadStates[asset.downloadUrl] is AssetDownloadState.Downloading) return
        RootfsDownloadService.start(getApplication(), asset)
    }

    fun cancelDownload(asset: RootfsAsset) = RootfsDownloadService.cancel(getApplication(), asset.downloadUrl)

    fun failDownload(asset: RootfsAsset, reason: String) =
        RootfsDownloadService.set(asset.downloadUrl, AssetDownloadState.Failed(reason))

    /** Reset a completed/failed asset so the user can retry. */
    fun resetAsset(url: String) = RootfsDownloadService.set(url, null)

    fun saveCustomRepos(toAdd: List<Pair<String, String>>, toRemove: List<String>) {
        if (toAdd.isEmpty() && toRemove.isEmpty()) return
        val prefs = PreferencesManager.getInstance(getApplication())
        toRemove.forEach(prefs::removeCustomRepo)
        toAdd.forEach { (name, url) -> prefs.addCustomRepo(name, url) }
        load()
    }

    fun getCustomRepos(): List<Pair<String, String>> =
        PreferencesManager.getInstance(getApplication()).getCustomRepos()
}
