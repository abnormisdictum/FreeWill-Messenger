package freewill.finding

import freewill.contracts.Found
import freewill.contracts.People
import freewill.contracts.Person
import freewill.contracts.Talk
import freewill.contracts.endOf
import java.text.Normalizer

/** Finds conversations, messages and people by words. It only thinks: it reads nothing itself. */
class Finding {

    /** The conversations with whom [query] names, those with whole words of it first. */
    fun talks(query: String, talks: List<Talk>, people: People): List<Talk> = ranked(query, talks) { talk -> talk.numbers.joinToString(" ") { "${people.name(it)} $it" } }

    /** [found] with the messages first that have the most whole words of [query]; the newest first among equals. */
    fun messages(query: String, found: List<Found>): List<Found> {
        val wanted = wordsOf(query)
        return found.sortedWith(compareBy<Found> { one -> wordsOf(one.message.text).toSet().let { words -> wanted.count { it !in words } } }.thenByDescending { it.message.at })
    }

    /** The people to offer while [query] is typed as the one to write to. */
    fun people(query: String, people: People): List<Person> {
        if (query.isBlank()) return emptyList()
        val digits = query.filter(Char::isDigit).trimStart('0')
        if (digits.length >= 3 && query.none(Char::isLetter)) return people.all.filter { person -> person.numbers.any { digits in it.value.filter(Char::isDigit) } }
        return ranked(query, people.all) { "${it.name} ${it.relation}" }
    }

    /** Whom [said] can mean: the full name before a part of it. What they are to the person here ("my brother") counts too. */
    fun who(said: String, people: People): List<Person> {
        val wanted = simple(said).removePrefix("my ")
        if (wanted.isEmpty()) return emptyList()
        val exact = people.all.filter { simple(it.name) == wanted || simple(it.relation) == wanted }
        return exact.ifEmpty { people.all.filter { " $wanted " in " ${simple(it.name)} " } }.ifEmpty { people(said, people) }
    }

    private fun <T> ranked(query: String, all: List<T>, textOf: (T) -> String): List<T> {
        val wanted = wordsOf(query)
        // The end of a number is the same with a country code and without.
        val number = endOf(query).filter(Char::isDigit).trimStart('0').takeIf { it.length >= 3 && query.none(Char::isLetter) }
        return all.map { it to wordsOf(textOf(it)) }
            .filter { (one, words) -> wanted.isNotEmpty() && wanted.all { word -> words.any { it.startsWith(word) } } || number != null && number in textOf(one).filter(Char::isDigit) }
            .sortedBy { (_, words) -> wanted.count { it !in words } }.map { it.first }
    }

    private fun wordsOf(text: String) = simple(text).split(' ').filter(String::isNotEmpty)

    /** Lower case, without accents and punctuation. */
    private fun simple(text: String): String = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(ACCENTS, "").replace(SIGNS, " ").trim()

    private companion object {
        val ACCENTS = Regex("\\p{M}+")
        val SIGNS = Regex("[^\\p{L}\\p{N}]+")
    }
}
