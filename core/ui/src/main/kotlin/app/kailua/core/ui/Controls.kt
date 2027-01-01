package app.kailua.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val ButtonShape = RoundedCornerShape(14.dp)

/**
 * Para tocar con el barco moviéndose: 60 de alto. Lleno es lo elegido, o lo principal de la pantalla.
 */
@Composable
fun BigButton(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    ButtonSurface(
        text = text,
        icon = icon,
        modifier = modifier.heightIn(min = 60.dp).semantics { this.selected = selected },
        container = if (selected) colors.primary else colors.surface,
        content = if (selected) colors.onPrimary else colors.primary,
        border = BorderStroke(2.dp, colors.primary),
        enabled = enabled,
        onClick = onClick,
    )
}

/** Lo que acompaña: compartir, borrar, anotar. Se ve como botón, pero no compite con lo principal. */
@Composable
fun QuietButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    ButtonSurface(
        text = text,
        icon = icon,
        modifier = modifier.heightIn(min = 52.dp),
        container = colors.secondaryContainer,
        content = colors.onSecondaryContainer,
        border = null,
        enabled = enabled,
        onClick = onClick,
    )
}

@Composable
private fun ButtonSurface(
    text: String,
    icon: ImageVector?,
    modifier: Modifier,
    container: Color,
    content: Color,
    border: BorderStroke?,
    enabled: Boolean,
    onClick: () -> Unit,
) = Surface(
    onClick = onClick,
    modifier = modifier.alpha(if (enabled) 1f else 0.45f).semantics { role = Role.Button },
    enabled = enabled,
    shape = ButtonShape,
    color = container,
    contentColor = content,
    border = border,
) {
    Row(
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { Icon(it, contentDescription = null, Modifier.size(24.dp)) }
        Text(
            text = text,
            autoSize = TextAutoSize.StepBased(minFontSize = 13.sp, maxFontSize = 19.sp, stepSize = 1.sp),
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** Un botón que es solo su dibujo. Mide 48 aunque el dibujo sea más chico. */
@Composable
fun IconButton(icon: ImageVector, name: String, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.primary, onClick: () -> Unit) =
    Box(
        modifier = modifier.size(48.dp).clip(ButtonShape).clickable(role = Role.Button, onClickLabel = name, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = name, Modifier.size(26.dp), tint = tint) }

/**
 * Una opción entre pocas, todas a la vista: un toque por cambio, nada de desplegar listas timoneando.
 *
 * @param describe lo que dice el lector de pantalla, si la etiqueta sola no alcanza: «50 %» puede ser de una vela o del motor.
 */
@Composable
fun <T> Segmented(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    height: Dp = 56.dp,
    describe: ((T) -> String)? = null,
    onSelect: (T) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier
            .height(IntrinsicSize.Min)
            .heightIn(min = height)
            .clip(ButtonShape)
            .background(colors.surface)
            .border(2.dp, colors.primary, ButtonShape)
            .selectableGroup(),
    ) {
        options.forEachIndexed { index, option ->
            val chosen = option == selected
            if (index > 0) Spacer(Modifier.width(2.dp).fillMaxHeight().background(colors.primary))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(if (chosen) colors.primary else Color.Transparent)
                    .selectable(chosen, role = Role.RadioButton) { if (!chosen) onSelect(option) }
                    .then(if (describe == null) Modifier else Modifier.semantics { contentDescription = describe(option) })
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                val text = label(option)
                Text(
                    text = text,
                    color = if (chosen) colors.onPrimary else colors.primary,
                    autoSize = TextAutoSize.StepBased(minFontSize = 13.sp, maxFontSize = 19.sp, stepSize = 1.sp),
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    lineHeight = 20.sp,
                    maxLines = if (text.wrapsWell()) 2 else 1,
                    softWrap = text.wrapsWell(),
                )
            }
        }
    }
}

/**
 * «Sin mayor» o «Fuera de borda» se pueden partir en dos renglones. Una palabra sola, «Génova 1» o «A motor», no: se
 * achican antes que dejar una letra o un número solos en un renglón.
 */
internal fun String.wrapsWell(): Boolean = split(' ').let { words -> words.size > 1 && words.first().length > 2 && words.last().length > 2 }

/** Una opción que se prende y se apaga tocando en cualquier parte del renglón. */
@Composable
fun Toggle(title: String, hint: String?, checked: Boolean, icon: ImageVector? = null, onChange: (Boolean) -> Unit) = Row(
    modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).toggleable(checked, role = Role.Switch, onValueChange = onChange).padding(vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(14.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val colors = MaterialTheme.colorScheme
    icon?.let { Icon(it, contentDescription = null, Modifier.size(28.dp), tint = colors.onSurface) }
    Column(Modifier.weight(1f)) {
        Text(title, color = colors.onSurface, style = MaterialTheme.typography.titleMedium)
        hint?.let { Text(it, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
    }
    Switch(
        checked = checked,
        onCheckedChange = null,
        colors = SwitchDefaults.colors(
            checkedThumbColor = colors.onPrimary,
            checkedTrackColor = colors.primary,
            uncheckedThumbColor = colors.onSurfaceVariant,
            uncheckedTrackColor = colors.surface,
            uncheckedBorderColor = colors.onSurfaceVariant,
        ),
    )
}

/** Un renglón de una lista que lleva a algo: su título, lo que vale ahora y adónde va. */
@Composable
fun ListRow(
    title: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    selected: Boolean = false,
    trailing: @Composable () -> Unit = { Icon(KailuaIcons.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) },
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) colors.secondaryContainer else Color.Transparent)
            .selectable(selected, role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { Icon(it, contentDescription = null, Modifier.size(28.dp), tint = colors.onSurface) }
        Column(Modifier.weight(1f)) {
            Text(title, color = colors.onSurface, style = MaterialTheme.typography.titleMedium)
            subtitle?.let { Text(it, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
        }
        trailing()
    }
}

/** Algo anda mal, y qué hacer. Lo único amarillo de la pantalla. */
@Composable
fun AlertBox(title: String, text: String?, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier.fillMaxWidth().background(colors.alert, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(KailuaIcons.Alert, contentDescription = null, Modifier.size(30.dp), tint = colors.onAlert)
        Column {
            Text(title, color = colors.onAlert, style = MaterialTheme.typography.titleLarge)
            text?.let { Text(it, color = colors.onAlert, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

/** La marca de lo que no se midió, sino que se calculó. */
@Composable
fun EstimatedMark(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Text(
        text = "est.",
        modifier = modifier.background(colors.onSurfaceVariant, RoundedCornerShape(50)).padding(horizontal = 7.dp),
        color = colors.surface,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
    )
}

/** Cómo está un equipo, sin colores que haya que aprender: un tilde, un aviso o nada. */
@Composable
fun LevelBadge(level: Level) {
    val colors = MaterialTheme.colorScheme
    when (level) {
        Level.GOOD -> Icon(KailuaIcons.Check, contentDescription = "Bien", Modifier.size(28.dp), tint = colors.onSurface)
        Level.PARTIAL, Level.BAD -> Box(Modifier.size(32.dp).background(colors.alert, RoundedCornerShape(50)), Alignment.Center) {
            Icon(KailuaIcons.Alert, contentDescription = "Revisar", Modifier.size(20.dp), tint = colors.onAlert)
        }
        Level.UNKNOWN -> Spacer(Modifier.size(28.dp)) // nada que decir: el renglón ya lo explica
    }
}

/** Un bloque que agrupa: los controles de la salida, una sugerencia. */
@Composable
fun PanelBox(modifier: Modifier = Modifier, content: @Composable () -> Unit) = Surface(
    modifier = modifier,
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceContainer,
    contentColor = LocalContentColor.current,
    content = content,
)
