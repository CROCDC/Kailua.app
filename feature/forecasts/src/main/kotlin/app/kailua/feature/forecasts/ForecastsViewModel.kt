package app.kailua.feature.forecasts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.kailua.core.domain.forecast.CrossingForecast
import app.kailua.core.domain.forecast.ForecastKey
import app.kailua.core.domain.forecast.ForecastRepository
import app.kailua.core.domain.forecast.nextFirst
import app.kailua.core.domain.forecast.refreshIfOld
import app.kailua.core.domain.settings.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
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
 * @property shown the one that is read whole: the next crossing, unless another was chosen.
 * @property others the rest, to choose from.
 */
data class ForecastsScreenState(
    val hasKey: Boolean,
    val shown: CrossingForecast?,
    val others: List<CrossingForecast>,
    val refreshing: Boolean,
    val failed: Boolean,
    val nowMs: Long,
)

@HiltViewModel
class ForecastsViewModel(
    private val forecasts: ForecastRepository,
    private val settings: SettingsRepository,
    private val clock: () -> Long,
) : ViewModel() {

    @Inject
    constructor(forecasts: ForecastRepository, settings: SettingsRepository) : this(forecasts, settings, System::currentTimeMillis)

    private val chosen = MutableStateFlow<String?>(null)

    private val minutes = flow {
        while (true) {
            emit(clock())
            delay(MINUTE_MS)
        }
    }

    /** Null until the settings are read. */
    val state: StateFlow<ForecastsScreenState?> = combine(
        forecasts.state,
        settings.settings.map { it.forecastKey != null }.distinctUntilChanged(),
        chosen,
        minutes,
    ) { saved, hasKey, chosen, nowMs ->
        val all = saved.forecasts.nextFirst(nowMs)
        val shown = all.find { it.id == chosen } ?: all.firstOrNull()
        ForecastsScreenState(hasKey, shown, all.filterNot { it == shown }, saved.refreshing, saved.failed, nowMs)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** With the app in view, whatever the section: the forecast has to be on the phone before casting off. */
    suspend fun keepFresh(): Nothing {
        forecasts.load()
        while (true) {
            forecasts.refreshIfOld(clock())
            delay(if (forecasts.state.value.failed) RETRY_MS else MINUTE_MS)
        }
    }

    fun choose(id: String) {
        chosen.value = id
    }

    fun refresh() {
        viewModelScope.launch { forecasts.refresh() }
    }

    /** @return false if it cannot be a key. */
    fun setKey(typed: String): Boolean {
        val key = ForecastKey.parse(typed) ?: return false
        viewModelScope.launch {
            settings.setForecastKey(key)
            forecasts.refresh()
        }
        return true
    }

    private companion object {
        const val MINUTE_MS = 60_000L
        const val RETRY_MS = 3 * MINUTE_MS
    }
}
