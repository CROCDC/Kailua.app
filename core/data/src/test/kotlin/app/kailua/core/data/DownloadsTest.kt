package app.kailua.core.data

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns
import androidx.test.core.app.ApplicationProvider
import app.kailua.core.data.logs.Downloads
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class DownloadsTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val media = Robolectric.buildContentProvider(FakeMedia::class.java).create(MediaStore.AUTHORITY).get()
    private val downloads = Downloads(ApplicationProvider.getApplicationContext<Context>().contentResolver)
    private val log by lazy { folder.newFile("nmea.txt").apply { writeText("viento") } }

    @Before
    fun setUp() {
        media.target = File(folder.root, "copia")
    }

    @Test
    fun `copia el contenido y recien al final lo muestra`() {
        downloads.save(log)
        assertEquals("viento", media.target.readText())
        assertEquals("nmea.txt", media.row!!.getAsString(MediaColumns.DISPLAY_NAME))
        assertEquals("Download", media.row!!.getAsString(MediaColumns.RELATIVE_PATH))
        assertEquals(0, media.row!!.getAsInteger(MediaColumns.IS_PENDING))
    }

    @Test
    fun `si falla la copia, no queda a medias`() {
        media.failsToOpen = true
        assertThrows(IOException::class.java) { downloads.save(log) }
        assertTrue(media.deleted)
    }

    @Test
    fun `si no hay donde guardar, avisa`() {
        media.rejects = true
        assertThrows(IOException::class.java) { downloads.save(log) }
    }

    class FakeMedia : ContentProvider() {
        lateinit var target: File
        var row: ContentValues? = null
        var failsToOpen = false
        var rejects = false
        var deleted = false

        override fun onCreate() = true
        override fun insert(uri: Uri, values: ContentValues?): Uri? {
            if (rejects) return null
            row = ContentValues(values)
            return Uri.withAppendedPath(uri, "1")
        }
        override fun update(uri: Uri, values: ContentValues?, where: String?, args: Array<String>?): Int {
            row!!.putAll(values)
            return 1
        }
        override fun delete(uri: Uri, where: String?, args: Array<String>?): Int {
            deleted = true
            return 1
        }
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            if (failsToOpen) throw FileNotFoundException("sin lugar")
            return ParcelFileDescriptor.open(
                target,
                ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_TRUNCATE,
            )
        }
        override fun query(uri: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? = null
        override fun getType(uri: Uri): String? = null
    }
}
