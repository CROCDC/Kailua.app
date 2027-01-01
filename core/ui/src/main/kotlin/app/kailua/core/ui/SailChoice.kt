package app.kailua.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.kailua.core.domain.trips.Mainsail
import app.kailua.core.domain.trips.Sails
import app.kailua.core.domain.trips.WHOLE_SAIL

/** Las velas puestas. Un toque por cambio: nada de desplegar listas timoneando. */
@Composable
fun SailChoice(sails: Sails, headsails: List<String>, modifier: Modifier = Modifier, onChange: (Sails) -> Unit) =
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MainsailChoice(sails, Modifier.fillMaxWidth(), onChange)
        HeadsailChoice(sails, headsails, Modifier.fillMaxWidth(), onChange)
        sails.headsail?.let {
            Text("Cuánto va de $it", style = MaterialTheme.typography.titleMedium)
            FurlChoice(sails, Modifier.fillMaxWidth(), onChange)
        }
    }

@Composable
fun MainsailChoice(sails: Sails, modifier: Modifier = Modifier, onChange: (Sails) -> Unit) =
    // Una rizada, de antes de marcar cuánto se enrolla, se sigue viendo.
    Segmented((MAINSAILS + sails.mainsail).distinct(), sails.mainsail, Mainsail::choice, modifier, describe = Mainsail::label) {
        onChange(sails.copy(mainsail = it))
    }

private val MAINSAILS = listOf(Mainsail.DOWN, Mainsail.FURLED_25, Mainsail.FURLED_50, Mainsail.FURLED_75, Mainsail.FULL)

private fun Mainsail.choice() = when (this) {
    Mainsail.FURLED_25, Mainsail.FURLED_50, Mainsail.FURLED_75 -> "$percent %"
    Mainsail.FULL -> "Mayor entera"
    else -> label
}

/** Cuánto hay desenrollado de la vela de proa puesta. Es a ojo, y de a cuartos alcanza. */
@Composable
fun FurlChoice(sails: Sails, modifier: Modifier = Modifier, onChange: (Sails) -> Unit) {
    // Si se guardó otra, se sigue viendo.
    val options = (listOf(25, 50, 75, WHOLE_SAIL) + sails.headsailPercent).distinct().sorted()
    Segmented(
        options = options,
        selected = sails.headsailPercent,
        label = { if (it == WHOLE_SAIL) "Entera" else "$it %" },
        modifier = modifier,
        describe = { if (it == WHOLE_SAIL) "${sails.headsail} entera" else "${sails.headsail} al $it %" },
    ) { onChange(sails.copy(headsailPercent = it)) }
}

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
                    onChange(sails.withHeadsail(it.name))
                }
            }
        }
    }

/** @property name null es ninguna. */
private data class Headsail(val name: String?)

private val MIN_OPTION_WIDTH = 100.dp
