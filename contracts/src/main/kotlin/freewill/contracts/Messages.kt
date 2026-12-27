package freewill.contracts

/** How far a message is. An [OFFERED] one still waits at the phone company, which only sent word of it. */
enum class Stage { ARRIVED, OFFERED, FETCHING, SENDING, SENT, DELIVERED, FAILED }

/** Which message: Android keeps plain texts and those with pictures in two lists, each with numbers of its own. */
data class MessageId(val mms: Boolean, val id: Long) {
    override fun toString() = (if (mms) "m" else "s") + id

    companion object {
        fun of(text: String): MessageId? = text.drop(1).toLongOrNull()?.takeIf { text[0] in "ms" }?.let { MessageId(text[0] == 'm', it) }
    }
}

/** A picture or another file in a message, or one that waits to be sent: [where] it is, what [type] it has, and its [name]. */
data class Piece(val where: String, val type: String, val name: String = "") {
    val isPicture get() = type.startsWith("image/")

    /** What to call it where it can't be shown. */
    val word get() = when (type.substringBefore('/')) { "image" -> "Photo"; "video" -> "Video"; "audio" -> "Sound"; else -> if (type.contains("vcard", ignoreCase = true)) "Contact" else "File" }
}

/** One message. [from] is a number, or empty when the person here wrote it. */
data class Message(
    val id: MessageId,
    val thread: Long,
    val from: String,
    val text: String,
    val at: Long,
    val stage: Stage,
    val sim: Int = -1,
    val pieces: List<Piece> = emptyList(),
    val unread: Boolean = false,
) {
    val mine get() = from.isEmpty()

    /** In one line, as in a list. */
    val line get() = text.ifBlank { pieces.firstOrNull()?.word ?: if (stage == Stage.OFFERED || stage == Stage.FETCHING) "Message to download" else "" }
}

/** A conversation with one or several [numbers]. Android calls it by [thread]. */
data class Talk(val thread: Long, val numbers: List<String>, val line: String = "", val at: Long = 0, val unread: Int = 0, val failed: Boolean = false) {
    /** Tells conversations apart also after one was deleted and began anew. */
    val key get() = keyOf(numbers)
    val isGroup get() = numbers.size > 1

    /** Names such as "AIRTEL" send texts, but get none. */
    val canAnswer get() = numbers.isNotEmpty() && numbers.all(::canGetTexts)
}

fun keyOf(numbers: List<String>): String = numbers.map(::endOf).distinct().sorted().joinToString(",")

fun canGetTexts(number: String): Boolean = '@' in number || number.any(Char::isDigit) && number.none(Char::isLetter)

/** What is written to [numbers] but not sent yet, [byLauncher] if LocalAI Launcher wrote it. */
data class Draft(val text: String = "", val pieces: List<Piece> = emptyList(), val byLauncher: Boolean = false, val numbers: List<String> = emptyList()) {
    val isEmpty get() = text.isBlank() && pieces.isEmpty()
}

/** A text that the app sends by itself [at] a time that the person chose. [apart] sends it to each on their own. */
data class Waiting(val id: Int, val numbers: List<String>, val text: String, val at: Long, val sim: Int? = null, val apart: Boolean = true, val byLauncher: Boolean = false)

/** A SIM that can text. [number] is its own one, if the phone knows it. */
data class Sim(val id: Int, val name: String, val number: String = "")

/** A message that a search found, and the conversation it is in. */
data class Found(val message: Message, val talk: Talk)

/** A code to sign in somewhere, which just came in [message]. */
data class Code(val digits: String, val message: Message, val talk: Talk)

/** A time that a message speaks of, in [words] such as "Thursday 18:30". */
data class Meeting(val at: Long, val words: String)
