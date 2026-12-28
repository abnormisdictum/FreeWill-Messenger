package freewill.app

import freewill.contracts.Ability
import freewill.contracts.Draft
import freewill.contracts.Found
import freewill.contracts.Message
import freewill.contracts.MessageId
import freewill.contracts.Outcome
import freewill.contracts.People
import freewill.contracts.Problem
import freewill.contracts.Sim
import freewill.contracts.Span
import freewill.contracts.Talk
import freewill.contracts.Theme
import freewill.contracts.Tool
import freewill.contracts.Waiting
import freewill.contracts.Why
import freewill.contracts.endOf
import freewill.contracts.keyOf
import freewill.security.Security

/** Serves LocalAI Launcher: it checks what may be done, has the modules do it, and notes it. [changed] is told when the screen has something else to show. */
class LauncherDesk(private val modules: Modules, private val post: PostDesk, private val changed: () -> Unit) {

    /** Does what [tool] is for. What the launcher asked is noted either way. */
    fun run(tool: Tool, values: Map<String, String>): Outcome {
        val outcome = try {
            allowed(tool)
            work(tool, values)
        } catch (problem: Problem) {
            Outcome(problem.message, why = problem.why)
        }
        modules.detail("The launcher asked for ${tool.name} with ${values.filterValues { it.isNotEmpty() }.keys}: ${outcome.why ?: "done"}")
        if (tool.ability != Ability.THEME) note(tool, values, outcome)
        return outcome
    }

    private fun allowed(tool: Tool) {
        if (modules.security.use { it.isLocked }) throw Problem("Unlock your phone first.", Why.LOCKED)
        if (tool.ability !in modules.choices().abilities) throw Problem("“${tool.title}” is switched off in FreeWill Messenger.", Why.OFF)
        if (tool.ability != Ability.THEME && !modules.role.use { it.isHeld }) throw Problem("FreeWill Messenger isn’t the app for messages on this phone.", Why.NO_ACCESS)
    }

    private fun work(tool: Tool, values: Map<String, String>): Outcome = when (tool.name) {
        "unread_texts" -> tell(during(Span(0, Long.MAX_VALUE)).filter { it.message.unread }, "There are no unread texts.")
        "read_sms" -> read(values.getValue("person"), span(values), most(values))
        "search_texts" -> search(values.getValue("words"), span(values), most(values))
        "draft_text" -> draft(values)
        "send_sms" -> send(values)
        "send_later" -> sendLater(values)
        "send_group_text" -> sendMany(values)
        "mark_read" -> markRead(values.getValue("talk_id"))
        "delete_text" -> delete(values)
        "set_theme" -> theme(values.getValue("theme"))
        else -> throw Problem("FreeWill Messenger can't do that.")
    }

    // Looking.

    /** [messages] as the launcher may see them. */
    private fun open(messages: List<Message>): List<Found> = Security.forLauncher(messages, modules.texts.use { it.talks() }, modules.choices(), System.currentTimeMillis()) { text -> modules.codes.use { it.isSecret(text) } }

    /** What came and went in [span], with everyone or only in [talks]. */
    private fun during(span: Span, talks: List<Talk>? = null): List<Found> {
        val open = Span(maxOf(span.since, System.currentTimeMillis() - modules.choices().launcherDays * DAY_MS), span.until)
        return open(modules.texts.use { it.during(open, talks?.map(Talk::thread), MOST) })
    }

    private fun daysAgo(days: String) = if (days.isEmpty()) "" else "$days days"

    private fun span(values: Map<String, String>): Span = modules.past.use { it.span(values.getValue("since").ifBlank { daysAgo(values["days"].orEmpty()) }, values.getValue("until"), System.currentTimeMillis()) }

    private fun most(values: Map<String, String>): Int = modules.telling.use { it.most(values.getValue("count"), timed = listOf("since", "until", "days").any { time -> !values[time].isNullOrBlank() }) }

    private fun people(): People = modules.people.use { it.read() }

    private fun tell(found: List<Found>, none: String, most: Int = MOST) = modules.telling.use { it.messages(found, people(), none, most) }

