package freewill.contracts

/** A number of a person, and which sort it is, such as Mobile. */
data class Number(val value: String, val label: String = "", val main: Boolean = false)

/** Someone in the phone's contacts, as far as it matters for texting. */
data class Person(val id: Long, val key: String, val name: String, val photo: String = "", val relation: String = "", val numbers: List<Number> = emptyList()) {
    /** What to call them where there is little room. */
    val short get() = name.substringBefore(' ')
}

/** Everyone in the phone's contacts who has a number. */
class People(val all: List<Person> = emptyList()) {
    private val byNumber: Map<String, Person> = all.reversed().flatMap { person -> person.numbers.map { endOf(it.value) to person } }.toMap()

    /** Whose [number] it is. */
    fun who(number: String): Person? = byNumber[endOf(number)]
    fun name(number: String): String = who(number)?.name ?: number
    fun short(number: String): String = who(number)?.short ?: number

    /** "Sam Okafor", or "Sam, Lena" for several. */
    fun name(numbers: List<String>): String = numbers.singleOrNull()?.let(::name) ?: numbers.joinToString { short(it) }.ifEmpty { "Unknown sender" }
}

/** What stays the same of [number] when it is written with its country code or without. Names of senders and short numbers stay whole. */
fun endOf(number: String): String {
    val digits = number.filter(Char::isDigit)
    return if (digits.length < COMPARED || number.any(Char::isLetter)) number.filter { it.isLetterOrDigit() || it in "@." }.lowercase() else digits.takeLast(COMPARED)
}

private const val COMPARED = 9
