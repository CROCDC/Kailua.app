package app.kailua.core.data.logs

import android.content.Context
import androidx.core.content.FileProvider
import app.kailua.core.domain.logs.AppLogRepository
import app.kailua.core.domain.logs.LogFile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

internal class FileAppLogRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val log: FileAppLog,
    private val downloads: Downloads,
) : AppLogRepository {

    override val changes: StateFlow<Int> get() = log.changes

    override fun list(): List<LogFile> = log.files().map { LogFile(it.name, it.length(), it.lastModified()) }

    override fun tail(): List<String> =
        log.files().firstOrNull()?.useLines { lines -> lines.toList().takeLast(TAIL_LINES) }.orEmpty()

    override fun delete(log: LogFile) {
        this.log.file(log.name).delete()
    }

    override fun download(log: LogFile) = downloads.save(this.log.file(log.name))

    override fun shareUri(log: LogFile): String =
        FileProvider.getUriForFile(context, "${context.packageName}.registros", this.log.file(log.name)).toString()

    private companion object {
        const val TAIL_LINES = 300
    }
}
