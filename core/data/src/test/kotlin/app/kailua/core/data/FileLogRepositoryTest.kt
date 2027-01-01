package app.kailua.core.data

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import app.kailua.core.data.logs.FileLogRepository
import app.kailua.core.data.logs.LogStore
import app.kailua.core.data.logs.Downloads
import app.kailua.core.testing.WIND
import app.kailua.core.testing.forgetSharedFolders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class FileLogRepositoryTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val store: LogStore = DataModule.logStore(app) { Instant.parse("2026-12-26T15:00:00Z") }
    private val repository = FileLogRepository(app, store, Downloads(DataModule.contentResolver(app)))

    @Before
    fun setUp() = forgetSharedFolders()

    private fun offer(uri: String, input: InputStream) =
        uri.also { shadowOf(app.contentResolver).registerInputStream(Uri.parse(it), input) }

    @Test
    fun `importa, lista, comparte, descarga y borra`() {
        val log = repository.import(offer("content://otra/1", ByteArrayInputStream(WIND.toByteArray())))
        assertEquals("importado-registro.txt", log.name)
        assertEquals(listOf(log), repository.list())
        assertEquals(WIND, store.file(log).readText())
        assertEquals("content://${app.packageName}.registros/registros/${log.name}", repository.shareUri(log))
        repository.download(log)
        repository.delete(log)
        assertTrue(repository.list().isEmpty())
    }

    @Test
    fun `lo que no se puede leer falla y no deja nada`() {
        val broken = object : InputStream() {
            override fun read(): Int = throw IOException("se cortó")
        }
        assertThrows(IOException::class.java) { repository.import(offer("content://otra/2", broken)) }
        assertTrue(repository.list().isEmpty())
    }
}