    private fun read(person: String, span: Span, most: Int): Outcome {
        if (person.isBlank()) return tell(during(span), "There are no texts from that time. ${limit()}", most)
        val people = people()
        val meant = meant(person, people)
        if (meant.isEmpty()) return tell(emptyList(), "There is no conversation with anyone called “$person”.")
        val groups = with(meant, span)
        val told = tell(groups.firstOrNull().orEmpty(), "There are no texts with ${modules.telling.use { it.names(meant.flatten(), people) }} from that time. ${limit()}", most)
        val others = groups.drop(1).flatten().map { it.talk }
        return if (others.isEmpty()) told else told.copy(sentence = "${told.sentence}\n“$person” can also be ${modules.telling.use { it.names(others, people) }}. Use the full name for their texts.")
    }

    /** Finds texts that say [words], and those with someone who is called so. */
    private fun search(words: String, span: Span, most: Int): Outcome {
        if (words.isBlank()) throw Problem("Say which words to look for.", Why.BAD_REQUEST)
        val saying = open(modules.texts.use { it.search(words, MOST) }).filter { it.message.at in span }
        val ranked = modules.finding.use { it.messages(words, saying) }
        val named = with(meant(words, people()), span).firstOrNull().orEmpty().reversed()
        return tell((ranked + named).distinctBy { it.message.id }.reversed(), "No text of that time says “$words” or is with someone called so. ${limit()}", most)
    }

    /** The conversations that [said] can mean, the best fitting group first. Hidden ones aren't even named. */
    private fun meant(said: String, people: People): List<List<Talk>> {
        val secret = modules.choices().secret
        val talks = modules.texts.use { it.talks() }.filter { it.key !in secret }
        return modules.finding.use { it.meant(said, talks, people) }
    }

    /** What each group of [talks] has from the time [span], without the groups that have nothing. */
    private fun with(talks: List<List<Talk>>, span: Span): List<List<Found>> = talks.map { during(span, it) }.filter { it.isNotEmpty() }

    private fun limit() = "The user lets you see the last ${modules.choices().launcherDays} days."

    // Writing.

    /** The one number that [said] means, and whose it is. */
    private fun whom(said: String): Pair<String, String> {
        val people = people()
        val lately = modules.texts.use { it.talks() }.mapNotNull { it.numbers.singleOrNull() }
        return modules.telling.use { it.number(said, modules.finding.use { finding -> finding.who(said, people) }, lately) { one, other -> endOf(one) == endOf(other) } }
    }

    private fun words(values: Map<String, String>) = values.getValue("message").ifBlank { throw Problem("The message is empty.", Why.BAD_REQUEST) }

    private fun draft(values: Map<String, String>): Outcome {
        val (number, name) = whom(values.getValue("person"))
        val key = keyOf(listOf(number))
        // The person's own words are never written over.
        if (modules.drafts.use { it.all() }[key]?.byLauncher == false) throw Problem("The user is writing to $name already. That draft stays as it is.", Why.CHANGED)
        modules.drafts.use { it.put(key, Draft(words(values), byLauncher = true, numbers = listOf(number))) }
        changed()
        return Outcome("The draft to $name is in FreeWill Messenger. It isn’t sent.")
    }

    private fun send(values: Map<String, String>): Outcome {
        val (number, name) = whom(values.getValue("person"))
        marked(post.send(listOf(number), words(values), sim = sim(values.getValue("sim"))?.id))
        return Outcome("The text to $name is on its way.")
    }

    private fun sim(said: String): Sim? = if (said.isBlank()) null else modules.sims.use { it.all() }.let { sims ->
        sims.find { it.name.equals(said, ignoreCase = true) } ?: sims.singleOrNull { it.name.contains(said, ignoreCase = true) } ?: throw Problem("The SIMs are ${sims.joinToString(" and ") { it.name }.ifEmpty { "not known" }}.", Why.BAD_REQUEST)
    }

    /** Remembers that the launcher sent these. */
    private fun marked(gone: Gone) {
        gone.ids.forEach { id -> modules.marks.use { it.add(id) } }
        changed()
        gone.problem?.let { throw it }
    }

