package app.kailua.core.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.kailua.core.data.panel.DataStorePanelRepository
import app.kailua.core.domain.panel.PanelPlace
import app.kailua.core.domain.panel.PanelSettings
import app.kailua.core.domain.panel.PanelSize
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DataStorePanelRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `recuerda cada cambio, y el lugar por separado parada y acostada`() = runTest {
        val repository = DataStorePanelRepository(
            PreferenceDataStoreFactory.create(scope = backgroundScope) { File(folder.root, "a.preferences_pb") },
        )
        assertEquals(PanelSettings(), repository.settings.first())
        repository.setEnabled(false)
        repository.setSize(PanelSize.LARGE)
        repository.setOpacity(0.1f)
        repository.setIndicator("tws", true)
        repository.setIndicator("vmg", true)
        repository.setIndicator("tws", false)
        repository.setPlace(PanelPlace(10, 20), landscape = false)
        assertEquals(PanelSettings().landscape, repository.settings.first().landscape)
        repository.setPlace(PanelPlace(30, 40), landscape = true)
        assertEquals(
            PanelSettings(
                enabled = false,
                size = PanelSize.LARGE,
                opacity = PanelSettings.MIN_OPACITY,
                indicators = setOf("vmg"),
                portrait = PanelPlace(10, 20),
                landscape = PanelPlace(30, 40),
            ),
            repository.settings.first(),
        )
    }
}
