package app.kailua.core.data.source

import app.kailua.core.data.WallClock
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.SourceEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneOffset
import javax.inject.Inject
import javax.net.SocketFactory

internal sealed interface SourceConfig {
    val dataSource: DataSource

    data class Tcp(val host: String, val port: Int) : SourceConfig {
        override val dataSource get() = DataSource.LIVE
    }

    data class Replay(val file: File) : SourceConfig {
        override val dataSource get() = DataSource.REPLAY
    }

    data object Simulator : SourceConfig {
        override val dataSource get() = DataSource.SIMULATOR
    }
}

/** Los sockets de la red del barco, o null mientras no haya. */
fun interface BoatNetwork {
    fun sockets(): Flow<SocketFactory?>
}

internal fun interface BoatSources {
    fun open(config: SourceConfig): Flow<SourceEvent>
}

/** Una fuente nueva se agrega acá: los módulos no se enteran. */
internal class SourceFactory @Inject constructor(
    private val network: BoatNetwork,
    private val clock: WallClock,
) : BoatSources {
    override fun open(config: SourceConfig): Flow<SourceEvent> = when (config) {
        is SourceConfig.Tcp -> TcpSource(network.sockets(), config.host, config.port).events()
        is SourceConfig.Replay -> replaySource(config.file, Dispatchers.IO)
        SourceConfig.Simulator -> simulatorSource(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC))
    }
}
