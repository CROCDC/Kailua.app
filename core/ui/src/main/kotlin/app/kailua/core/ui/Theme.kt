package app.kailua.core.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp

/**
 * De día, tinta casi negra sobre blanco para leer a pleno sol. De noche, rojo sobre negro para no
 * encandilar. Cada color dice una sola cosa: el azul se toca, rojo y verde son las bandas y el
 * amarillo avisa de un problema. Lo que anda bien no lleva color.
 */
@Composable
fun KailuaTheme(night: Boolean, content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = kailuaColors(night), typography = Type, content = content)

/** Los mismos colores, para lo que no se dibuja con Compose: el widget de la pantalla de inicio. */
fun kailuaColors(night: Boolean): ColorScheme = if (night) Night else Day

/** Si los colores en uso son los de noche: ahí no hay verde ni amarillo que valga. */
val ColorScheme.isNight: Boolean get() = background == Color.Black

/** Un dato viejo: se lee, pero no se confunde con uno actual. */
val ColorScheme.stale: Color get() = if (isNight) Color(0xFF8A2A1E) else Color(0xFF7A8690)

/** Las bandas. De noche no hay verde: babor va lleno y estribor hueco. */
val ColorScheme.port: Color get() = if (isNight) NightRed else Color(0xFFC4161C)
val ColorScheme.starboard: Color get() = if (isNight) NightRed else Color(0xFF00742E)

/** Algo anda mal. */
val ColorScheme.alert: Color get() = if (isNight) NightRed else Color(0xFFFFD21A)
val ColorScheme.onAlert: Color get() = if (isNight) Color.Black else Ink

/** El aro del viento sin llenar, y el casco dibujado en su centro. */
val ColorScheme.track: Color get() = if (isNight) Color(0xFF2E0A06) else Color(0xFFD9E0E6)
val ColorScheme.hull: Color get() = if (isNight) Color(0xFF170503) else Color(0xFFEDF1F4)

private val Ink = Color(0xFF08131C)
private val Blue = Color(0xFF0047B3)
private val Panel = Color(0xFFEDF1F4)

private val Day = lightColorScheme(
    primary = Blue,
    onPrimary = Color.White,
    secondaryContainer = Color(0xFFDCE8FA),
    onSecondaryContainer = Blue,
    background = Color.White,
    onBackground = Ink,
    surface = Color.White,
    onSurface = Ink,
    onSurfaceVariant = Color(0xFF3B4A56),
    surfaceVariant = Panel,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Panel,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Panel,
    outline = Color(0xFF3B4A56),
    outlineVariant = Color(0xFFBCC6CE),
    error = Color(0xFFC4161C),
    onError = Color.White,
    scrim = Ink,
)

private val NightRed = Color(0xFFFF4B38)
private val NightDim = Color(0xFF1C0604)

private val Night = darkColorScheme(
    primary = Color(0xFFE04533),
    onPrimary = Color.Black,
    secondaryContainer = Color(0xFF2E0A06),
    onSecondaryContainer = NightRed,
    background = Color.Black,
    onBackground = NightRed,
    surface = Color.Black,
    onSurface = NightRed,
    onSurfaceVariant = Color(0xFFDB4433),
    surfaceVariant = NightDim,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color.Black,
    surfaceContainer = NightDim,
    surfaceContainerHigh = Color.Black,
    surfaceContainerHighest = NightDim,
    outline = Color(0xFFDB4433),
    outlineVariant = Color(0xFF5A170F),
    error = NightRed,
    onError = Color.Black,
    scrim = Color.Black,
)

/** Barlow: de cartel de ruta, abierta y angosta. Va en la app, sin internet. */
val Barlow = FontFamily(
    Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_bold, FontWeight.Bold),
)

private val BarlowNarrow = FontFamily(
    Font(R.font.barlow_semicondensed_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_semicondensed_bold, FontWeight.Bold),
)

/** Los números: más angostos, para que entren más altos, y todos del mismo ancho, para que no bailen. */
val NumberStyle = TextStyle(
    fontFamily = BarlowNarrow,
    fontWeight = FontWeight.Bold,
    fontFeatureSettings = "tnum",
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
)

private fun text(size: Int, weight: FontWeight, line: Int = size * 5 / 4) =
    TextStyle(fontFamily = Barlow, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp)

/** Nada por debajo de 15: lo que no se lee al sol no va. */
private val Type = Typography(
    displayLarge = text(44, FontWeight.Bold),
    displayMedium = text(38, FontWeight.Bold),
    displaySmall = text(32, FontWeight.Bold),
    headlineLarge = text(30, FontWeight.Bold),
    headlineMedium = text(26, FontWeight.Bold),
    headlineSmall = text(24, FontWeight.Bold),
    titleLarge = text(21, FontWeight.Bold),
    titleMedium = text(19, FontWeight.SemiBold),
    titleSmall = text(17, FontWeight.SemiBold),
    bodyLarge = text(17, FontWeight.Medium, line = 23),
    bodyMedium = text(16, FontWeight.Medium, line = 21),
    bodySmall = text(15, FontWeight.Medium, line = 19),
    labelLarge = text(18, FontWeight.Bold),
    labelMedium = text(16, FontWeight.SemiBold),
    labelSmall = text(15, FontWeight.SemiBold),
)
