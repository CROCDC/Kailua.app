package app.kailua.feature.navionics

import app.kailua.core.domain.trips.ChartWatch
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal interface NavionicsModule {
    @Binds fun chart(watch: NavionicsWatch): ChartWatch
}
