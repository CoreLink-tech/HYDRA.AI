package com.zenlink.hydra.feature.models

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zenlink.hydra.core.database.repo.ModelRepository
import com.zenlink.hydra.core.database.repo.SettingsRepository
import com.zenlink.hydra.core.download.ModelDownloads
import com.zenlink.hydra.core.model.DownloadEvent
import com.zenlink.hydra.core.model.DownloadNetworkMode
import com.zenlink.hydra.core.model.ModelDescriptor
import com.zenlink.hydra.core.model.ModelTier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

data class ModelsUiState(
    val rows: List<ModelRow> = emptyList(),
    val installedBytes: Long = 0L,
    val networkMode: DownloadNetworkMode = DownloadNetworkMode.WIFI_ONLY,
    val notice: String? = null,
    /** Model the user tapped Download on, while the app asks which network it may use. */
    val askingNetworkFor: String? = null,
)

/** Merges repository state, live download progress and settings into the catalogue rows. */
class ModelsViewModel(
    private val catalogue: List<ModelDescriptor>,
    private val models: ModelRepository,
    private val settings: SettingsRepository,
    private val downloads: ModelDownloads,
    private val freeStorageBytes: () -> Long,
    private val recommendedTier: ModelTier?,
    private val ramMb: Int? = null,
) : ViewModel() {

    private val notice = MutableStateFlow<String?>(null)
    private val asking = MutableStateFlow<String?>(null)

    private val _state = MutableStateFlow(ModelsUiState())
    val state: StateFlow<ModelsUiState> = _state.asStateFlow()

    init {
        // Notices only. Progress comes from the snapshot map so it is correct even when this
        // view-model attached after the download started.
        viewModelScope.launch {
            downloads.events.collect { event ->
                if (event is DownloadEvent.Failed) {
                    notice.value = "Download failed: ${event.reason.name.lowercase().replace('_', ' ')}."
                }
            }
        }
        viewModelScope.launch {
            combine(models.observeAll(), settings.observe(), downloads.snapshots, notice, asking) { records, prefs, live, note, ask ->
                val byId = records.associateBy { it.modelId }
                val rows = ModelsPlanner.rows(
                    catalogue = catalogue,
                    records = byId,
                    activeModelId = prefs.activeModelId,
                    freeStorageBytes = freeStorageBytes(),
                    recommendedTier = recommendedTier,
                    live = live,
                    ramMb = ramMb,
                )
                ModelsUiState(
                    rows = rows,
                    installedBytes = ModelsPlanner.installedBytes(byId),
                    networkMode = prefs.downloadNetworkMode,
                    notice = note,
                    askingNetworkFor = ask,
                )
            }.collect { _state.value = it }
        }
    }

    /** Always asks first: a model file can be several GB, so the network is the user's call. */
    fun download(modelId: String) {
        val d = catalogue.firstOrNull { it.id == modelId } ?: return
        val row = _state.value.rows.firstOrNull { it.descriptor.id == modelId } ?: return
        if (!ModelsPlanner.canStart(row.storage)) {
            notice.value = "Not enough free storage for ${d.displayName}."
            return
        }
        notice.value = null
        asking.value = modelId
    }

    /** Starts the download on the chosen network and remembers the choice as the next default. */
    fun confirmNetworkChoice(mode: DownloadNetworkMode) {
        val modelId = asking.value ?: return
        asking.value = null
        val d = catalogue.firstOrNull { it.id == modelId } ?: return
        downloads.start(d, mode)
        viewModelScope.launch { settings.setDownloadNetworkMode(mode) }
    }

    fun dismissNetworkChoice() {
        asking.value = null
    }

    fun cancel(modelId: String) = downloads.cancel(modelId)

    fun delete(modelId: String) {
        viewModelScope.launch { downloads.delete(modelId) }
    }

    fun switchTo(modelId: String) {
        viewModelScope.launch { settings.setActiveModel(modelId) }
    }

    fun dismissNotice() {
        notice.value = null
    }
}
