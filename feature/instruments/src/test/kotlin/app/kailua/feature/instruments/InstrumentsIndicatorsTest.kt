package app.kailua.feature.instruments

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import app.kailua.core.domain.BoatState
import app.kailua.core.domain.DataSource
import app.kailua.core.domain.Measurement
import app.kailua.core.domain.Quality
import app.kailua.core.ui.KailuaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class InstrumentsIndicatorsTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `lo que se ofrece para el panel flotante va marcado como estimado`() {
        val indicators = InstrumentsIndicators.indicators().sortedBy { it.id }
        assertEquals("con el id se guarda la elección: no cambiarlo", listOf("tws", "vmg"), indicators.map { it.id })
        fun estimated(value: Double) = Measurement(value, 0, DataSource.LIVE, Quality.ESTIMATED)
        val boat = BoatState(tws = estimated(9.2), vmg = estimated(1.9))
        compose.setContent {
            KailuaTheme(night = false) { Column { indicators.forEach { it.content(boat, Modifier.size(200.dp, 80.dp)) } } }
        }
        listOf("Real", "9,2 kn", "VMG", "1,9 kn").forEach { compose.onNodeWithText(it, useUnmergedTree = true).assertIsDisplayed() }
        compose.onAllNodesWithText("est.", useUnmergedTree = true).assertCountEquals(2)
    }
}
