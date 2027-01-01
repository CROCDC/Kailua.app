package app.kailua.core.data

import app.kailua.core.data.update.GithubReleaseRepository
import app.kailua.core.data.update.ReleaseAddresses
import app.kailua.core.domain.update.Release
import app.kailua.core.testing.FakeAppLog
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Headers.Companion.headersOf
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

    private fun latest(vararg paths: String = arrayOf("/release")) = runBlocking {
        GithubReleaseRepository(ReleaseAddresses(paths.map { server.url(it).toString() }), log).latest()
    }

    private fun answer(body: String, code: Int = 200) = server.enqueue(MockResponse(code = code, body = body))

    private fun release(vararg names: String) =
        """{"assets":[${names.joinToString { """{"name":"$it","browser_download_url":"https://x/$it"}""" }}]}"""

    @Test
    fun `elige el build mas nuevo, comparado como numero`() {
        answer(release("kailua-9.apk", "kailua-10.apk", "notas.txt"))
        assertEquals(Release(10, "https://x/kailua-10.apk"), latest())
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
        val offline = GithubReleaseRepository(ReleaseAddresses(listOf(server.url("/").toString())), log)
        server.close()
        assertNull(runBlocking { offline.latest() })
        assertEquals("404, portal y sin red quedan anotados", 3, log.entries.size)
        assertTrue(log.entries[0], log.entries[0].contains("HTTP 404"))
    }

    @Test
    fun `si el archivo contesta, a la API no le pregunta`() {
        server.enqueue(MockResponse(code = 302, headers = headersOf("Location", "/guardado"))) // GitHub lo sirve con un salto
        answer(release("kailua-79.apk"))
        assertEquals(79, latest("/ultima.json", "/api")!!.build)
        assertEquals(listOf("/ultima.json", "/guardado"), List(server.requestCount) { server.takeRequest().target })
        assertEquals(emptyList<String>(), log.entries)
    }

    @Test
    fun `si el archivo no esta, no se entiende o no trae un APK, le pregunta a la API`() {
        listOf<() -> Unit>({ answer("", code = 404) }, { answer("<html>") }, { answer(release("notas.txt")) }).forEach { broken ->
            broken()
            answer(release("kailua-79.apk"))
            assertEquals(79, latest("/ultima.json", "/api")!!.build)
        }
        assertEquals("se supo igual: no hay nada que anotar", emptyList<String>(), log.entries)
    }

    @Test
    fun `si ninguno contesta lo anota una vez, con los dos motivos`() {
        answer("", code = 404)
        answer("""{"message":"API rate limit exceeded"}""", code = 403)
        assertNull(latest("/ultima.json", "/api"))
        assertTrue(log.entries.single(), "HTTP 404" in log.entries[0] && "HTTP 403" in log.entries[0])
    }

    @Test
    fun `la de desarrollo no tiene donde preguntar`() {
        assertNull(latest(*emptyArray()))
        assertEquals(emptyList<String>(), log.entries)
    }
}