    private fun sendLater(values: Map<String, String>): Outcome {
        val (number, name) = whom(values.getValue("person"))
        val at = modules.telling.use { it.time(values.getValue("time"), System.currentTimeMillis()) }
        modules.later.use { it.add(Waiting(0, listOf(number), words(values), at, byLauncher = true)) }
        changed()
        return Outcome("The text to $name goes at ${modules.telling.use { it.timeSaid(at) }}, if the phone is on.")
    }

    private fun sendMany(values: Map<String, String>): Outcome {
        val whom = values.getValue("people").split(',').map(String::trim).filter(String::isNotEmpty).map(::whom).distinctBy { endOf(it.first) }
        if (whom.size !in 2..MOST_PEOPLE) throw Problem("Name 2 to $MOST_PEOPLE people.", Why.BAD_REQUEST)
        marked(post.send(whom.map { it.first }, words(values), apart = values.getValue("how") == "alone"))
        return Outcome("The message to ${whom.joinToString { it.second }} is on its way.")
    }

    // Changing.

    private fun markRead(thread: String): Outcome {
        val choices = modules.choices()
        val talk = modules.texts.use { it.talks() }.find { "${it.thread}" == thread && it.key !in choices.secret } ?: throw Problem("There is no such conversation. Look at the unread texts again.", Why.NOT_FOUND)
        modules.texts.use { it.read(talk.thread) }
        modules.alerts.use { it.clear(talk.thread) }
        return Outcome("The texts with ${people().name(talk.numbers)} are marked as read.")
    }

    private fun delete(values: Map<String, String>): Outcome {
        val id = MessageId.of(values.getValue("text_id")) ?: throw Problem("There is no such text.", Why.BAD_REQUEST)
        val one = open(listOfNotNull(modules.texts.use { it.one(id) })).singleOrNull() ?: throw Problem("There is no such text. Read the texts again.", Why.NOT_FOUND)
        // The person said yes to these words, so they have to be the ones in the message.
        val said = values.getValue("text").trim().trimEnd('…', '.')
        if (said.isEmpty() || !one.message.line.startsWith(said, ignoreCase = true)) throw Problem("That text begins otherwise. Read the texts again.", Why.CHANGED)
        modules.texts.use { it.delete(id) }
        return Outcome("The text is deleted.")
    }

    private fun theme(name: String): Outcome {
        modules.settings.use { it.write(it.read().copy(theme = Theme.valueOf(name.uppercase()))) }
        changed()
        return Outcome("FreeWill Messenger has the theme $name now.")
    }

    /** What was said in messages isn't written down again here, only how many the launcher was given. */
    private fun note(tool: Tool, values: Map<String, String>, outcome: Outcome) {
        val told = (outcome.data["texts"] as? List<*>)?.size
        val result = if (outcome.why != null) "Refused: ${outcome.sentence}" else if (tool.looks) (if (told == 1) "Given 1 text" else "Given ${told ?: 0} texts") else if (tool.ability == Ability.DRAFT) outcome.sentence else "After your yes: ${outcome.sentence}"
        try {
            modules.diary.use { it.note(asked(tool, values), result.take(MOST_LETTERS)) }
        } catch (_: Problem) {
            // What was done is done. The launcher must hear so, even when no note of it could be kept.
        }
    }

    private fun asked(tool: Tool, values: Map<String, String>) = when (tool.name) {
        "unread_texts" -> "Looked for unread texts"
        "read_sms" -> "Read texts" + values["person"].orEmpty().let { if (it.isBlank()) "" else " with $it" }
        "search_texts" -> "Looked for “${values["words"]}”"
        "draft_text" -> "Write a draft to ${values["person"]}"
        "send_sms" -> "Send a text to ${values["person"]}"
        "send_later" -> "Send a text to ${values["person"]} at ${values["time"]}"
        "send_group_text" -> "Send a text to ${values["people"]}"
        "mark_read" -> "Mark ${values["talk"]} as read"
        "delete_text" -> "Delete “${values["text"]}”"
        else -> tool.title
    }.take(MOST_LETTERS)

    private companion object {
        const val DAY_MS = 24 * 60 * 60 * 1000L
        const val MOST = 500
        const val MOST_PEOPLE = 20
        const val MOST_LETTERS = 300
    }
}
