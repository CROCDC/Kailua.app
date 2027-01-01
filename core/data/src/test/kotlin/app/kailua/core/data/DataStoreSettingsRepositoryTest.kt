package app.kailua.core.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.kailua.core.domain.river.TideStation
import app.kailua.core.domain.settings.Settings
import app.kailua.core.domain.trips.Mainsail
import app.kailua.core.domain.trips.Sails
import app.kailua.core.data.settings.DataStoreSettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DataStoreSettingsRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `arranca con los valores del barco y guarda cada cambio`() = runTest {
        val repository = DataStoreSettingsRepository(
            PreferenceDataStoreFactory.create(scope = backgroundScope) { File(folder.root, "a.preferences_pb") },
        )
        assertEquals(Settings("192.168.4.1", 10110, simulator = false, alignmentDeg = 0.0, night = false), repository.settings.first())
        repository.setGateway("10.0.0.2", 2000)
        repository.setTideStation(TideStation.COLONIA)
        repository.setSimulator(true)
        repository.setAlignment(-4.0)
        repository.setNight(true)
        repository.setFullBrightness(true)
        repository.setHeadsails(listOf("Génova 3", "Tormentín"))
        assertEquals(Settings("10.0.0.2", 2000, simulator = true, alignmentDeg = -4.0, night = true, fullBrightness = true, headsails = listOf("Génova 3", "Tormentín"), tideStation = TideStation.COLONIA), repository.settings.first())
        repository.setForecastKey("k7m2q9xw4t0011abcdez")
        assertEquals("k7m2q9xw4t0011abcdez", repository.settings.first().forecastKey)
        val sails = Sails(Mainsail.FULL, "Tormentín")
        repository.setUsualSails(sails)
        assertEquals(sails, repository.settings.first().usualSails)
        repository.setUsualSails(Sails(Mainsail.REEF_1))
        assertEquals(Sails(Mainsail.REEF_1), repository.settings.first().usualSails)
        repository.setUsualSails(Sails(Mainsail.FURLED_75, "Tormentín", 50))
        assertEquals(Sails(Mainsail.FURLED_75, "Tormentín", 50), repository.settings.first().usualSails)
        repository.setHeadsails(emptyList())
        assertEquals("la que ya no está a bordo no va puesta", Sails(Mainsail.FURLED_75), repository.settings.first().usualSails)
        assertEquals(emptyList<String>(), repository.settings.first().headsails)
    }
}
