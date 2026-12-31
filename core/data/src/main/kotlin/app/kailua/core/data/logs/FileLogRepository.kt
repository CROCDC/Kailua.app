package app.kailua.core.data.logs

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import app.kailua.core.domain.logs.LogFile
import app.kailua.core.domain.logs.LogRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject

internal class FileLogRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val store: LogStore,
    private val downloads: Downloads,
) : LogRepository {

    override val changes = store.changes

    override fun list(): List<LogFile> = store.list()

    override fun delete(log: LogFile) = store.delete(log)

    override fun download(log: LogFile) = downloads.save(store.file(log))

    override fun import(uri: String): LogFile {
        val source = Uri.parse(uri)
        val input = context.contentResolver.openInputStream(source) ?: throw IOException("Sin contenido")
        return input.use { store.import(context.contentResolver.nameOf(source), it) }
    }

    override fun shareUri(log: LogFile): String =
        FileProvider.getUriForFile(context, "${context.packageName}.registros", store.file(log)).toString()

    private fun ContentResolver.nameOf(uri: Uri): String =
        query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
            .orEmpty()
}
