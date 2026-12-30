package app.kailua.core.domain.logs

import app.kailua.core.domain.BoatRepository
import app.kailua.core.domain.Connection
import javax.inject.Inject

/** Reproduce un registro, encendiendo la conexión si estaba apagada. */
class ReplayLog @Inject constructor(
    private val boat: BoatRepository,
    private val connection: Connection,
) {
    operator fun invoke(log: LogFile) {
        boat.replay(log)
        connection.start()
    }
}
