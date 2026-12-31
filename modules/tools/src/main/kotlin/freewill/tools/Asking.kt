package freewill.tools

/** Someone to write to: the [number], and the [name] in the contacts, empty if there is none. [sim] is the SIM that is used, where there is a choice. */
data class To(val number: String, val name: String = "", val sim: String? = null)

/**
 * Words the questions that the person answers with yes or no. The first line is the whole question, as it is said aloud.
 * They tell what will really happen: they are made of what the app found, not of what the agent called it.
 */
class Asking {

    // Writing.

    fun draft(to: To, words: String, instead: Boolean) = words(words, "Write a draft to ${whom(to)}") + "\nIt isn’t sent." + if (instead) "\nIt takes the place of the assistant’s draft there." else ""
    fun send(to: To, words: String) = words(words, "Send a text to ${whom(to)}${with(to.sim)}")
    fun sendLater(to: To, words: String, time: String) = words(words, "Send a text to ${whom(to)}, at $time")

    /** Each of [to] is listed below with their number, as there can be many. In one group they all have the same [sim]. */
    fun sendEach(to: List<To>, words: String) = words(words, "Send a text to ${names(to)}, each on their own") + to.joinToString("") { "\n${whom(it)}${with(it.sim)}" }
    fun sendGroup(to: List<To>, words: String, sim: String?) = words(words, "Send a message to ${names(to)}, as one group${with(sim)}") + to.joinToString("") { "\n${whom(it)}" }

    private fun whom(to: To) = if (to.name.isEmpty()) number(to.number) else "${quoted(to.name)}, ${number(to.number)}"
    private fun number(number: String) = if (number.any(Char::isLetter)) quoted(number) else plain(number)
    private fun with(sim: String?) = sim?.let { ", with ${quoted(it)}" }.orEmpty()
    private fun names(to: List<To>) = if (to.size > MOST_NAMED) "the ${to.size} people below" else to.map { if (it.name.isEmpty()) number(it.number) else quoted(it.name) }.let { "${it.dropLast(1).joinToString()} and ${it.last()}" }

    /** The question whether to do [what] with [words], which stand below it when they are long. */
    private fun words(words: String, what: String) = if (fits(words)) "$what: ${quoted(words)}?" else "$what, with the message below?\n${quoted(words, lines = true)}"

    // Changing.

    fun markRead(name: String) = "Mark the texts with ${quoted(name)} as read?"

    /** Whether to delete [words] with the files [with] it, which [name] wrote, or the person here if it is [mine]. */
    fun delete(words: String, name: String, mine: Boolean, time: String, with: List<String>): String {
        val whose = if (mine) "your message to ${quoted(name)}" else "the message from ${quoted(name)}"
        val rest = (if (with.isEmpty()) "" else "\nWith it: ${with.joinToString()}") + "\nTime: $time\nThis can’t be undone."
        return (if (fits(words)) "Delete $whose: ${quoted(words)}?" else "Delete $whose, which is below?\n${quoted(words, lines = true)}") + rest
    }

    // Reading.

    /** Whether everything may be read in one chat. */
    fun readAll() = "Let the assistant read your texts in this chat?"

    /** Whether [tool] may read what it is for this once. */
    fun read(tool: String, values: Map<String, String>) = "Let the assistant " + when (tool) {
        "unread_texts" -> "see your unread texts"
        "read_sms" -> "read your texts" + values["person"].orEmpty().let { if (it.isBlank()) "" else " with ${quoted(it.take(FIRST_LINE))}" }
        "search_texts" -> "search your texts for ${quoted(values["words"].orEmpty().take(FIRST_LINE))}"
        else -> "read this: $tool"
    } + "?"

    private fun fits(words: String) = words.length <= FIRST_LINE && words.none { it == '\n' || it == '\r' }

    companion object {
        private const val FIRST_LINE = 200
        private const val MOST_NAMED = 5

        /** What others wrote, so that it can't look like a part of the question. Only a long text keeps its [lines]. */
        fun quoted(text: String, lines: Boolean = false) = "“" + plain(text, lines).replace('“', '\'').replace('”', '\'') + "”"

        /** [text] without the signs that nobody sees, but that change how the rest is shown. */
        fun plain(text: String, lines: Boolean = false): String = text.map { if (it == '\n' && lines || !isHidden(it)) it else ' ' }.joinToString("").trim()

        private fun isHidden(sign: Char) = sign.isISOControl() || sign in '\u2028'..'\u202e' || sign in '\u2066'..'\u2069'
    }
}
