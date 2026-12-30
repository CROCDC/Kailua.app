package app.kailua.core.data.panel

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import app.kailua.core.domain.panel.PanelPlace
import app.kailua.core.domain.panel.PanelRepository
import app.kailua.core.domain.panel.PanelSettings
import app.kailua.core.domain.panel.PanelSize
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject

internal class DataStorePanelRepository @Inject constructor(
    private val store: DataStore<Preferences>,
) : PanelRepository {

    override val settings: Flow<PanelSettings> = store.data.map { saved ->
        val default = PanelSettings()
        PanelSettings(
            enabled = saved[ENABLED] ?: default.enabled,
            size = PanelSize.entries.find { it.name == saved[SIZE] } ?: default.size,
            opacity = saved[OPACITY] ?: default.opacity,
            indicators = saved[INDICATORS] ?: default.indicators,
            portrait = PORTRAIT.read(saved) ?: default.portrait,
            landscape = LANDSCAPE.read(saved) ?: default.landscape,
        )
    }.distinctUntilChanged()

    override suspend fun setEnabled(on: Boolean) {
        store.edit { it[ENABLED] = on }
    }

    override suspend fun setSize(size: PanelSize) {
        store.edit { it[SIZE] = size.name }
    }

    override suspend fun setOpacity(opacity: Float) {
        store.edit { it[OPACITY] = opacity.coerceIn(PanelSettings.MIN_OPACITY, 1f) }
    }

    override suspend fun setIndicator(id: String, shown: Boolean) {
        store.edit {
            val current = it[INDICATORS].orEmpty()
            it[INDICATORS] = if (shown) current + id else current - id
        }
    }

    override suspend fun setPlace(place: PanelPlace, landscape: Boolean) {
        val keys = if (landscape) LANDSCAPE else PORTRAIT
        store.edit {
            it[keys.x] = place.x
            it[keys.y] = place.y
        }
    }

    private class PlaceKeys(name: String) {
        val x = intPreferencesKey("panel_${name}_x")
        val y = intPreferencesKey("panel_${name}_y")

        fun read(saved: Preferences): PanelPlace? = PanelPlace(saved[x] ?: return null, saved[y] ?: return null)
    }

    private companion object {
        val ENABLED = booleanPreferencesKey("panel_enabled")
        val SIZE = stringPreferencesKey("panel_size")
        val OPACITY = floatPreferencesKey("panel_opacity")
        val INDICATORS = stringSetPreferencesKey("panel_indicators")
        val PORTRAIT = PlaceKeys("portrait")
        val LANDSCAPE = PlaceKeys("landscape")
    }
}
