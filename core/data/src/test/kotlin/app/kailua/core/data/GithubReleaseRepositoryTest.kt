package app.kailua.core.data

import app.kailua.core.data.update.GithubReleaseRepository
import app.kailua.core.data.update.ReleaseApi
import app.kailua.core.domain.update.Release
import app.kailua.core.testing.FakeAppLog
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GithubReleaseRepositoryTest {

    private val server = MockWebServer()
    private val log = FakeAppLog()

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() = server.close()

    private fun latest() = runBlocking { GithubReleaseRepository(ReleaseApi(server.url("/release").toString()), log).latest() }

    private fun answer(body: String, code: Int = 200) = server.enqueue(MockResponse(code = code, body = body))

    private fun release(vararg names: String) =
        """{"assets":[${names.joinToString { """{"name":"$it","browser_download_url":"https://x/$it"}""" }}]}"""

    @Test
    fun `elige el build mas nuevo, comparado como numero`() {
        answer(release("kailua-9.apk", "kailua-10.apk", "notas.txt"))
        assertEquals(Release(10, "https://x/kailua-10.apk"), latest())
        assertEquals("application/vnd.github+json", server.takeRequest().headers["Accept"])
    }

    @Test
    fun `trae la huella del APK si GitHub la da`() {
        answer("""{"assets":[{"name":"kailua-9.apk","browser_download_url":"https://x","digest":"sha256:ab12"}]}""")
        assertEquals("ab12", latest()!!.sha256)
    }

    @Test
    fun `sin publicar, sin APK, con un portal o sin red, no sabe`() {
        answer("{}", code = 404)
        assertNull(latest())
        answer(release("notas.txt"))
        assertNull(latest())
        answer("<html>portal del WiFi</html>")
        assertNull(latest())
        val offline = GithubReleaseRepository(ReleaseApi(server.url("/").toString()), log)
        server.close()
        assertNull(runBlocking { offline.latest() })
        assertEquals("404, portal y sin red quedan anotados", 3, log.entries.size)
        assertTrue(log.entries[0], log.entries[0].contains("HTTP 404"))
    }
}
