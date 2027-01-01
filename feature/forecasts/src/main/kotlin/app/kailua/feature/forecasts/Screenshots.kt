package app.kailua.feature.forecasts

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.kailua.core.domain.forecast.ForecastImage
import app.kailua.core.ui.IconButton
import app.kailua.core.ui.KailuaIcons
import app.kailua.core.ui.isNight
import app.kailua.core.ui.ruleAbove
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** What the numbers were taken from. Touching one opens it full screen, to zoom in. */
@Composable
internal fun Screenshots(images: List<ForecastImage>, modifier: Modifier = Modifier) = Column(modifier, verticalArrangement = Arrangement.spacedBy(20.dp)) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    images.forEach { image ->
        Column(Modifier.fillMaxWidth().ruleAbove().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(image.title, style = MaterialTheme.typography.titleMedium)
            val file = image.file
            if (file == null) {
                Text("Todavía no se bajó.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Screenshot(
                    file = file,
                    title = image.title,
                    modifier = Modifier.fillMaxWidth().clickable(onClickLabel = "Agrandar", role = Role.Button) { open = image.id },
                    scale = ContentScale.FillWidth,
                )
            }
        }
    }
    images.find { it.id == open }?.let { image -> image.file?.let { Zoomed(it, image.title) { open = null } } }
}

@Composable
private fun Screenshot(file: File, title: String, modifier: Modifier, scale: ContentScale) {
    val bitmap by produceState<ImageBitmap?>(null, file) { value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.path)?.asImageBitmap() } }
    bitmap?.let { Image(it, contentDescription = title, modifier, contentScale = scale, colorFilter = NIGHT.takeIf { MaterialTheme.colorScheme.isNight }) }
}

@Composable
private fun Zoomed(file: File, title: String, onClose: () -> Unit) = Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
    var zoom by remember { mutableStateOf(Zoom()) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val gestures = rememberTransformableState { fingers, zoomBy, moveBy, _ -> zoom = zoom.changed(fingers, zoomBy, moveBy, size) }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).clipToBounds().onSizeChanged { size = it }.transformable(gestures)) {
        Screenshot(
            file = file,
            title = title,
            modifier = Modifier.fillMaxSize().graphicsLayer(
                scaleX = zoom.scale,
                scaleY = zoom.scale,
                translationX = zoom.moved.x,
                translationY = zoom.moved.y,
                transformOrigin = TransformOrigin(0f, 0f),
            ),
            scale = ContentScale.Fit,
        )
        IconButton(KailuaIcons.Close, "Cerrar", Modifier.align(Alignment.TopEnd).background(MaterialTheme.colorScheme.background), onClick = onClose)
    }
}

/** @property moved where the top left corner is, in pixels. */
internal data class Zoom(val scale: Float = 1f, val moved: Offset = Offset.Zero) {

    /** What is between the fingers stays there, and the edges never come inside the screen. */
    fun changed(fingers: Offset, zoomBy: Float, moveBy: Offset, size: IntSize): Zoom {
        val scale = (this.scale * zoomBy).coerceIn(1f, MAX_ZOOM)
        val moved = fingers - (fingers - this.moved) * (scale / this.scale) + moveBy
        return Zoom(scale, Offset(moved.x.coerceIn(size.width * (1 - scale), 0f), moved.y.coerceIn(size.height * (1 - scale), 0f)))
    }
}

private const val MAX_ZOOM = 6f

/** A white screenshot would dazzle at night: what is light goes black, and what is dark goes red. */
private val NIGHT = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            -0.30f, -0.59f, -0.11f, 0f, 255f,
            0f, 0f, 0f, 0f, 0f,
            0f, 0f, 0f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        ),
    ),
)
