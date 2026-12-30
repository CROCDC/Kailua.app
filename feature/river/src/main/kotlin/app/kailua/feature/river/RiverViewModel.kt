package app.kailua.feature.river

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.kailua.core.domain.river.RiverRepository
import app.kailua.core.domain.river.RiverSource
import app.kailua.core.domain.river.TideOutlook
import app.kailua.core.domain.river.TideStation
import app.kailua.core.domain.river.WindReading
import app.kailua.core.domain.river.WindStation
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
 * @property wind lo último de cada aeropuerto, si es de estas horas.
 * @property windForecast de acá a un día, cada tres horas, en el lugar elegido.
 */
data class RiverScreenState(
    val tide: TideOutlook,
    val wind: Map<WindStation, WindReading>,
    val windForecast: List<WindReading>,
    val refreshing: Boolean,
    val failed: Set<RiverSource>,
)

@HiltViewModel
class RiverViewModel(
    private val river: RiverRepository,
    private val settings: SettingsRepository,
    private val clock: () -> Long,
) : ViewModel() {

    @Inject
    constructor(river: RiverRepository, settings: SettingsRepository) : this(river, settings, System::currentTimeMillis)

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
    ) { river, station, nowMs ->
        val report = river.report
        RiverScreenState(
            tide = TideOutlook.of(station, report, nowMs),
            wind = report.wind.filterValues { nowMs - it.atMs < WIND_VALID_MS },
            windForecast = report.windForecast[station].orEmpty()
                .filter { it.atMs > nowMs - HOUR_MS && it.atMs <= nowMs + DAY_MS }
                .filterIndexed { index, _ -> index % FORECAST_STEP == 0 },
            refreshing = river.refreshing,
            failed = river.failed,
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Mientras se mira la pantalla. Lo publican cada una hora, más o menos: pedirlo más seguido no trae nada nuevo. */
    suspend fun keepFresh(): Nothing {
        while (true) {
            val updatedMs = river.state.value.updatedMs
            val ageMs = if (updatedMs == null) FRESH_MS else clock() - updatedMs
            if (ageMs >= FRESH_MS) river.refresh()
            delay(if (river.state.value.failed.isEmpty()) MINUTE_MS else RETRY_MS)
        }
    }

    fun refresh() {
        viewModelScope.launch { river.refresh() }
    }

    fun choose(station: TideStation) {
        viewModelScope.launch { settings.setTideStation(station) }
    }

    private companion object {
        const val MINUTE_MS = 60_000L
        const val HOUR_MS = 60 * MINUTE_MS
        const val DAY_MS = 24 * HOUR_MS
        const val FRESH_MS = 10 * MINUTE_MS
        const val RETRY_MS = 3 * MINUTE_MS
        const val WIND_VALID_MS = 3 * HOUR_MS
        const val FORECAST_STEP = 3
    }
}
