package freewill.drawing

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

/** A menu that opens where something was held or tapped. [content] is handed what draws one line of it; tapping a line closes the menu. */
@Composable
internal fun Menu(open: Boolean, onClose: () -> Unit, content: @Composable (@Composable (String, ImageVector, () -> Unit) -> Unit) -> Unit) = DropdownMenu(open, onClose, containerColor = LocalPalette.current.card) {
    content { name, icon, onClick -> Item(name, icon) { onClose(); onClick() } }
}

@Composable
private fun Item(name: String, icon: ImageVector, onClick: () -> Unit) {
    val colour = LocalPalette.current.ink
    DropdownMenuItem({ Text(name, style = Type.strong, color = colour) }, onClick, leadingIcon = { Icon(icon, null, tint = colour) })
}

/** A card over the page. */
@Composable
internal fun CardDialog(title: String, onClose: () -> Unit, content: @Composable () -> Unit) = Dialog(onClose) {
    Column(Modifier.clip(RoundedCornerShape(28.dp)).background(LocalPalette.current.ground).verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(12.dp)) {
        Title(title)
        content()
    }
}

/** Asks for one of [choices], each of which is [told] in a word and some small print. */
@Composable
internal fun <T> ChoiceDialog(title: String, choices: List<T>, told: (T) -> Pair<String, String>, onClose: () -> Unit, onPick: (T) -> Unit) = CardDialog(title, onClose) {
    Column { choices.forEach { choice -> told(choice).let { (name, about) -> TellRow(name, about, { onPick(choice) }) } } }
}

/** Asks before something that can't be undone. */
@Composable
internal fun SureDialog(title: String, about: String, yes: String, onClose: () -> Unit, onYes: () -> Unit) = CardDialog(title, onClose) {
    Text(about, style = Type.body, color = LocalPalette.current.ink)
    WordButton(yes, Modifier.fillMaxWidth()) { onClose(); onYes() }
    WordButton("Keep", Modifier.fillMaxWidth(), Weight.LINE, onClick = onClose)
}
