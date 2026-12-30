package app.kailua.core.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject

data class Settings(
    val host: String = "192.168.4.1",
    val port: Int = 10110,
    val simulator: Boolean = false,
    /** Lo que hay que sumarle al ángulo del anemómetro si quedó girado respecto de la proa. */
    val alignmentDeg: Double = 0.0,
    val night: Boolean = false,
)

class SettingsRepository @Inject constructor(private val store: DataStore<Preferences>) {

    val settings: Flow<Settings> = store.data.map { saved ->
        val default = Settings()
        Settings(
            host = saved[HOST] ?: default.host,
            port = saved[PORT] ?: default.port,
            simulator = saved[SIMULATOR] ?: default.simulator,
            alignmentDeg = saved[ALIGNMENT] ?: default.alignmentDeg,
            night = saved[NIGHT] ?: default.night,
        )
    }.distinctUntilChanged()

    suspend fun setGateway(host: String, port: Int) {
        store.edit {
            it[HOST] = host
            it[PORT] = port
        }
    }

    suspend fun setSimulator(on: Boolean) {
        store.edit { it[SIMULATOR] = on }
    }

    suspend fun setAlignment(degrees: Double) {
        store.edit { it[ALIGNMENT] = degrees }
    }

    suspend fun setNight(on: Boolean) {
        store.edit { it[NIGHT] = on }
    }

    private companion object {
        val HOST = stringPreferencesKey("host")
        val PORT = intPreferencesKey("port")
        val SIMULATOR = booleanPreferencesKey("simulator")
        val ALIGNMENT = doublePreferencesKey("alignment")
        val NIGHT = booleanPreferencesKey("night")
    }
}
