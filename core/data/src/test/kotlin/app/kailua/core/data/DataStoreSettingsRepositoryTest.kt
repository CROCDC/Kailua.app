package app.kailua.core.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.kailua.core.domain.settings.Settings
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
        repository.setSimulator(true)
        repository.setAlignment(-4.0)
        repository.setNight(true)
        repository.setFullBrightness(true)
        repository.setHeadsails(listOf("Génova 3", "Tormentín"))
        assertEquals(Settings("10.0.0.2", 2000, simulator = true, alignmentDeg = -4.0, night = true, fullBrightness = true, headsails = listOf("Génova 3", "Tormentín")), repository.settings.first())
        repository.setHeadsails(emptyList())
        assertEquals(emptyList<String>(), repository.settings.first().headsails)
    }
}
