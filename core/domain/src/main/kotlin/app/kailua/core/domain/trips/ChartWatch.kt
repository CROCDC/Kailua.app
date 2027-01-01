package app.kailua.core.domain.trips

import kotlinx.coroutines.flow.StateFlow

/** Lo que se ve en la app de cartas, Navionics. */
interface ChartWatch {
    /**
     * La última vez que se la vio con una ruta activa o un trazado en curso, en el reloj de
     * [app.kailua.core.domain.BoatSession.nowMs]. Null si se la vio después sin ninguno, o nunca.
     *
     * Con otra app adelante o la pantalla apagada no se ve: queda lo último que se vio.
     */
    val lastNavigatingMs: StateFlow<Long?>
}
