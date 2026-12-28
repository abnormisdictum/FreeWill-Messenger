package freewill.contracts

/** What comes from the phone's radio and from Android, for the app to handle, perhaps without any screen. */
sealed interface Signal {
    /** A text came. */
    data class Came(val from: String, val text: String, val at: Long, val sim: Int) : Signal

    /** Word came that a message with pictures waits, written in the format of such messages. */
    class Offered(val word: ByteArray, val sim: Int) : Signal

    /** A part of the text [id] left the phone, or [sent] is false. */
    data class Left(val id: MessageId, val sent: Boolean, val last: Boolean) : Signal

    /** The text [id] reached the other phone. */
    data class Reached(val id: MessageId) : Signal

    /** A message with pictures went, with what the phone company [said] about it. */
    class Posted(val id: MessageId, val sent: Boolean, val said: ByteArray?) : Signal

    /** The message [id] was fetched into the file called [name]. */
    data class Fetched(val id: MessageId, val fetched: Boolean, val name: String, val sim: Int) : Signal

    /** The person turned down a call with [text], or answered from the notification. */
    data class Reply(val numbers: List<String>, val text: String) : Signal

    /** The person tapped "Mark as read" on the notification of [thread]. */
    data class Seen(val thread: Long) : Signal

    /** The person tapped "Copy" on the notification of a code. */
    data class CopyCode(val digits: String) : Signal

    /** It is time to send what waits, or the phone was started. */
    data object Time : Signal
}

/** Whoever handles these: the app itself. [done] is called when all is done, as until then Android keeps the app awake. */
fun interface SignalListener {
    fun on(signal: Signal, done: () -> Unit)
}
