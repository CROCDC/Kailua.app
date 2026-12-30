package app.kailua.core.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import app.kailua.core.domain.settings.Settings
import app.kailua.core.domain.settings.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject

internal class DataStoreSettingsRepository @Inject constructor(
    private val store: DataStore<Preferences>,
) : SettingsRepository {

    override val settings: Flow<Settings> = store.data.map { saved ->
        val default = Settings()
        Settings(
            host = saved[HOST] ?: default.host,
            port = saved[PORT] ?: default.port,
            simulator = saved[SIMULATOR] ?: default.simulator,
            alignmentDeg = saved[ALIGNMENT] ?: default.alignmentDeg,
            night = saved[NIGHT] ?: default.night,
            fullBrightness = saved[FULL_BRIGHTNESS] ?: default.fullBrightness,
            headsails = saved[HEADSAILS]?.lines()?.filter(String::isNotEmpty) ?: default.headsails,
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

    private companion object {
        val HOST = stringPreferencesKey("host")
        val PORT = intPreferencesKey("port")
        val SIMULATOR = booleanPreferencesKey("simulator")
        val ALIGNMENT = doublePreferencesKey("alignment")
        val NIGHT = booleanPreferencesKey("night")
        val FULL_BRIGHTNESS = booleanPreferencesKey("full_brightness")
        val HEADSAILS = stringPreferencesKey("headsails")
    }
}
