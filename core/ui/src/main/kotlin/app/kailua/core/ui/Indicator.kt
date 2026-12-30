package app.kailua.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.kailua.core.domain.BoatState

/**
 * Un dato que un módulo ofrece para el panel flotante. Cada módulo publica los suyos con Hilt
 * (`@ElementsIntoSet`), así el panel no conoce a ninguno.
 *
 * @property id con él se guarda la elección: no cambiarlo.
 */
class Indicator(
    val id: String,
    val name: String,
    val content: @Composable (boat: BoatState, modifier: Modifier) -> Unit,
)
