package app.kailua.core.domain.settings

import app.kailua.core.domain.river.TideStation
import app.kailua.core.domain.trips.Sails
import kotlinx.coroutines.flow.Flow

data class Settings(
    val host: String = "192.168.4.1",
    val port: Int = 10110,
    val simulator: Boolean = false,
    /** Lo que hay que sumarle al ángulo del anemómetro si quedó girado respecto de la proa. */
    val alignmentDeg: Double = 0.0,
    val night: Boolean = false,
    /** De día, la pantalla al máximo sin importar el brillo del equipo. */
    val fullBrightness: Boolean = false,
    /** Las velas de proa de a bordo, para marcar cuál va. */
    val headsails: List<String> = listOf("Génova 1", "Génova 2", "Spinnaker"),
    /** Las que van puestas siempre: con ellas empieza cada salida, y ahí se cambian. */
    val usualSails: Sails = Sails(),
    /** El lugar del que se mira la marea. */
    val tideStation: TideStation = TideStation.SAN_FERNANDO,
    /** A cuánto se piensa navegar una derrota, hasta que se sepa a cuánto se va. */
    val routeKnots: Double = 5.0,
) {
    val forceBrightness: Boolean get() = fullBrightness && !night
}

interface SettingsRepository {
    val settings: Flow<Settings>

    suspend fun setGateway(host: String, port: Int)
    suspend fun setSimulator(on: Boolean)
    suspend fun setAlignment(degrees: Double)
    suspend fun setNight(on: Boolean)
    suspend fun setFullBrightness(on: Boolean)
    suspend fun setHeadsails(names: List<String>)
    suspend fun setUsualSails(sails: Sails)
    suspend fun setTideStation(station: TideStation)
    suspend fun setRouteKnots(knots: Double)
}
