package app.kailua.feature.trips.report

import app.kailua.core.domain.trips.TripReport
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** El dibujo usa los mismos textos que la pantalla, así que va acá; los datos lo piden por su contrato. */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class ReportModule {
    @Binds abstract fun report(pdf: TripPdf): TripReport
}
