package app.kailua.core.domain.panel

import kotlinx.coroutines.flow.Flow

enum class PanelSize { SMALL, MEDIUM, LARGE }

/** En píxeles, desde la esquina de arriba a la izquierda. */
data class PanelPlace(val x: Int, val y: Int)

/** El panel que flota encima de las demás apps. */
data class PanelSettings(
    val enabled: Boolean = true,
    val size: PanelSize = PanelSize.MEDIUM,
    /** 1 es opaco. */
    val opacity: Float = 1f,
    /** Los indicadores elegidos, además de los fijos. */
    val indicators: Set<String> = emptySet(),
    /** Parada y acostada, la pantalla tiene lugar libre en sitios distintos. */
    val portrait: PanelPlace = START,
    val landscape: PanelPlace = START,
) {
    companion object {
        const val MIN_OPACITY = 0.4f // más tenue no se lee sobre una carta
        private val START = PanelPlace(48, 48)
    }
}

interface PanelRepository {
    val settings: Flow<PanelSettings>

    suspend fun setEnabled(on: Boolean)
    suspend fun setSize(size: PanelSize)
    suspend fun setOpacity(opacity: Float)
    suspend fun setIndicator(id: String, shown: Boolean)
    suspend fun setPlace(place: PanelPlace, landscape: Boolean)
}
