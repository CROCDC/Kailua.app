package app.kailua.core.data.source

/** Lo que cuenta una fuente de datos, sea el gateway, una reproducción o el simulador. */
sealed interface SourceEvent {
    data object WaitingForWifi : SourceEvent
    data object Connecting : SourceEvent
    data object Connected : SourceEvent
    data class Line(val text: String) : SourceEvent
    data class Closed(val cause: CloseCause, val retryInMs: Long) : SourceEvent
}

/** Por qué se cortó la conexión. */
enum class CloseCause(val label: String) {
    REFUSED("conexión rechazada"),
    UNREACHABLE("sin ruta al gateway"),
    CONNECT_TIMEOUT("el gateway no contesta"),
    SILENT("conectado pero sin datos"),
    CLOSED_BY_GATEWAY("la cerró el gateway"),
    BROKEN("conexión cortada"),
}
