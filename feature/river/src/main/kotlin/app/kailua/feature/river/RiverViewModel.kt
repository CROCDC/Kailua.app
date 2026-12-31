package app.kailua.feature.river

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.kailua.core.domain.river.RiverRepository
import app.kailua.core.domain.river.RiverSource
import app.kailua.core.domain.river.TideOutlook
import app.kailua.core.domain.river.TideStation
import app.kailua.core.domain.river.WindReading
import app.kailua.core.domain.river.refreshIfOld
import app.kailua.core.domain.settings.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Un lugar: su agua y su viento.
 *
 * @property wind lo último del aeropuerto más cercano, si es de estas horas.
 * @property windForecast lo que viene, cada tres horas.
 * @property canAddWidget si hay que ofrecer el widget para la pantalla de inicio.
 */
data class RiverScreenState(
    val tide: TideOutlook,
    val wind: WindReading?,
    val windForecast: List<WindReading>,
    val refreshing: Boolean,
    val failed: Set<RiverSource>,
    val canAddWidget: Boolean,
)

@HiltViewModel
class RiverViewModel(
    private val river: RiverRepository,
    private val settings: SettingsRepository,
    private val widget: HomeWidget,
    private val clock: () -> Long,
) : ViewModel() {

    @Inject
    constructor(river: RiverRepository, settings: SettingsRepository, widget: HomeWidget) : this(river, settings, widget, System::currentTimeMillis)

    private val minutes = flow {
        while (true) {
            emit(clock())
            delay(MINUTE_MS)
        }
    }

    /** Null hasta la primera cuenta. */
    val state: StateFlow<RiverScreenState?> = combine(
        river.state,
        settings.settings.map { it.tideStation }.distinctUntilChanged(),
        minutes,
        widget.canAdd,
    ) { river, station, nowMs, canAddWidget ->
        val report = river.report
        RiverScreenState(
            tide = TideOutlook.of(station, report, nowMs),
            wind = report.windNow(station, nowMs),
            windForecast = report.windForecast[station].orEmpty()
                .filter { it.atMs > nowMs }
                .filterIndexed { index, _ -> index % FORECAST_STEP == 0 }
                .take(FORECAST_COUNT),
            refreshing = river.refreshing,
            failed = river.failed,
            canAddWidget = canAddWidget,
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Mientras se mira la pantalla. */
    suspend fun keepFresh(): Nothing {
        while (true) {
            river.refreshIfOld(clock())
            delay(if (river.state.value.failed.isEmpty()) MINUTE_MS else RETRY_MS)
        }
    }

    fun refresh() {
        viewModelScope.launch { river.refresh() }
    }

    fun choose(station: TideStation) {
        viewModelScope.launch { settings.setTideStation(station) }
    }

    fun addWidget() {
        viewModelScope.launch { widget.add() }
    }

    private companion object {
        const val MINUTE_MS = 60_000L
        const val RETRY_MS = 3 * MINUTE_MS
        const val FORECAST_STEP = 3
        const val FORECAST_COUNT = 6
    }
}
