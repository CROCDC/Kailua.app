package app.kailua.feature.river.widget

import app.kailua.feature.river.HomeWidget
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** La pantalla de Río ofrece el widget sin saber cómo se pone. */
@Module
@InstallIn(SingletonComponent::class)
internal interface RiverWidgetModule {
    @Binds fun homeWidget(widget: RiverWidget): HomeWidget
}
