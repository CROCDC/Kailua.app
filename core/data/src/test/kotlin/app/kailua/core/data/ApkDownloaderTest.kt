package app.kailua.core.data

import app.kailua.core.data.update.ApkDownloader
import app.kailua.core.domain.update.Release
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.SocketEffect
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.security.MessageDigest

class ApkDownloaderTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val server = MockWebServer()
    private val apk = ByteArray(300_000) { (it * 31).toByte() }
    private val sha256 = MessageDigest.getInstance("SHA-256").digest(apk).joinToString("") { "%02x".format(it) }
    private val percents = mutableListOf<Int>()

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() = server.close()

    private fun download(sha256: String? = this.sha256) = runBlocking {
        ApkDownloader(File(folder.root, "apk")).download(Release(9, server.url("/a.apk").toString(), sha256), percents::add)
    }

    private fun answer() = MockResponse.Builder().body(Buffer().write(apk))

    @Test
    fun `baja el APK entero, cuenta el avance y borra el anterior`() {
        File(folder.root, "apk").mkdirs()
        val old = File(folder.root, "apk/kailua-8.apk").apply { writeText("vieja") }
        server.enqueue(answer().build())
        val file = download()
        assertArrayEquals(apk, file.readBytes())
        assertEquals("kailua-9.apk", file.name)
        assertEquals(100, percents.last())
        assertEquals("solo cuando cambia", percents.distinct().sorted(), percents)
        assertFalse(old.exists())
    }

    @Test
    fun `la que ya esta entera no se baja de nuevo`() {
        server.enqueue(answer().build())
        download()
        assertArrayEquals(apk, download().readBytes())
        assertEquals(1, server.requestCount)

        File(folder.root, "apk/kailua-9.apk").appendText("rota")
        server.enqueue(answer().build())
        assertArrayEquals("si está dañada, sí", apk, download().readBytes())
        server.enqueue(answer().build())
        download(sha256 = null)
        assertEquals("sin huella no se puede saber", 3, server.requestCount)
    }

    @Test
    fun `sin huella publicada alcanza con que llegue entero`() {
        server.enqueue(answer().build())
        assertArrayEquals(apk, download(sha256 = null).readBytes())
    }

    @Test
    fun `dañado, cortado o ausente no se instala`() {
        server.enqueue(answer().build())
        assertEquals("la descarga llegó dañada", assertThrows(IOException::class.java) { download("00") }.message)
        server.enqueue(answer().onResponseBody(SocketEffect.ShutdownConnection).build())
        assertThrows(IOException::class.java) { download() }
        server.enqueue(MockResponse(code = 404))
        assertEquals("HTTP 404", assertThrows(IOException::class.java) { download() }.message)
    }
}
