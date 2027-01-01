package app.kailua.core.data.forecast

import android.content.Context
import app.kailua.core.data.WallClock
import app.kailua.core.data.river.Internet
import app.kailua.core.data.saveWhole
import app.kailua.core.domain.forecast.CrossingForecast
import app.kailua.core.domain.forecast.ForecastRepository
import app.kailua.core.domain.forecast.ForecastState
import app.kailua.core.domain.forecast.nextFirst
import app.kailua.core.domain.logs.AppLog
import app.kailua.core.domain.settings.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException
import java.io.File
import java.io.IOException
import java.time.format.DateTimeParseException
import javax.inject.Inject
import javax.inject.Singleton

/** Saves the list as it arrives, and next to it one file per screenshot. */
@Singleton
internal class SavedForecastRepository @Inject constructor(
    @ApplicationContext context: Context,
    private val server: ForecastServer,
    private val internet: Internet,
    private val settings: SettingsRepository,
    private val clock: WallClock,
    private val log: AppLog,
) : ForecastRepository {

    private val folder = File(context.filesDir, "pronosticos")
    private val list = File(folder, "lista.json")
    private val images = File(folder, "capturas")
    private val _state = MutableStateFlow(ForecastState())
    override val state: StateFlow<ForecastState> = _state.asStateFlow()

    private val busy = Mutex()
    private val loading = Mutex()
    private var loaded = false

    override suspend fun load() = loading.withLock {
        if (!loaded) withContext(Dispatchers.IO) { if (list.exists()) attempt("No se pudieron leer los pronósticos guardados") { show(list.readText()) } }
        loaded = true
    }

    override suspend fun refresh() {
        if (!busy.tryLock()) return
        try {
            load()
            val key = settings.settings.first().forecastKey ?: return
            _state.update { it.copy(refreshing = true) }
            val complete = withContext(Dispatchers.IO) { downloadList(key) && downloadImages(key) }
            _state.update { it.copy(failed = !complete, updatedMs = if (complete) clock.instant().toEpochMilli() else it.updatedMs) }
        } finally {
            _state.update { it.copy(refreshing = false) }
            busy.unlock()
        }
    }

    private suspend fun downloadList(key: String): Boolean = attempt("No se pudieron bajar los pronósticos") {
        val text = internet.read(server.list(key))
        // Empty is also what a mistyped key gets: what is already saved stays.
        if (forecasts(text, ::savedImage).isNotEmpty()) {
            list.saveWhole(text.encodeToByteArray())
            show(text)
            deleteUnused()
        }
    }

    /** The next crossing first, in case the signal does not last. If nothing of one arrives, the others would not either. */
    private suspend fun downloadImages(key: String): Boolean {
        for (forecast in _state.value.forecasts.nextFirst(clock.instant().toEpochMilli())) {
            val missing = forecast.images.filter { it.file == null }
            val arrived = coroutineScope { missing.map { async { downloadImage(key, forecast, it.id) } }.awaitAll() }
            if (missing.isNotEmpty() && arrived.none { it }) return false
        }
        return _state.value.forecasts.all { it.missingImages == 0 }
    }

    private suspend fun downloadImage(key: String, forecast: CrossingForecast, id: String): Boolean = attempt("No se pudo bajar una captura del ${forecast.day}") {
        val file = imageFile(id)
        file.saveWhole(image(internet.read(server.image(key, forecast.id, id)), id))
        _state.update { state ->
            state.copy(forecasts = state.forecasts.map { it.copy(images = it.images.map { image -> if (image.id == id) image.copy(file = file) else image }) })
        }
    }

    private fun show(text: String) = forecasts(text, ::savedImage).let { read -> _state.update { it.copy(forecasts = read) } }

    private fun imageFile(id: String) = File(images, "$id.jpg")

    private fun savedImage(id: String): File? = imageFile(id).takeIf(File::exists)

    private fun deleteUnused() {
        val used = _state.value.forecasts.flatMap { it.images }.map { imageFile(it.id) }.toSet()
        images.listFiles().orEmpty().filterNot { it in used }.forEach(File::delete)
    }

    private inline fun attempt(failure: String, action: () -> Unit): Boolean {
        val cause = try {
            action()
            return true
        } catch (e: IOException) {
            e
        } catch (e: JSONException) {
            e
        } catch (e: DateTimeParseException) {
            e
        } catch (e: IllegalArgumentException) {
            e // Base64
        }
        log.event("$failure: $cause")
        return false
    }
}
