package app.kailua.core.ui

import app.kailua.core.domain.BoatSession
import app.kailua.core.domain.LinkStatus
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import app.kailua.core.domain.AnemometerStatus
import app.kailua.core.domain.DataSource

/** Cómo está un equipo: elige el color. */
enum class Level { GOOD, PARTIAL, BAD, UNKNOWN }

data class AnemometerText(val level: Level, val title: String, val hint: String)

/** Conectado al barco y sin guardar: el equipo se quedó sin lugar. */
val BoatSession.failsToRecord: Boolean
    get() = link == LinkStatus.CONNECTED && source == DataSource.LIVE && !isRecording

/** El estado del anemómetro ahora mismo, explicado. */
fun BoatSession.anemometerText(): AnemometerText = diagnostics.anemometer.status(connectedMs, nowMs).text()

@Composable
fun Level.color(): Color = when (this) {
    Level.GOOD -> MaterialTheme.colorScheme.good
    Level.PARTIAL -> MaterialTheme.colorScheme.warning
    Level.BAD -> MaterialTheme.colorScheme.error
    Level.UNKNOWN -> MaterialTheme.colorScheme.onSurface
}

fun BoatSession.linkTitle(): String = when (link) {
    LinkStatus.DISCONNECTED -> "Desconectado"
    LinkStatus.WAITING_WIFI -> "Esperando la WiFi"
    LinkStatus.CONNECTING -> "Conectando…"
    LinkStatus.CONNECTED -> if (source == DataSource.LIVE) "Conectado al gateway" else "Sin conexión al barco"
    LinkStatus.RETRYING -> "Reintentando"
}

fun BoatSession.linkHint(): String? = when {
    link == LinkStatus.WAITING_WIFI -> "Conectá el equipo a la WiFi del KC-2W."
    link == LinkStatus.RETRYING || link == LinkStatus.CONNECTING -> lastDrop?.let { "Último corte: ${it.label}." }
    failsToRecord -> "No se está grabando: ¿queda lugar en el equipo?"
    isRecording -> "Grabando todo, segundo a segundo."
    else -> null
}

fun AnemometerStatus.text(): AnemometerText = when (this) {
    AnemometerStatus.NO_LINK -> AnemometerText(Level.UNKNOWN, "Sin conexión", "Hace falta estar conectado al gateway.")
    AnemometerStatus.WAITING -> AnemometerText(Level.UNKNOWN, "Escuchando…", "Unos segundos.")
    AnemometerStatus.NO_DATA ->
        AnemometerText(Level.BAD, "No llega nada", "Conectado, pero sin datos de ningún equipo. ¿Están encendidos?")
    AnemometerStatus.NO_SIGNAL ->
        AnemometerText(Level.BAD, "Sin viento", "Revisá la red (KC2W) o el anemómetro: llegan los otros equipos y éste no.")
    AnemometerStatus.AIR_ONLY ->
        AnemometerText(Level.BAD, "Falta el viento", "El anemómetro manda temperatura o humedad, pero no viento.")
    AnemometerStatus.INVALID ->
        AnemometerText(Level.BAD, "Dato no válido", "El anemómetro manda viento, pero avisa que no sirve.")
    AnemometerStatus.CALM ->
        AnemometerText(Level.PARTIAL, "Conectado, marca 0", "Con algo de viento se confirma que mide.")
    AnemometerStatus.STEADY ->
        AnemometerText(Level.PARTIAL, "Mide la velocidad", "Falta ver que cambie la dirección.")
    AnemometerStatus.WORKING -> AnemometerText(Level.GOOD, "Funciona", "Midió velocidad y cambios de dirección.")
}
