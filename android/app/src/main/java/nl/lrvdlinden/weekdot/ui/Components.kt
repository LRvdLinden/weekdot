package nl.lrvdlinden.weekdot.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nl.lrvdlinden.weekdot.core.ColorX
import nl.lrvdlinden.weekdot.core.EventItem
import nl.lrvdlinden.weekdot.core.EventStyle
import nl.lrvdlinden.weekdot.core.t

fun Context.openUrl(url: String) {
    runCatching {
        if (url.startsWith("http")) CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(this, Uri.parse(url))
        else startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

fun Int.compose(): Color = Color(this)

/** Full-screen page with a back arrow and a title, like a pushed iOS screen. */
@Composable
fun Page(
    title: String,
    onBack: () -> Unit,
    actions: @Composable () -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    val c = LocalWeekdot.current
    Column(Modifier.fillMaxSize().background(c.background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, t("Close"), tint = c.accent) }
            Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = c.text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            actions()
        }
        LazyColumn(
            Modifier.fillMaxSize().imePadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
            content = content,
        )
    }
}

@Composable
fun SectionHeader(text: String) {
    Text(
        text.uppercase(), color = LocalWeekdot.current.secondary, fontSize = 12.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(start = 14.dp, top = 22.dp, bottom = 6.dp),
    )
}

@Composable
fun SectionFooter(text: String) {
    Text(text, color = LocalWeekdot.current.secondary, fontSize = 12.sp, modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 6.dp))
}

/** Rounded card holding rows, separated by hairlines. */
@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(LocalWeekdot.current.card), content = content)
}

@Composable
fun Divider() = HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.5.dp, color = LocalWeekdot.current.separator)

@Composable
fun Row(
    title: String,
    value: String? = null,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    titleColor: Color? = null,
    chevron: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = LocalWeekdot.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) { leading(); Spacer(Modifier.width(12.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, color = titleColor ?: c.text, fontSize = 16.sp)
            if (!subtitle.isNullOrBlank()) Text(subtitle, color = c.secondary, fontSize = 13.sp)
        }
        if (value != null) Text(value, color = c.secondary, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp).weight(1f, fill = false))
        trailing?.invoke()
        if (chevron) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = c.tertiary)
    }
}

@Composable
fun ToggleRow(title: String, checked: Boolean, subtitle: String? = null, onChange: (Boolean) -> Unit) {
    val c = LocalWeekdot.current
    Row(title = title, subtitle = subtitle, onClick = { onChange(!checked) }) {
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFF34C759), checkedThumbColor = Color.White, checkedBorderColor = Color.Transparent),
        )
    }
}

/** Row that opens a menu of choices; the chosen one is shown on the right. */
@Composable
fun <T> PickerRow(title: String, options: List<T>, selected: T, label: (T) -> String, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(title = title, value = label(selected), onClick = { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { o ->
                DropdownMenuItem(
                    text = { Text(label(o)) },
                    trailingIcon = { if (o == selected) Icon(Icons.Filled.Check, null, tint = LocalWeekdot.current.accent) },
                    onClick = { open = false; onPick(o) },
                )
            }
        }
    }
}

@Composable
fun Dot(color: Color, size: Dp = 10.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(color))
}

@Composable
fun Pill(text: String, color: Color, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(color).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (ColorX.isLight(colorToInt(color))) Color.Black else Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
}

fun colorToInt(c: Color): Int = android.graphics.Color.argb((c.alpha * 255).toInt(), (c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt())

/** Background, border and text colour of an event block, per the chosen event style. */
data class EventLook(val fill: Color, val border: Color?, val text: Color, val bar: Color)

@Composable
fun eventLook(e: EventItem, style: EventStyle): EventLook {
    val c = LocalWeekdot.current
    val col = Color(e.color)
    return when (style) {
        EventStyle.FILLED -> EventLook(col, null, if (ColorX.isLight(e.color)) Color.Black else Color.White, col)
        EventStyle.OUTLINED -> EventLook(Color.Transparent, col, c.text, col)
        EventStyle.TINTED -> EventLook(col.copy(alpha = if (c.dark) 0.30f else 0.16f), null, if (c.dark) blend(col, Color.White, 0.55f) else blend(col, Color.Black, 0.45f), col)
    }.let { if (e.isDeclined) it.copy(fill = it.fill.copy(alpha = it.fill.alpha * 0.5f), text = c.secondary) else it }
}

fun blend(a: Color, b: Color, f: Float) = Color(a.red + (b.red - a.red) * f, a.green + (b.green - a.green) * f, a.blue + (b.blue - a.blue) * f, 1f)

@Composable
fun EventChip(e: EventItem, style: EventStyle, modifier: Modifier = Modifier, showTime: Boolean = false, onClick: () -> Unit) {
    val look = eventLook(e, style)
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(look.fill)
            .let { m -> look.border?.let { m.border(1.dp, it, RoundedCornerShape(6.dp)) } ?: m }
            .clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (style == EventStyle.TINTED) { Box(Modifier.width(3.dp).height(14.dp).clip(RoundedCornerShape(2.dp)).background(look.bar)); Spacer(Modifier.width(5.dp)) }
        Text(
            (if (showTime && !e.isAllDay) nl.lrvdlinden.weekdot.core.Fmt.time(e.start) + " " else "") + e.displayTitle,
            color = look.text, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
fun DialogButtons(onCancel: () -> Unit, okText: String = t("Done"), onOk: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = onCancel) { Text(t("Cancel")) }
        TextButton(onClick = onOk) { Text(okText, fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
fun BottomSpacer() = Spacer(Modifier.navigationBarsPadding().height(8.dp))

