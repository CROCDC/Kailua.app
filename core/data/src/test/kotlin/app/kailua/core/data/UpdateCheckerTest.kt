package app.kailua.core.data

import app.kailua.core.data.update.InstalledVersion
import app.kailua.core.data.update.UpdateChecker
import app.kailua.core.data.update.UpdateStatus
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class UpdateCheckerTest {

    private val server = MockWebServer()

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() = server.close()

    private fun check(installed: Int) = runBlocking {
        UpdateChecker(InstalledVersion("0.1", installed, "abc1234", server.url("/release").toString(), "")).check()
    }

    private fun answer(body: String, code: Int = 200) = server.enqueue(MockResponse(code = code, body = body))

    private fun release(vararg names: String) =
        """{"assets":[${names.joinToString { """{"name":"$it","browser_download_url":"https://x/$it"}""" }}]}"""

    @Test
    fun `ofrece el build mas nuevo, comparado como numero`() {
        answer(release("kailua-9.apk", "kailua-10.apk", "notas.txt"))
        assertEquals(UpdateStatus.Available(10, "https://x/kailua-10.apk"), check(installed = 9))
        assertEquals("application/vnd.github+json", server.takeRequest().headers["Accept"])
    }

    @Test
    fun `al dia si tiene ese build o uno posterior`() {
        repeat(2) { answer(release("kailua-10.apk")) }
        assertEquals(UpdateStatus.UpToDate, check(installed = 10))
        assertEquals(UpdateStatus.UpToDate, check(installed = 11))
    }

    @Test
    fun `no saber no es estar al dia`() {
        answer("{}", code = 404)
        assertEquals("todavía sin publicar", UpdateStatus.Unknown, check(1))
        answer("<html>portal del WiFi</html>")
        assertEquals(UpdateStatus.Unknown, check(1))
        answer(release("notas.txt"))
        assertEquals(UpdateStatus.Unknown, check(1))
        val offline = InstalledVersion("0.1", 1, "abc1234", server.url("/").toString(), "")
        server.close()
        assertEquals(UpdateStatus.Unknown, runBlocking { UpdateChecker(offline).check() })
    }
}
