package app.kailua.core.data.river

import android.content.Context
import android.util.AtomicFile
import app.kailua.core.data.WallClock
import app.kailua.core.domain.logs.AppLog
import app.kailua.core.domain.river.RiverRepository
import app.kailua.core.domain.river.RiverState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

/** Guarda lo que llega tal cual, y lo lee igual venga de internet o del disco. */
@Singleton
internal class SavedRiverRepository @Inject constructor(
    @ApplicationContext context: Context,
    private val internet: Internet,
    private val clock: WallClock,
    private val log: AppLog,
) : RiverRepository {

    private val folder = File(context.filesDir, "rio")
    private val _state = MutableStateFlow(RiverState())
    override val state: StateFlow<RiverState> = _state.asStateFlow()

    private val busy = Mutex()
    private val loading = Mutex()
    private var loaded = false

    override suspend fun load() = loading.withLock {
        if (!loaded) withContext(Dispatchers.IO) { loadSaved() }
        loaded = true
    }

    override suspend fun refresh() {
        if (!busy.tryLock()) return
        try {
            load()
            withContext(Dispatchers.IO) {
                _state.update { it.copy(refreshing = true) }
                val failed = coroutineScope { RIVER_FEEDS.map { feed -> async { feed.source.takeUnless { download(feed) } } }.awaitAll() }
                val updatedMs = clock.instant().toEpochMilli().takeIf { failed.all { it == null } }
                _state.update { it.copy(failed = failed.filterNotNull().toSet(), updatedMs = updatedMs ?: it.updatedMs) }
            }
        } finally {
            _state.update { it.copy(refreshing = false) }
            busy.unlock()
        }
    }

    private suspend fun download(feed: RiverFeed): Boolean = attempt("No se pudo bajar ${feed.source.label}") {
        val text = internet.read(feed.address(clock.instant()))
        add(feed, text)
        save(feed, text)
    }

    private fun loadSaved() = RIVER_FEEDS.forEach { feed ->
        val file = File(folder, feed.file)
        if (file.exists()) attempt("No se pudo leer ${feed.file}") { add(feed, AtomicFile(file).readFully().decodeToString()) }
    }

    /** Si no es lo esperado falla, y lo anterior queda como estaba. */
    private fun add(feed: RiverFeed, text: String) = _state.update { it.copy(report = feed.addTo(it.report, text)) }

    private fun save(feed: RiverFeed, text: String) {
        folder.mkdirs()
        val file = AtomicFile(File(folder, feed.file))
        val out = file.startWrite()
        try {
            out.write(text.encodeToByteArray())
            file.finishWrite(out)
        } catch (e: IOException) {
            file.failWrite(out)
            throw e
        }
    }

    /** Sin señal, que a bordo es lo normal, o con una respuesta que no es la esperada. */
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
        }
        log.event("$failure: $cause")
        return false
    }
}
