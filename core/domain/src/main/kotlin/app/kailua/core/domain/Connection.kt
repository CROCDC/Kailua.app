package app.kailua.core.domain

/** La conexión sigue viva con la app fuera de pantalla: la sostiene un servicio, que está en `app`. */
interface Connection {
    fun start()
    fun stop()
}
