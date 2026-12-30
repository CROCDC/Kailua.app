package app.kailua.core.domain

import app.kailua.core.domain.logs.LogFile
import app.kailua.core.domain.logs.ReplayLog
import app.kailua.core.domain.update.CheckForUpdate
import app.kailua.core.domain.update.InstalledVersion
import app.kailua.core.domain.update.Release
import app.kailua.core.domain.update.UpdateStatus
import app.kailua.core.testing.FakeBoatRepository
import app.kailua.core.testing.FakeConnection
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class UseCasesTest {

    private suspend fun check(installed: Int, latest: Release?) =
        CheckForUpdate(InstalledVersion("0.1", installed, "abc1234", "https://pagina")) { latest }()

    @Test
    fun `solo ofrece un build posterior al instalado`() = runTest {
        val release = Release(10, "https://apk")
        assertEquals(UpdateStatus.Available(release), check(9, release))
        assertEquals(UpdateStatus.UpToDate, check(10, release))
        assertEquals(UpdateStatus.UpToDate, check(11, release))
        assertEquals("no saber no es estar al día", UpdateStatus.Unknown, check(1, null))
    }

    @Test
    fun `reproducir enciende la conexion`() {
        val boat = FakeBoatRepository()
        val connection = FakeConnection()
        ReplayLog(boat, connection)(LogFile("a.txt", 1, 1))
        assertEquals(listOf("reproducir a.txt"), boat.calls)
        assertEquals(listOf("encender"), connection.calls)
    }
}
