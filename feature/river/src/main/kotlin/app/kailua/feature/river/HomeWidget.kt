package app.kailua.feature.river

import kotlinx.coroutines.flow.StateFlow

/** El widget del río en la pantalla de inicio, visto desde la pantalla de Río: si hay que ofrecerlo, y pedirlo. */
interface HomeWidget {

    /** Si conviene ofrecerlo: el equipo deja agregarlo desde la app, y todavía no hay ninguno puesto. */
    val canAdd: StateFlow<Boolean>

    /** Le pide al equipo que lo agregue. El equipo muestra su propio cartel, con el widget dibujado, para confirmarlo. */
    suspend fun add()
}
