package freewill.drawing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import freewill.contracts.Ability
import freewill.contracts.AskToRead
import freewill.contracts.Event
import freewill.contracts.Page
import freewill.contracts.View

/** What Alfodr Launcher may do here. Everything is off until it is switched on. */
@Composable
internal fun LauncherPage(view: View, on: (Event) -> Unit) {
    val choices = view.choices
    val ability = @Composable { which: Ability, title: String, about: String, yes: Boolean ->
        SwitchRow(title, about, which in choices.abilities, forLauncher = true, note = if (yes) "After your yes" else "") { on(Event.Choose(choices.copy(abilities = if (it) choices.abilities + which else choices.abilities - which))) }
    }
    SubPage("What the launcher may do", "Back", { on(Event.Back) }, {
        Small("What is off here is never named to your agent, so it can’t ask for it. What it may read goes to the AI that you chose in the launcher.")
        SwitchRow("Let AI use this app", "One switch for everything here", choices.forLauncher, forLauncher = true) { on(Event.Choose(choices.copy(forLauncher = it))) }
        if (!choices.forLauncher) {
            Text("The launcher can’t do or see anything here. Your choices are kept for when you switch it on again.", style = Type.strong, color = LocalPalette.current.launcher)
            return@SubPage
        }
        Part("Look") {
            ability(Ability.UNREAD, "See unread texts", "Who wrote, and what", false)
            ability(Ability.READ, "Read and search texts", "Older ones too, as far back as you choose below", false)
        }
        Part("Do") {
            ability(Ability.DRAFT, "Write drafts", "Put words in the message box. You press Send", true)
            ability(Ability.SEND, "Send texts", "To one person, now or later", true)
            ability(Ability.SEND_MANY, "Send to several people", "Also to groups", true)
            ability(Ability.MARK, "Mark as read", "After it read them to you", true)
            ability(Ability.DELETE, "Delete texts", "Single ones, never a whole conversation", true)
        }
        Part("Theme") { ability(Ability.THEME, "Change the theme", "So that all your apps can match the launcher", false) }
    }, {
        if (choices.forLauncher) {
            DropDown("How far back it may look", DAYS[choices.launcherDays] ?: "Last ${choices.launcherDays} days", DAYS.values.toList()) { on(Event.Choose(choices.copy(launcherDays = DAYS.keys.elementAt(it)))) }
            DropDown("Ask me before the assistant reads", ASKING.getValue(choices.askToRead), ASKING.values.toList()) { on(Event.Choose(choices.copy(askToRead = ASKING.keys.elementAt(it)))) }
            Small("Before it writes, sends, marks or deletes something, you are always asked.")
        }
        TellRow("Hidden conversations", view.talks.orEmpty().filter { it.key in choices.secret }.joinToString { view.people.name(it.numbers) }.ifEmpty { "None" }, { on(Event.Go(Page.SECRET)) })
        TellRow("What it did", "", { on(Event.Go(Page.DEEDS)) })
        Small("Login codes and hidden conversations are never given to the launcher, whatever is on here. Only while your phone is unlocked, and only Alfodr Launcher. The launcher’s own “Read texts” sees everything, so switch that off too.")
    }, { Icon(Icons.wave, null, Modifier.size(40.dp), tint = LocalPalette.current.launcher) })
}

/** How far back the launcher may look, in days and in words. */
private val DAYS = mapOf(1 to "Last day", 7 to "Last 7 days", 30 to "Last 30 days", 90 to "Last 90 days", 365 to "Last year")

private val ASKING = mapOf(AskToRead.EACH_TIME to "Every time", AskToRead.ONCE_PER_CHAT to "Once per chat", AskToRead.NEVER to "Never")

/** The conversations, each with a switch that keeps it from the launcher. */
@Composable
internal fun SecretPage(view: View, on: (Event) -> Unit) = SubPage("Hidden conversations", "What the launcher may do", { on(Event.Back) }, {
    Small("What is on here is hidden from the launcher. It isn’t told that something is hidden.")
    Column { view.talks.orEmpty().forEach { talk -> SwitchRow(view.people.name(talk.numbers), on = talk.key in view.choices.secret, forLauncher = true) { on(Event.Choose(view.choices.copy(secret = if (it) view.choices.secret + talk.key else view.choices.secret - talk.key))) } } }
})

/** What the launcher did here lately, day by day. */
@Composable
internal fun DeedsPage(view: View, on: (Event) -> Unit) = SubPage("What it did", "What the launcher may do", { on(Event.Back) }, {
    if (view.deeds.isEmpty()) Small("Nothing yet.")
    view.deeds.reversed().groupBy { dayOf(it.at) }.forEach { (day, deeds) ->
        Part(day) {
            deeds.forEach { deed ->
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), Arrangement.spacedBy(16.dp)) {
                    Small(timeOf(deed.at))
                    Column { Text(deed.what, style = Type.strong, color = LocalPalette.current.ink); Small(deed.result) }
                }
                Line()
            }
        }
    }
    Small("Kept on this phone for 30 days. No other app can read it.")
    if (view.deeds.isNotEmpty()) WordButton("Clear this list", Modifier.fillMaxWidth(), Weight.LINE) { on(Event.ClearDeeds) }
}, mark = { Icon(Icons.wave, null, Modifier.size(40.dp), tint = LocalPalette.current.launcher) })
