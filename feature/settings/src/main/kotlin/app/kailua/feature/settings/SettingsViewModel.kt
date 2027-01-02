package app.kailua.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.kailua.core.domain.settings.Settings
import app.kailua.core.domain.settings.SettingsRepository
import app.kailua.core.domain.trips.Sails
import app.kailua.core.domain.update.InstalledVersion
import app.kailua.core.domain.update.CheckForUpdate
import app.kailua.core.domain.update.Release
import app.kailua.core.domain.update.UpdateProgress
import app.kailua.core.domain.update.UpdateStatus
import app.kailua.core.domain.update.Updater
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repository: SettingsRepository,
    private val findUpdate: CheckForUpdate,
    val installed: InstalledVersion,
    private val updater: Updater,
) : ViewModel() {

    /** Null hasta que se leen del disco. */
    val settings: StateFlow<Settings?> =
        repository.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Null mientras se está preguntando. */
    private val _update = MutableStateFlow<UpdateStatus?>(null)
    val update: StateFlow<UpdateStatus?> = _update.asStateFlow()

    val progress: StateFlow<UpdateProgress> = updater.progress

    init {
        checkForUpdate()
    }

    fun checkForUpdate() {
        _update.value = null
        viewModelScope.launch {
            val found = findUpdate()
            if (found is UpdateStatus.Available) updater.download(found.release)
            _update.value = found
        }
    }

    fun install(release: Release) = updater.install(release)

    fun setGateway(host: String, port: Int) = save { setGateway(host, port) }
    fun setSimulator(on: Boolean) = save { setSimulator(on) }
    fun setAlignment(degrees: Double) = save { setAlignment(degrees) }
    fun setNight(on: Boolean) = save { setNight(on) }
    fun setFullBrightness(on: Boolean) = save { setFullBrightness(on) }
    fun setHeadsails(names: List<String>) = save { setHeadsails(names) }
    fun setUsualSails(sails: Sails) = save { setUsualSails(sails) }

    private fun save(change: suspend SettingsRepository.() -> Unit) {
        viewModelScope.launch { repository.change() }
    }
}
