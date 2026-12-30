package app.kailua.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.kailua.core.domain.DataSource

/** Avisa que lo que se ve no es el barco. Con datos en vivo no ocupa lugar. */
@Composable
fun SimulatedBanner(source: DataSource) {
    val text = when (source) {
        DataSource.LIVE -> return
        DataSource.SIMULATOR -> "SIMULADO"
        DataSource.REPLAY -> "SIMULADO · reproduciendo un registro"
    }
    Text(
        text = text,
        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.error).padding(8.dp),
        color = MaterialTheme.colorScheme.onError,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Black,
        textAlign = TextAlign.Center,
    )
}
