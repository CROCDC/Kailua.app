package app.kailua.core.domain.routes

import kotlinx.coroutines.flow.Flow

/** Por qué un archivo no sirvió. */
enum class ImportProblem {
    /** No se pudo abrir, o no es un GPX. */
    UNREADABLE,

    /** Es un GPX, pero solo con puntos sueltos: no dice en qué orden van. */
    NO_ROUTE,

    /** Un punto sin una posición válida. Saltearlo cambiaría la derrota, así que no se carga nada. */
    BAD_POINT,
}

sealed interface ImportResult {
    /** @property known las que ya estaban, iguales. */
    data class Loaded(val added: List<Route>, val known: List<Route> = emptyList()) : ImportResult
    data class Failed(val problem: ImportProblem) : ImportResult
}

/** Las derrotas guardadas. Se sigue a lo sumo una, y dura lo que dura la salida. */
interface RouteRepository {
    /** De la última que se cargó a la primera. */
    val routes: Flow<List<Route>>

    /** La de la salida en curso, o null. */
    val following: Flow<Route?>

    /** @param uri el GPX, tal como lo da Android. */
    suspend fun import(uri: String): ImportResult

    /** No hace nada si no hay una salida en curso: ver [StartRoute]. */
    suspend fun follow(routeId: Long)

    /** La salida sigue. */
    suspend fun stopFollowing()

    /** Las salidas que se hicieron con ella quedan. */
    suspend fun delete(routeId: Long)
}
