package app.kailua.feature.river.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import app.kailua.core.domain.logs.AppLog
import app.kailua.core.domain.river.RiverRepository
import app.kailua.core.domain.river.TideOutlook
import app.kailua.core.domain.river.refreshIfOld
import app.kailua.core.domain.settings.SettingsRepository
import app.kailua.feature.river.HomeWidget
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * El widget del río en la pantalla de inicio: lo de arriba de la pantalla de Río, para verlo sin abrir la app. Muestra el
 * lugar elegido ahí, con el tema de día o de noche de la app.
 *
 * Se dibuja de nuevo por dos caminos. Android avisa cada media hora, y al agregarlo o cambiarle el tamaño ([tick]): ahí se
 * dibuja con lo guardado y, si se puede bajar algo nuevo, otra vez. Y mientras la app vive, lo que cambie en Río se ve
 * también en el widget ([start]).
 *
 * Nada de lo que falle acá puede cerrar la app, que puede estar grabando una navegación: se anota y se sigue.
 */
@Singleton
class RiverWidget internal constructor(
    private val context: Context,
    private val river: RiverRepository,
    private val settings: SettingsRepository,
    private val views: WidgetViews,
    private val log: AppLog,
    private val clock: () -> Long,
    private val scope: CoroutineScope,
    private val settleMs: Long = SETTLE_MS,
    private val downloadMs: Long = DOWNLOAD_MS,
    private val processAgeMs: () -> Long = { SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime() },
) : HomeWidget {

    @Inject
    internal constructor(
        @ApplicationContext context: Context,
        river: RiverRepository,
        settings: SettingsRepository,
        views: WidgetViews,
        log: AppLog,
    ) : this(context, river, settings, views, log, System::currentTimeMillis, CoroutineScope(SupervisorJob() + Dispatchers.Default))

    /** Null en un equipo sin pantalla de inicio con widgets. */
    private val manager: AppWidgetManager? = context.getSystemService(AppWidgetManager::class.java)
    private val provider = ComponentName(context, RiverWidgetProvider::class.java)

    private val _canAdd = MutableStateFlow(false)
    override val canAdd: StateFlow<Boolean> = _canAdd.asStateFlow()

    init {
        check()
    }

    /** Los que hay puestos. */
    private fun placed(): IntArray = manager?.getAppWidgetIds(provider) ?: IntArray(0)

    /** Mira de nuevo si hay que ofrecerlo: cuando lo agregan o lo sacan. Si el equipo no contesta, no se ofrece. */
    internal fun check() {
        var offer = false
        safely { offer = manager?.isRequestPinAppWidgetSupported == true && placed().isEmpty() }
        _canAdd.value = offer
    }

    override suspend fun add() = safely {
        river.load()
        val (content, night) = content()
        // En el cartel del equipo se ve el widget como va a quedar, con lo de ahora.
        val preview = Bundle().apply { putParcelable(AppWidgetManager.EXTRA_APPWIDGET_PREVIEW, views.build(content, night, Bundle.EMPTY)) }
        manager?.requestPinAppWidget(provider, preview, null)
    }

    /** Una vez, al arrancar la app. */
    fun start() {
        scope.launch { safely { run() } }
    }

    /** Lo que cambie en Río —lo bajado, el lugar, el tema— se ve también en el widget. Hasta que se cancele. */
    internal suspend fun run() = combine(
        river.state.map { it.report }.distinctUntilChanged(),
        settings.settings.map { it.tideStation to it.night }.distinctUntilChanged(),
    ) { _, _ -> }.conflate().collect {
        safely {
            if (placed().isNotEmpty()) {
                river.load()
                render()
            }
        }
        // Una descarga cambia lo que se sabe varias veces seguidas: se dibuja lo último, no cada paso.
        delay(settleMs)
    }

    /**
     * Lo que pide Android. Avisa al terminar, pase lo que pase: Android espera ese aviso unos segundos y, si no llega, da la
     * app por colgada.
     */
    internal fun tick(done: () -> Unit) {
        // Sin la app abierta, Android la arranca para esto. En el registro, una app que arranca sola no se entiende: se dice.
        if (processAgeMs() < JUST_STARTED_MS) log.event("Android la arrancó para dibujar el widget del río")
        scope.launch {
            try {
                safely { update() }
            } finally {
                done()
            }
        }
    }

    /** Primero lo guardado, que no necesita internet; después, lo nuevo si llega a tiempo. */
    internal suspend fun update() {
        check()
        if (placed().isEmpty()) return
        river.load()
        render()
        // Aparte, para poder dejar de esperarla: con poca señal tarda más de lo que Android espera. Si termina después, la
        // dibuja [run].
        val before = river.state.value.report
        val download = scope.launch { safely { river.refreshIfOld(clock()) } }
        withTimeoutOrNull(downloadMs) { download.join() }
        if (river.state.value.report != before) render()
    }

    private suspend fun render() {
        val (content, night) = content()
        placed().forEach { id -> manager?.updateAppWidget(id, views.build(content, night, manager.getAppWidgetOptions(id))) }
    }

    /** Lo que hay que mostrar ahora, y si va de noche. La cuenta de la marea no va en el hilo de la pantalla. */
    private suspend fun content(): Pair<WidgetContent, Boolean> = withContext(Dispatchers.Default) {
        val settings = settings.settings.first()
        val nowMs = clock()
        val report = river.state.value.report
        widgetContent(TideOutlook.of(settings.tideStation, report, nowMs), report.windNow(settings.tideStation, nowMs)) to settings.night
    }

    private inline fun safely(action: () -> Unit) {
        try {
            action()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Cualquiera: el widget es un extra, y la app puede estar grabando.
            log.error("Falló el widget del río", e)
        }
    }

    companion object {
        /** Con este dato al abrirla, la app muestra Río: así la abre el widget. */
        const val OPEN_RIVER = "abrir-rio"

        /** Lo que se deja pasar entre un dibujo y el siguiente. */
        private const val SETTLE_MS = 1_000L

        /** Lo que se espera una descarga antes de avisarle a Android que se terminó. Android espera unos diez segundos. */
        private const val DOWNLOAD_MS = 6_000L

        /** Lo que tarda, de sobra, en llegar el aviso de Android a una app que arrancó para recibirlo. */
        private const val JUST_STARTED_MS = 5_000L
    }
}
