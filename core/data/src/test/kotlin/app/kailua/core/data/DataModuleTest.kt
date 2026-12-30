package app.kailua.core.data

import android.app.Application
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import app.kailua.core.data.settings.DataStoreSettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Duration
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class DataModuleTest {

    @Test
    fun `los relojes son los del equipo`() {
        SystemClock.setCurrentTimeMillis(SystemClock.uptimeMillis() + 5_000)
        assertEquals(SystemClock.elapsedRealtime(), DataModule.monotonicClock().nowMs())
        val drift = Duration.between(DataModule.wallClock().instant(), Instant.now()).abs()
        assertTrue(drift < Duration.ofMinutes(1))
    }

    @Test
    fun `los ajustes se guardan en el equipo`() = runBlocking {
        val repository = DataStoreSettingsRepository(DataModule.preferences(ApplicationProvider.getApplicationContext<Application>()))
        repository.setNight(true)
        assertTrue(repository.settings.first().night)
        assertTrue(DataModule.appScope().isActive)
    }
}
