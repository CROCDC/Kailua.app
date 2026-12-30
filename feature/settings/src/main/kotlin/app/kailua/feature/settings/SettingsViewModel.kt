package app.kailua.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.kailua.core.data.settings.Settings
import app.kailua.core.data.settings.SettingsRepository
import app.kailua.core.data.update.InstalledVersion
import app.kailua.core.data.update.UpdateChecker
import app.kailua.core.data.update.UpdateStatus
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
    private val updates: UpdateChecker,
    val installed: InstalledVersion,
) : ViewModel() {

    /** Null hasta que se leen del disco. */
    val settings: StateFlow<Settings?> =
        repository.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Null mientras se está preguntando. */
    private val _update = MutableStateFlow<UpdateStatus?>(null)
    val update: StateFlow<UpdateStatus?> = _update.asStateFlow()

    init {
        checkForUpdate()
    }

    fun checkForUpdate() {
        _update.value = null
        viewModelScope.launch { _update.value = updates.check() }
    }

    fun setGateway(host: String, port: Int) = save { setGateway(host, port) }
    fun setSimulator(on: Boolean) = save { setSimulator(on) }
    fun setAlignment(degrees: Double) = save { setAlignment(degrees) }
    fun setNight(on: Boolean) = save { setNight(on) }

    private fun save(change: suspend SettingsRepository.() -> Unit) {
        viewModelScope.launch { repository.change() }
    }
}
