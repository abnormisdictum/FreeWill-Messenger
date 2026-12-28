package freewill.drawing

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import freewill.contracts.Event
import freewill.contracts.Number
import freewill.contracts.Person
import freewill.contracts.Sim
import freewill.contracts.View
import freewill.contracts.canGetTexts
import freewill.contracts.keyOf

/** A new message: to whom, what, and when. */
@Composable
internal fun NewPage(view: View, written: Written, on: (Event) -> Unit) {
    var apart by remember(view.start) { mutableStateOf(true) }
    var at by remember(view.start) { mutableStateOf<Long?>(null) }
    var picking by remember { mutableStateOf(false) }
    var chosen by remember(view.start) { mutableStateOf<Sim?>(null) }
    val sim = chosen ?: view.simFor(keyOf(written.numbers))
    SubPage("New message", "Messages", { on(Event.Back) }, {
        To(view, written, on)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Heading("Message")
            if (view.attached.isNotEmpty()) AttachedRow(view.attached, on)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
                AttachButton(on)
                WritingField(written.text, if (sim != null && view.sims.size > 1) "Text with ${sim.name}" else "Text", Modifier.weight(1f)) { written.text = it }
                SimButton(view, sim) { chosen = it }
            }
        }
    }, {
        if (written.numbers.size > 1) Part("To several people") {
            Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(8.dp)) { Option("Each on their own", apart) { apart = true }; Option("As one group", !apart) { apart = false } }
            Small(if (apart) "Nobody sees who else got it." else "Everyone sees the others, and all answers go to all.")
        }
        if (view.attached.isEmpty()) Part("When") {
            Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(8.dp)) { Option("Now", at == null) { at = null }; Option(at?.let { "${dayOf(it)} ${timeOf(it)}" } ?: "Later", at != null, Icons.clock) { picking = true } }
            if (at != null) Small("Your phone has to be on then.")
        }
        if (written.numbers.isNotEmpty() && (written.text.isNotBlank() || view.attached.isNotEmpty())) WordButton(at?.takeIf { view.attached.isEmpty() }?.let { "Send ${dayOf(it).lowercase()} at ${timeOf(it)}" } ?: "Send", Modifier.fillMaxWidth(), icon = Icons.send, tall = 60.dp) {
            val text = written.text.trim()
            written.text = ""
            on(Event.Send(written.numbers, text, sim, apart && written.numbers.size > 1, at.takeIf { view.attached.isEmpty() }))
        }
    })
    if (picking) LaterDialog({ picking = false }) { picking = false; at = it }
}

/** The people it goes to, and a line to find more of them. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun To(view: View, written: Written, on: (Event) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    var query by remember(view.start) { mutableStateOf("") }
    var which by remember { mutableStateOf<Person?>(null) }
    val add = { number: String -> if (keyOf(listOf(number)) !in written.numbers.map { keyOf(listOf(it)) }) written.numbers += number; query = ""; on(Event.FindPeople("")) }
    Heading("To")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { written.numbers.forEach { number -> Someone(view.people.name(number)) { written.numbers -= number } } }
    Field("", query, hint = if (written.numbers.isEmpty()) "Name or number" else "Someone else") { query = it; on(Event.FindPeople(it)) }
    if (query.isNotBlank() && canGetTexts(query) && query.count(Char::isDigit) >= 3) TellRow("Text ${query.trim()}", "", { add(query.trim()) }) { Icon(Icons.plus, null, tint = LocalPalette.current.ink) }
    if (query.isNotBlank()) view.offered.take(MOST_OFFERED).forEach { person -> PersonRow(person, view) { person.numbers.singleOrNull()?.let { add(it.value) } ?: run { which = person } } }
    which?.let { person -> ChoiceDialog("Text ${person.name}", person.numbers.sortedByDescending(Number::main), { it.value to it.label }, { which = null }) { which = null; add(it.value) } }
}

@Composable
private fun PersonRow(person: Person, view: View, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 60.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    Portrait(person.numbers.take(1).map { it.value }, view.people, 44.dp)
    Column {
        Text(person.name, style = Type.strong, color = LocalPalette.current.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Small(person.numbers.singleOrNull()?.let { "${it.label} ${it.value}".trim() } ?: "${person.numbers.size} numbers")
    }
}

/** Someone it goes to. A tap takes them off. */
@Composable
private fun Someone(name: String, onRemove: () -> Unit) = Row(Modifier.heightIn(min = 48.dp).clip(CircleShape).background(LocalPalette.current.tint).clickable(role = Role.Button, onClick = onRemove).semantics { contentDescription = "Take off $name" }.padding(start = 16.dp, end = 14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
    Text(name, style = Type.button, color = LocalPalette.current.ink)
    Box { Icon(Icons.close, null, Modifier.size(18.dp), tint = LocalPalette.current.ink) }
}

private const val MOST_OFFERED = 8
