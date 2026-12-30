package app.kailua.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kailua.core.domain.trips.Mainsail
import app.kailua.core.domain.trips.Sails

/** Un toque por cambio: nada de desplegar listas timoneando. */
@Composable
fun SailChoice(sails: Sails, headsails: List<String>, onChange: (Sails) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    fun change(next: Sails) { if (next != sails) onChange(next) }
    Choices {
        Mainsail.entries.forEach { mainsail ->
            BigButton(mainsail.label, selected = mainsail == sails.mainsail) { change(sails.copy(mainsail = mainsail)) }
        }
    }
    Choices {
        BigButton("Sin proa", selected = sails.headsail == null) { change(sails.copy(headsail = null)) }
        // Si se la sacó de la lista navegando con ella, se sigue viendo.
        (headsails + listOfNotNull(sails.headsail)).distinct().forEach { headsail ->
            BigButton(headsail, selected = headsail == sails.headsail) { change(sails.copy(headsail = headsail)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choices(content: @Composable () -> Unit) = FlowRow(
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) { content() }

/** Para tocar con el barco moviéndose. */
@Composable
fun BigButton(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val size = modifier.heightIn(min = 60.dp).semantics { this.selected = selected }
    val label: @Composable () -> Unit = { Text(text, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
    if (selected) Button(onClick, size) { label() } else OutlinedButton(onClick, size) { label() }
}
