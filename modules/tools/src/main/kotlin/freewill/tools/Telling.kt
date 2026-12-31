package freewill.tools

import freewill.contracts.Found
import freewill.contracts.Outcome
import freewill.contracts.People
import freewill.contracts.Person
import freewill.contracts.Problem
import freewill.contracts.Talk
import freewill.contracts.Why
import freewill.contracts.canGetTexts
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/** Puts into words and data what the launcher asked for, and understands whom and when it means. It sees only what it is handed. */
class Telling(private val zone: ZoneId = ZoneId.systemDefault()) {

    /** How many messages to tell of when [count] were asked for. Without a number it is a few, or all that fit when a time was [timed]. */
    fun most(count: String, timed: Boolean): Int = count.toIntOrNull()?.coerceIn(1, MOST_MESSAGES) ?: if (timed) MOST_MESSAGES else USUAL_MESSAGES

    /** What to say about the last [most] of the messages [found], the oldest first; [none] when there are none. */
    fun messages(found: List<Found>, people: People, none: String, most: Int = MOST_MESSAGES): Outcome {
        val told = found.takeLast(most.coerceAtMost(MOST_MESSAGES))
        if (told.isEmpty()) return Outcome(none, mapOf("texts" to emptyList<Any>()))
        val whom = told.groupingBy { people.name(it.talk.numbers) }.eachCount().entries.joinToString { (name, count) -> if (count == 1) name else "$name ($count)" }
        val sentence = told.singleOrNull()?.let { "${whose(it, people)}: ${it.message.line.take(MOST_SPOKEN)}" } ?: if (found.size > told.size) "${told.size} of ${found.size} messages: $whom. For more, set count or until." else "${told.size} messages: $whom."
        return Outcome(sentence, mapOf("texts" to told.map { data(it, people) }) + if (found.size > told.size) mapOf("cut" to true) else emptyMap())
    }

    /** With whom [talks] are, a few of them. */
    fun names(talks: List<Talk>, people: People): String = talks.map { people.name(it.numbers) }.distinct().let { all -> all.take(MOST_NAMED).joinToString(" or ") + if (all.size > MOST_NAMED) " or others" else "" }

    private fun whose(one: Found, people: People) = if (one.message.mine) "You to ${people.name(one.talk.numbers)}" else people.name(one.message.from)

    private fun data(one: Found, people: People): Map<String, Any> = mapOf(
        "id" to "${one.message.id}", "talk_id" to "${one.talk.thread}", "talk" to people.name(one.talk.numbers), "from" to if (one.message.mine) "me" else people.name(one.message.from),
        "text" to one.message.line.take(MOST_LETTERS), "at" to Instant.ofEpochMilli(one.message.at).atZone(zone).format(WHEN),
    ) + (if (one.message.pieces.isEmpty()) emptyMap() else mapOf("with" to one.message.pieces.joinToString { it.word.lowercase() })) + if (one.message.unread) mapOf("unread" to true) else emptyMap()

    /**
     * The one number that [said] means, and whose it is. Anything that isn't clear is refused with what to say instead, so that nothing goes to the wrong person.
     * What else is in the contacts is only told to someone who [mayLook].
     */
    fun number(said: String, found: List<Person>, lately: List<String>, mayLook: Boolean, same: (String, String) -> Boolean): Pair<String, String> {
        if (canGetTexts(said) && said.count(Char::isDigit) >= LEAST_DIGITS) return said to said
        val person = found.singleOrNull() ?: throw if (found.isEmpty()) Problem("There is nobody called “$said” in the contacts. Use their number.", Why.NOT_FOUND) else Problem(if (mayLook) "“$said” can be ${found.take(MOST_NAMED).joinToString(" or ") { it.name }}. Use the full name." else "More than one person can be “$said”. Ask the user for the full name.", Why.BAD_REQUEST)
        val number = person.numbers.singleOrNull() ?: person.numbers.find { it.main } ?: lately.firstNotNullOfOrNull { last -> person.numbers.find { same(it.value, last) } }
            ?: person.numbers.filter { it.label.equals("Mobile", ignoreCase = true) }.singleOrNull()
            ?: throw Problem(if (mayLook) "${person.name} has several numbers: ${person.numbers.joinToString { "${it.label} ${it.value}".trim() }}. Use the number." else "“$said” has several numbers. Ask the user for the right one.", Why.BAD_REQUEST)
        return number.value to person.name
    }

    /** The moment [said], which has to be to come. */
    fun time(said: String, now: Long): Long {
        val at = try {
            LocalDateTime.parse(said.trim().replace(' ', 'T')).atZone(zone).toInstant().toEpochMilli()
        } catch (_: DateTimeParseException) {
            throw Problem("Write the time like 2026-12-31 18:00.", Why.BAD_REQUEST)
        }
        if (at <= now || at > now + MOST_AHEAD_MS) throw Problem("That time isn't within the next year.", Why.BAD_REQUEST)
        return at
    }

    fun timeSaid(at: Long): String = Instant.ofEpochMilli(at).atZone(zone).format(WHEN)

    private companion object {
        val WHEN: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        const val MOST_MESSAGES = 40
        const val USUAL_MESSAGES = 10
        const val MOST_SPOKEN = 300
        const val MOST_LETTERS = 1_000
        const val MOST_NAMED = 5
        const val LEAST_DIGITS = 3
        const val MOST_AHEAD_MS = 366 * 24 * 60 * 60 * 1000L
    }
}
