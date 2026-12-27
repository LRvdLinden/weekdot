package nl.lrvdlinden.weekdot.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nl.lrvdlinden.weekdot.R
import nl.lrvdlinden.weekdot.core.t

/** 1.1.4: the app icons. Each one is an <activity-alias> in the manifest; exactly one is enabled. */
object AppIcons {
    data class Icon(val id: String, val alias: String, val titleKey: String, val preview: Int)

    val all = listOf(
        Icon("standard", ".IconStandard", "Standard", R.drawable.icon_preview_standard),
        Icon("black", ".IconBlack", "Black", R.drawable.icon_preview_black),
        Icon("night", ".IconNight", "Night", R.drawable.icon_preview_night),
        Icon("red", ".IconRed", "Red", R.drawable.icon_preview_red),
        Icon("blue", ".IconBlue", "Blue", R.drawable.icon_preview_blue),
        Icon("green", ".IconGreen", "Green", R.drawable.icon_preview_green),
        Icon("purple", ".IconPurple", "Purple", R.drawable.icon_preview_purple),
        Icon("pink", ".IconPink", "Pink", R.drawable.icon_preview_pink),
    )

    private fun component(ctx: Context, icon: Icon) = ComponentName(ctx.packageName, ctx.packageName + icon.alias)

    fun current(ctx: Context): Icon {
        val pm = ctx.packageManager
        return all.firstOrNull { icon ->
            when (pm.getComponentEnabledSetting(component(ctx, icon))) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> icon.id == "standard"
                else -> false
            }
        } ?: all.first()
    }

    /** Turns the chosen alias on first, then the others off, so there is always a launcher entry. */
    fun set(ctx: Context, chosen: Icon) {
        val pm = ctx.packageManager
        pm.setComponentEnabledSetting(component(ctx, chosen), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
        for (icon in all) if (icon.id != chosen.id) {
            pm.setComponentEnabledSetting(component(ctx, icon), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        }
    }
}

@Composable
fun AppIconScreen() {
    val c = LocalWeekdot.current
    val context = LocalContext.current
    var current by remember { mutableStateOf(AppIcons.current(context)) }
    Page(t("App Icon"), onBack = { Nav.pop() }) {
        item {
            Card {
                AppIcons.all.chunked(4).forEach { row ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        row.forEach { icon ->
                            val selected = icon.id == current.id
                            Column(
                                Modifier
                                    .width(76.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(role = Role.RadioButton) {
                                        if (!selected) {
                                            runCatching { AppIcons.set(context, icon) }
                                                .onSuccess { current = icon; Nav.show(t("App icon changed")) }
                                                .onFailure { Nav.show(t("Something went wrong")) }
                                        }
                                    }
                                    .semantics { this.selected = selected }
                                    .padding(vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Image(
                                    painterResource(icon.preview), t(icon.titleKey),
                                    Modifier.size(60.dp).clip(RoundedCornerShape(14.dp))
                                        .border(if (selected) 3.dp else 0.5.dp, if (selected) c.accent else Color(0x22000000), RoundedCornerShape(14.dp)),
                                )
                                Text(t(icon.titleKey), fontSize = 12.sp, color = if (selected) c.accent else c.secondary,
                                    modifier = Modifier.padding(top = 6.dp))
                            }
                        }
                    }
                }
            }
            SectionFooter(t("Some launchers take a moment to show the new icon. Shortcuts you pinned to the home screen may need to be added again."))
        }
    }
}
