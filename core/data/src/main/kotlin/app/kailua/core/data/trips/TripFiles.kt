package app.kailua.core.data.trips

import android.content.Context
import androidx.core.content.FileProvider
import app.kailua.core.data.logs.Downloads
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.trips.ExportedTrip
import app.kailua.core.domain.trips.Trip
import app.kailua.core.domain.trips.TripAnalysis
import app.kailua.core.domain.trips.TripExport
import app.kailua.core.domain.trips.TripReport
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject

/** Los archivos para llevarse una salida a otra parte. Qué dicen es cosa de [TripReport]. */
internal class TripFiles @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val downloads: Downloads,
    private val report: TripReport,
) {

    @Throws(IOException::class)
    suspend fun export(analysis: TripAnalysis, format: TripExport): ExportedTrip = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, DIR).apply { mkdirs() }
        val file = File(dir, analysis.record.trip.fileName(format))
        file.outputStream().buffered().use { report.write(analysis, format, it) }
        downloads.save(file, format.mimeType)
        ExportedTrip(file.name, FileProvider.getUriForFile(context, "${context.packageName}.registros", file).toString(), format.mimeType)
    }

    private fun Trip.fileName(format: TripExport): String {
        val time = NAME_TIME.format(Instant.ofEpochMilli(startedMs).atZone(ZoneId.systemDefault()))
        // Que lo inventado no se confunda con lo navegado tampoco fuera de la app.
        val simulated = if (source == DataSource.LIVE) "" else "-SIMULADO"
        return "salida-$time$simulated.${format.extension}"
    }

    private companion object {
        /** También está en `res/xml/registros.xml`. */
        const val DIR = "salidas"
        val NAME_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm")
    }
}
