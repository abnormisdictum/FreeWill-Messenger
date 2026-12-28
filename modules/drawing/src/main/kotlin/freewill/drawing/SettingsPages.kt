package freewill.drawing

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import freewill.contracts.Ability
import freewill.contracts.Accent
import freewill.contracts.Event
import freewill.contracts.Page
import freewill.contracts.Theme
import freewill.contracts.View

/** How messages come and go, and the way to everything else that can be chosen. */
@Composable
internal fun SettingsPage(view: View, on: (Event) -> Unit) {
    val choices = view.choices
    SubPage("Settings", "Messages", { on(Event.Back) }, {
        Part("Messages") {
            SwitchRow("Say when a text was delivered", "Some phone companies charge for this", choices.reports) { on(Event.Choose(choices.copy(reports = it))) }
            SwitchRow("Download pictures by themselves", "Off: each message with a picture waits for your tap", choices.fetch) { on(Event.Choose(choices.copy(fetch = it))) }
            TellRow("Sound and notifications", "In Android’s settings", { on(Event.ShowNotifications(null)) })
        }
        OwnNumber(view, on)
    }, {
        Part("This app") {
            TellRow("Theme and colours", "Light, dark, and eight accent colours", { on(Event.Go(Page.LOOK)) })
            TellRow("What the launcher may do", if (choices.abilities.isEmpty()) "Nothing" else "${choices.abilities.size} of ${Ability.entries.size} things", { on(Event.Go(Page.LAUNCHER)) }) { Icon(Icons.wave, null, tint = LocalPalette.current.launcher) }
            TellRow("Debug log", if (choices.verbose) "Verbose: every step is noted" else "Share it when something fails", { on(Event.Go(Page.LOG)) })
        }
        UpdateChoice(choices, on)
    })
}

/** The person's own number, which many SIMs don't know. Without it a group would count them as one of the others. */
@Composable
private fun OwnNumber(view: View, on: (Event) -> Unit) {
    var number by remember { mutableStateOf(view.choices.ownNumber) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Field("Your own number", number, keyboard = KeyboardOptions(keyboardType = KeyboardType.Phone), hint = view.sims.map { it.number }.filter(String::isNotEmpty).joinToString().ifEmpty { "With commas if you have two" }) { number = it; on(Event.Choose(view.choices.copy(ownNumber = it))) }
        Small("Only used to tell you apart from the others in a group.")
    }
}

/** The theme and the accent colour. The page itself shows how they look. */
@Composable
internal fun LookPage(view: View, on: (Event) -> Unit) = SubPage("Look", "Back", { on(Event.Back) }, {
    Part("Theme") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Theme.entries.chunked(2).forEach { pair -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { pair.forEach { theme -> ThemeButton(theme, theme == view.choices.theme) { on(Event.Choose(view.choices.copy(theme = theme))) } } } } }
    }
}, {
    if (view.choices.theme != Theme.WALLPAPER) Part("Accent colour") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Accent.entries.chunked(4).forEach { four -> Row { four.forEach { accent -> AccentDot(accent, view) { on(Event.Choose(view.choices.copy(accent = accent))) } } } } }
        Small("Orange isn’t in the list, because it marks the launcher.")
    }
})

@Composable
private fun RowScope.ThemeButton(theme: Theme, chosen: Boolean, onClick: () -> Unit) {
    val colours = LocalPalette.current
    val (name, about) = when (theme) {
        Theme.PHONE -> "Like the phone" to "Light by day, dark by night"
        Theme.LIGHT -> "Light" to "Always light"
        Theme.DARK -> "Dark" to "Always dark"
        Theme.BLACK -> "Black" to "Saves battery on OLED"
        Theme.CONTRAST -> "High contrast" to "Strongest text and lines"
        Theme.WALLPAPER -> "Wallpaper colours" to "Android 12 or newer"
    }
    Column(Modifier.weight(1f).heightIn(min = 76.dp).clip(RoundedCornerShape(18.dp)).background(if (chosen) colours.tint else Color.Transparent).border(2.dp, if (chosen) colours.accent else colours.line, RoundedCornerShape(18.dp)).selectable(chosen, role = Role.RadioButton, onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.Center) {
        Text(name, style = Type.button, color = colours.ink)
        Text(about, style = Type.tiny, color = colours.ink)
    }
}

@Composable
private fun RowScope.AccentDot(accent: Accent, view: View, onClick: () -> Unit) {
    val colours = LocalPalette.current
    val chosen = accent == view.choices.accent
    Column(Modifier.weight(1f).heightIn(min = 72.dp).clip(ROUND).selectable(chosen, role = Role.RadioButton, onClick = onClick), Arrangement.spacedBy(5.dp), Alignment.CenterHorizontally) {
        Box(Modifier.size(48.dp).border(3.dp, if (chosen) colours.ink else Color.Transparent, CircleShape).padding(7.dp).clip(CircleShape).background(paletteOf(view.choices.copy(accent = accent)).accent))
        OneLine(accent.name.lowercase().replaceFirstChar(Char::uppercase), Type.small, colours.ink)
    }
}
