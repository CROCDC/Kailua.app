package app.kailua.feature.panel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.BoatSource
import app.kailua.core.domain.panel.PanelRepository
import app.kailua.core.domain.panel.PanelSettings
import app.kailua.core.domain.panel.PanelSize
import app.kailua.core.ui.Indicator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PanelViewModel @Inject constructor(
    private val repository: PanelRepository,
    private val permission: PanelPermission,
    indicators: Set<@JvmSuppressWildcards Indicator>,
    boat: BoatSource,
) : ViewModel() {

    /** Para mostrar cómo queda el panel, con los datos de ahora. */
    val session: StateFlow<BoatSession> = boat.session

    val indicators: List<Indicator> = indicators.sortedBy { it.name }

    /** Null hasta que se leen del disco. */
    val settings: StateFlow<PanelSettings?> =
        repository.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _granted = MutableStateFlow(permission.granted)
    val granted: StateFlow<Boolean> = _granted.asStateFlow()

    /** Android no avisa cuando lo dan: se mira al volver a la app. */
    fun checkPermission() {
        _granted.value = permission.granted
    }

    fun askPermission() = permission.ask()

    fun setEnabled(on: Boolean) = save { setEnabled(on) }
    fun setSize(size: PanelSize) = save { setSize(size) }
    fun setOpacity(opacity: Float) = save { setOpacity(opacity) }
    fun setIndicator(id: String, shown: Boolean) = save { setIndicator(id, shown) }

    private fun save(change: suspend PanelRepository.() -> Unit) {
        viewModelScope.launch { repository.change() }
    }
}
