package freewill.drawing

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import freewill.contracts.Choices
import freewill.contracts.Event
import freewill.contracts.View

/** What holds for one conversation alone. */
@Composable
internal fun AboutPage(view: View, on: (Event) -> Unit) {
    val talk = view.talk ?: return
    val (choices, key) = view.choices to talk.key
    val choose = { new: Choices -> on(Event.Choose(new)) }
    var deleting by remember { mutableStateOf(false) }
    SubPage(view.people.name(talk.numbers), "Conversation", { on(Event.Back) }, {
        Part(if (talk.isGroup) "People" else "Number") {
            talk.numbers.forEach { number ->
                val person = view.people.who(number)
                TellRow(person?.name ?: number, if (person == null) "Not in your contacts" else listOf(person.relation, number).filter(String::isNotEmpty).joinToString(), { on(Event.ShowPerson(number)) })
            }
        }
        SwitchRow("Without a sound", "New messages still show as notifications", key in choices.quiet) { choose(choices.copy(quiet = if (it) choices.quiet + key else choices.quiet - key)) }
        SwitchRow("Hide from the launcher", "It never hears of this conversation", key in choices.secret, forLauncher = true) { choose(choices.copy(secret = if (it) choices.secret + key else choices.secret - key)) }
        if (view.sims.size > 1) DropDown("SIM for this conversation", view.sims.find { it.id == choices.sims[key] }?.name ?: usual(view), listOf(usual(view)) + view.sims.map { it.name }) { index ->
            choose(choices.copy(sims = if (index == 0) choices.sims - key else choices.sims + (key to view.sims[index - 1].id)))
        }
    }, {
        talk.numbers.singleOrNull()?.let { number -> WordButton(if (view.blocked) "Unblock" else "Block", Modifier.fillMaxWidth(), Weight.LINE, Icons.block) { on(Event.Block(number, !view.blocked)) } }
        WordButton("Delete conversation", Modifier.fillMaxWidth(), Weight.LINE, Icons.bin, 52.dp) { deleting = true }
    })
    if (deleting) DeleteTalkDialog(talk, view, { deleting = false }, on)
}

private fun usual(view: View) = "As set in Android: ${view.usualSim?.name ?: "none chosen"}"
