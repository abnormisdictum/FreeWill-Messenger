package freewill.app

import freewill.contracts.Found
import freewill.contracts.Message
import freewill.contracts.Outcome
import freewill.contracts.People
import freewill.contracts.Problem
import freewill.contracts.Span
import freewill.contracts.Talk
import freewill.contracts.Tool
import freewill.contracts.Why
import freewill.security.Security

/** Plans for the launcher what only looks at messages. [LauncherDesk] has checked before that it may. */
class LauncherReading(private val modules: Modules) {

    /** What [tool] will look for. Whether that makes sense is found out now, but no message is read yet. */
    fun plan(tool: Tool, values: Map<String, String>): Plan = when (tool.name) {
        "unread_texts" -> Plan { tell(during(Span(0, Long.MAX_VALUE)).filter { it.message.unread }, "There are no unread texts.") }
        "read_sms" -> (span(values) to most(values)).let { (span, most) -> Plan { read(values.getValue("person"), span, most) } }
        "search_texts" -> (span(values) to most(values)).let { (span, most) ->
            val words = values.getValue("words").ifBlank { throw Problem("Say which words to look for.", Why.BAD_REQUEST) }
            Plan { search(words, span, most) }
        }
        else -> throw Problem("Hermoder Messenger can't do that.")
    }

    /** [messages] as the launcher may see them. */
    fun open(messages: List<Message>): List<Found> = Security.forLauncher(messages, modules.texts.use { it.talks() }, modules.choices(), System.currentTimeMillis()) { text -> modules.codes.use { it.isSecret(text) } }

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

    private companion object {
        const val DAY_MS = 24 * 60 * 60 * 1000L
        const val MOST = 500
    }
}
