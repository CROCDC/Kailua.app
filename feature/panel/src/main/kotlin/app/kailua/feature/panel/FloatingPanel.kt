package app.kailua.feature.panel

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kailua.core.domain.BoatSource
import app.kailua.core.domain.logs.AppLog
import app.kailua.core.domain.panel.PanelRepository
import app.kailua.core.domain.panel.PanelSettings
import app.kailua.core.domain.settings.Settings
import app.kailua.core.domain.settings.SettingsRepository
import app.kailua.core.ui.Indicator
import app.kailua.core.ui.KailuaTheme
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Muestra el panel mientras Kailua no está a la vista. Se usa desde el hilo principal. */
class FloatingPanel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val boat: BoatSource,
    private val settings: SettingsRepository,
    private val panel: PanelRepository,
    private val permission: PanelPermission,
    private val indicators: Set<@JvmSuppressWildcards Indicator>,
    private val log: AppLog,
) {
    /** Con la cruz. Dura hasta la próxima vez que se sale de Kailua. */
    private val closed = MutableStateFlow(false)

    /** Hasta que se cancele. */
    suspend fun run(appVisible: Flow<Boolean>) =
        combine(panel.settings.map { it.enabled }, appVisible.wantsPanel()) { enabled, wanted -> enabled && wanted }
            .distinctUntilChanged()
            .collectLatest { wanted ->
                when {
                    !wanted -> Unit
                    permission.granted -> coroutineScope { show() }
                    else -> log.event("El panel no se muestra: falta el permiso")
                }
            }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun Flow<Boolean>.wantsPanel(): Flow<Boolean> = distinctUntilChanged().flatMapLatest { visible ->
        closed.value = false
        if (visible) flowOf(false) else closed.map { !it }
    }

    private fun close() {
        log.event("Panel cerrado con la cruz")
        closed.value = true
    }

    private suspend fun CoroutineScope.show() {
        val panelSettings = panel.settings.stateIn(this)
        val appSettings = settings.settings.stateIn(this)
        val window = window(panelSettings, appSettings)
        window.show()
        try {
            combine(panelSettings, appSettings) { panel, app -> panel.opacity to app.forceBrightness }
                .distinctUntilChanged()
                .collect { (opacity, fullBrightness) -> window.setLook(opacity, fullBrightness) }
        } finally {
            window.hide()
        }
    }

    private fun CoroutineScope.window(panelSettings: StateFlow<PanelSettings>, appSettings: StateFlow<Settings>) = PanelWindow(
        context = context,
        placeFor = { landscape -> panelSettings.value.run { if (landscape) this.landscape else portrait } },
        onMoved = { place, landscape -> launch { panel.setPlace(place, landscape) } },
    ) {
        val session by boat.session.collectAsStateWithLifecycle()
        val look by panelSettings.collectAsStateWithLifecycle()
        val app by appSettings.collectAsStateWithLifecycle()
        KailuaTheme(app.night) {
            Panel(session, look.size, indicators.chosen(look.indicators), onOpenApp = ::openApp, onClose = ::close)
        }
    }

    private fun openApp() {
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

internal fun Set<Indicator>.chosen(ids: Set<String>): List<Indicator> = filter { it.id in ids }.sortedBy { it.name }
