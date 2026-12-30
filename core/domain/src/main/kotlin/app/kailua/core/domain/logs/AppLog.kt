package app.kailua.core.domain.logs

import kotlinx.coroutines.flow.StateFlow

/**
 * Lo que le pasa a la app, para entender una falla después. No es lo que llega de los
 * instrumentos: eso va aparte. Anotar nunca falla.
 */
interface AppLog {
    fun event(text: String)
    fun error(text: String, cause: Throwable)
}

/** Lo anotado en [AppLog]. */
interface AppLogRepository : LogFiles {
    /** Cambia con cada anotación. */
    val changes: StateFlow<Int>

    /** Los últimos renglones, el más nuevo al final. */
    fun tail(): List<String>
}
