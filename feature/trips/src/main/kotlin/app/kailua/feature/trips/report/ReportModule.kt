package app.kailua.feature.trips.report

import app.kailua.core.domain.trips.TripAnalysis
import app.kailua.core.domain.trips.TripExport
import app.kailua.core.domain.trips.TripReport
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.io.OutputStream
import javax.inject.Inject

/** El PDF usa los mismos textos que la pantalla, así que va acá; los datos lo piden por su contrato. */
internal class TripReportWriter @Inject constructor() : TripReport {
    override fun write(analysis: TripAnalysis, format: TripExport, out: OutputStream) = when (format) {
        TripExport.PDF -> analysis.toPdf().write(out)
        TripExport.TEXT -> analysis.toText().forEach { out.write("$it\n".toByteArray()) }
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal abstract class ReportModule {
    @Binds abstract fun report(writer: TripReportWriter): TripReport
}
