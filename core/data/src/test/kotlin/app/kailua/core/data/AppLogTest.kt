package app.kailua.core.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.kailua.core.data.logs.Downloads
import app.kailua.core.data.logs.FileAppLog
import app.kailua.core.data.logs.FileAppLogRepository
import app.kailua.core.testing.forgetSharedFolders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
class AppLogTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val clock = WallClock { Instant.parse("2026-12-26T15:00:00Z") }

    @Before
    fun setUp() = forgetSharedFolders()

    @Test
    fun `anota con la hora, y los errores con todo el detalle`() {
        val log = FileAppLog(folder.root, clock, ZoneOffset.UTC)
        log.event("Sin WiFi")
        log.error("Falló algo", IllegalStateException("de más", ArithmeticException("la causa")))
        val lines = log.files().single().readLines()
        assertEquals("2026-12-26 15:00:00.000 Sin WiFi", lines[0])
        assertEquals("2026-12-26 15:00:00.000 ERROR Falló algo", lines[1])
        assertEquals("java.lang.IllegalStateException: de más", lines[2])
        assertTrue(lines.any { it.startsWith("Caused by: java.lang.ArithmeticException: la causa") })
        assertTrue("dice en qué línea", lines.any { "AppLogTest.kt" in it })
        assertEquals(2, log.changes.value)
    }

    @Test
    fun `nunca ocupa mas de dos archivos, y lo ultimo esta siempre`() {
        val log = FileAppLog(folder.root, clock, maxBytes = 1_000)
        repeat(500) { log.event("renglón $it") }
        val (current, previous) = log.files()
        assertEquals(2, folder.root.list()!!.size)
        assertTrue(current.length() + previous.length() < 2_200)
        val kept = (previous.readLines() + current.readLines()).map { it.substringAfterLast(' ').toInt() }
        assertEquals("sin saltearse ninguno", (kept.first()..499).toList(), kept)
    }

    @Test
    fun `desde varios hilos a la vez no pierde ni mezcla renglones`() {
        val log = FileAppLog(folder.root, clock)
        (0 until 8).map { n -> thread { repeat(100) { log.event("hilo $n") } } }.forEach(Thread::join)
        assertEquals(800, log.files().single().readLines().count { it.matches(Regex(".{23} hilo \\d")) })
        assertEquals(800, log.changes.value)
    }

    @Test
    fun `si no se puede escribir, no se rompe nada`() {
        val log = FileAppLog(File(folder.newFile("ocupado"), "adentro"), clock)
        log.event("no hay dónde")
        assertTrue(log.files().isEmpty())
    }

    @Test
    fun `se lista, se lee, se comparte, se descarga y se borra`() {
        val log = DataModule.appLog(app, clock)
        val repository = FileAppLogRepository(app, log, Downloads(DataModule.contentResolver(app)))
        assertTrue(repository.tail().isEmpty())
        repeat(400) { log.event("renglón $it") }
        assertEquals(400, repository.changes.value)
        assertEquals(300, repository.tail().size)
        assertTrue(repository.tail().last().endsWith("renglón 399"))
        val file = repository.list().single()
        assertEquals("kailua-app.txt", file.name)
        assertEquals("content://${app.packageName}.registros/app/kailua-app.txt", repository.shareUri(file))
        repository.download(file)
        repository.delete(file)
        assertTrue(repository.list().isEmpty())
        log.event("sigue anotando")
        assertEquals(1, repository.tail().size)
    }
}
