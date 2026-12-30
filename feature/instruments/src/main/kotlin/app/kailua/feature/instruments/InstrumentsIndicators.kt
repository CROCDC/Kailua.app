package app.kailua.feature.instruments

import app.kailua.core.ui.Indicator
import app.kailua.core.ui.LargeReading
import app.kailua.core.ui.decimal
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ElementsIntoSet

/** Lo que este módulo ofrece para el panel flotante. */
@Module
@InstallIn(SingletonComponent::class)
object InstrumentsIndicators {

    @Provides
    @ElementsIntoSet
    fun indicators(): Set<Indicator> = setOf(
        Indicator("tws", "Viento real estimado") { boat, modifier ->
            LargeReading("Real, kn", boat.tws, boat, modifier, ::decimal)
        },
        Indicator("vmg", "VMG") { boat, modifier -> LargeReading("VMG, kn", boat.vmg, boat, modifier, ::decimal) },
    )
}
