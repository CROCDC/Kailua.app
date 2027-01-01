package app.kailua.core.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import app.kailua.core.domain.river.TideStation
import app.kailua.core.domain.settings.Settings
import app.kailua.core.domain.settings.SettingsRepository
import app.kailua.core.domain.trips.Mainsail
import app.kailua.core.domain.trips.Sails
import app.kailua.core.domain.trips.WHOLE_SAIL
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject

internal class DataStoreSettingsRepository @Inject constructor(
    private val store: DataStore<Preferences>,
) : SettingsRepository {

    override val settings: Flow<Settings> = store.data.map { saved ->
        val default = Settings()
        val headsails = saved[HEADSAILS]?.lines()?.filter(String::isNotEmpty) ?: default.headsails
        val usualHeadsail = saved[USUAL_HEADSAIL]?.takeIf { it in headsails } // si ya no está a bordo, ninguna
        Settings(
            host = saved[HOST] ?: default.host,
            port = saved[PORT] ?: default.port,
            simulator = saved[SIMULATOR] ?: default.simulator,
            alignmentDeg = saved[ALIGNMENT] ?: default.alignmentDeg,
            night = saved[NIGHT] ?: default.night,
            fullBrightness = saved[FULL_BRIGHTNESS] ?: default.fullBrightness,
            headsails = headsails,
            usualSails = Sails(
                mainsail = saved[USUAL_MAINSAIL]?.let(Mainsail::valueOf) ?: default.usualSails.mainsail,
                headsail = usualHeadsail,
                headsailPercent = saved[USUAL_HEADSAIL_PERCENT]?.takeIf { usualHeadsail != null } ?: WHOLE_SAIL,
            ),
            tideStation = saved[TIDE_STATION]?.let(TideStation::valueOf) ?: default.tideStation,
            forecastKey = saved[FORECAST_KEY],
        )
    }.distinctUntilChanged()

    override suspend fun setGateway(host: String, port: Int) {
        store.edit {
            it[HOST] = host
            it[PORT] = port
        }
    }

    override suspend fun setSimulator(on: Boolean) {
        store.edit { it[SIMULATOR] = on }
    }

    override suspend fun setAlignment(degrees: Double) {
        store.edit { it[ALIGNMENT] = degrees }
    }

    override suspend fun setNight(on: Boolean) {
        store.edit { it[NIGHT] = on }
    }

    override suspend fun setFullBrightness(on: Boolean) {
        store.edit { it[FULL_BRIGHTNESS] = on }
    }

    override suspend fun setHeadsails(names: List<String>) {
        store.edit { it[HEADSAILS] = names.joinToString("\n") }
    }

    override suspend fun setUsualSails(sails: Sails) {
        store.edit {
            it[USUAL_MAINSAIL] = sails.mainsail.name
            it[USUAL_HEADSAIL] = sails.headsail.orEmpty()
            it[USUAL_HEADSAIL_PERCENT] = sails.headsailPercent
        }
    }

    override suspend fun setTideStation(station: TideStation) {
        store.edit { it[TIDE_STATION] = station.name }
    }

    override suspend fun setForecastKey(key: String) {
        store.edit { it[FORECAST_KEY] = key }
    }

    private companion object {
        val HOST = stringPreferencesKey("host")
        val PORT = intPreferencesKey("port")
        val SIMULATOR = booleanPreferencesKey("simulator")
        val ALIGNMENT = doublePreferencesKey("alignment")
        val NIGHT = booleanPreferencesKey("night")
        val FULL_BRIGHTNESS = booleanPreferencesKey("full_brightness")
        val HEADSAILS = stringPreferencesKey("headsails")
        val USUAL_MAINSAIL = stringPreferencesKey("usual_mainsail")
        val USUAL_HEADSAIL = stringPreferencesKey("usual_headsail")
        val USUAL_HEADSAIL_PERCENT = intPreferencesKey("usual_headsail_percent")
        val TIDE_STATION = stringPreferencesKey("tide_station")
        val FORECAST_KEY = stringPreferencesKey("forecast_key")
    }
}
