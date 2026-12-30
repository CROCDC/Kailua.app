package app.kailua.core.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** De día, negro sobre blanco para leer a pleno sol. De noche, rojo sobre negro para no encandilar. */
@Composable
fun KailuaTheme(night: Boolean, content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (night) Night else Day, content = content)

/** Si los colores en uso son los de noche: ahí no hay verde ni ámbar que valga. */
val ColorScheme.isNight: Boolean get() = background == Color.Black

/** Un dato viejo: se lee, pero no se confunde con uno actual. */
val ColorScheme.stale: Color get() = if (isNight) Color(0xFF7A1F16) else Color(0xFF757575)

val ColorScheme.good: Color get() = if (isNight) onBackground else Color(0xFF1B5E20)
val ColorScheme.warning: Color get() = if (isNight) onBackground else Color(0xFF8A4B00)

/** Las bandas. De noche no hay verde: la rosa las distingue también por el trazo. */
val ColorScheme.port: Color get() = if (isNight) onBackground else Color(0xFFC62828)
val ColorScheme.starboard: Color get() = if (isNight) stale else Color(0xFF1B7A2B)

private val Day = lightColorScheme(
    primary = Color.Black,
    onPrimary = Color.White,
    secondaryContainer = Color(0xFFE0E0E0),
    onSecondaryContainer = Color.Black,
    background = Color.White,
    onBackground = Color.Black,
    surface = Color.White,
    onSurface = Color.Black,
    onSurfaceVariant = Color.Black,
    surfaceVariant = Color(0xFFE0E0E0),
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFE0E0E0),
    outline = Color.Black,
    outlineVariant = Color(0xFF757575),
    error = Color(0xFFB71C1C),
    onError = Color.White,
)

private val NightRed = Color(0xFFFF4A36)
private val NightDim = Color(0xFF3A0B07)

private val Night = darkColorScheme(
    primary = NightRed,
    onPrimary = Color.Black,
    secondaryContainer = NightDim,
    onSecondaryContainer = NightRed,
    background = Color.Black,
    onBackground = NightRed,
    surface = Color.Black,
    onSurface = NightRed,
    onSurfaceVariant = NightRed,
    surfaceVariant = NightDim,
    surfaceContainerHigh = Color.Black,
    surfaceContainerHighest = NightDim,
    outline = NightRed,
    outlineVariant = Color(0xFF7A1F16),
    error = NightRed,
    onError = Color.Black,
)
