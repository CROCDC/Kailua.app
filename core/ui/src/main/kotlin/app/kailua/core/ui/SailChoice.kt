package app.kailua.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.kailua.core.domain.trips.Mainsail
import app.kailua.core.domain.trips.Sails

/** Las velas puestas. Un toque por cambio: nada de desplegar listas timoneando. */
@Composable
fun SailChoice(sails: Sails, headsails: List<String>, modifier: Modifier = Modifier, onChange: (Sails) -> Unit) =
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MainsailChoice(sails, Modifier.fillMaxWidth(), onChange)
        HeadsailChoice(sails, headsails, Modifier.fillMaxWidth(), onChange)
    }

@Composable
fun MainsailChoice(sails: Sails, modifier: Modifier = Modifier, onChange: (Sails) -> Unit) =
    Segmented(Mainsail.entries, sails.mainsail, { it.label }, modifier) { onChange(sails.copy(mainsail = it)) }

/** Las de proa las nombra el usuario, y pueden ser muchas: van en las tiras que hagan falta, parejas. */
@Composable
fun HeadsailChoice(sails: Sails, headsails: List<String>, modifier: Modifier = Modifier, onChange: (Sails) -> Unit) =
    BoxWithConstraints(modifier) {
        // Si se la sacó de la lista navegando con ella, se sigue viendo.
        val options = (listOf<String?>(null) + headsails + listOfNotNull(sails.headsail)).distinct().map(::Headsail)
        val fit = (maxWidth / MIN_OPTION_WIDTH).toInt().coerceAtLeast(2)
        val rows = (options.size + fit - 1) / fit
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            options.chunked((options.size + rows - 1) / rows).forEach { row ->
                Segmented(row, Headsail(sails.headsail), { it.name ?: "Sin proa" }, Modifier.fillMaxWidth()) {
                    onChange(sails.copy(headsail = it.name))
                }
            }
        }
    }

/** @property name null es ninguna. */
private data class Headsail(val name: String?)

private val MIN_OPTION_WIDTH = 100.dp
