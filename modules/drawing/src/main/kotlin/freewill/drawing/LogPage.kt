package freewill.drawing

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import freewill.contracts.Event
import freewill.contracts.View

/** What the app noted about itself, to read and to share when something fails. */
@Composable
internal fun LogPage(view: View, on: (Event) -> Unit) = SubPage("Debug log", "Settings", { on(Event.Back) }, {
    Small("When something fails, share this log with whoever helps you. It stays on this phone until you do.")
    SwitchRow("Verbose", "Also note every step. Turn it on, make it fail again, then share the log", view.choices.verbose) { on(Event.Choose(view.choices.copy(verbose = it))) }
    WordButton("Share the log", Modifier.fillMaxWidth()) { on(Event.ShareLog) }
    WordButton("Clear it", Modifier.fillMaxWidth(), Weight.LINE) { on(Event.ClearLog) }
}, {
    Small("What you write, names and phone numbers aren’t noted, but an error can hold a name or a few words. The newest lines are here to check:")
    Text(view.log.ifEmpty { "Nothing yet." }, style = Type.small.copy(fontFamily = FontFamily.Monospace), color = LocalPalette.current.ink)
})
