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
            LargeReading("Real", boat.tws, boat, modifier, unit = "kn", format = ::decimal)
        },
        Indicator("vmg", "VMG") { boat, modifier -> LargeReading("VMG", boat.vmg, boat, modifier, unit = "kn", format = ::decimal) },
    )
}
