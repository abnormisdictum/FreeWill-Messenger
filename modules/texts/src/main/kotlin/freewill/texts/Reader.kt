package freewill.texts

import android.content.ContentResolver
import android.database.Cursor
import android.net.Uri
import android.provider.Telephony.BaseMmsColumns
import android.provider.Telephony.Mms
import android.provider.Telephony.MmsSms
import android.provider.Telephony.Sms
import android.provider.Telephony.TextBasedSmsColumns
import android.provider.Telephony.ThreadsColumns
import freewill.contracts.Message
import freewill.contracts.MessageId
import freewill.contracts.Piece
import freewill.contracts.Problem
import freewill.contracts.Span
import freewill.contracts.Stage
import freewill.contracts.Talk
import freewill.contracts.Why
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

/** Reads messages and conversations as Android keeps them. */
internal class Reader(private val resolver: ContentResolver) {

    /** All conversations with something in them, the last one first. */
    fun talks(): List<Talk> {
        val numbers = resolver.ask(ADDRESSES, arrayOf("_id", "address")) { it.getLong(0) to it.text(1) }.toMap()
        val unread = unread()
        val last = lastMessages()
        // Android has a line, a time and a mark for failures here too, but changes them whenever anything old is changed or deleted.
        return resolver.ask(TALKS, arrayOf("_id", ThreadsColumns.RECIPIENT_IDS), "${ThreadsColumns.MESSAGE_COUNT}>0") { it.getLong(0) to it.text(1) }.mapNotNull { (thread, whom) ->
            last[thread]?.let { Talk(thread, whom.split(' ').mapNotNull { id -> id.toLongOrNull()?.let(numbers::get) }.filter(String::isNotBlank), it.line, it.at, unread[thread] ?: 0, it.stage == Stage.FAILED) }
        }.sortedByDescending { it.at }
    }

    private fun unread(): Map<Long, Int> = (
        resolver.ask(Sms.CONTENT_URI, arrayOf(Sms.THREAD_ID), "${Sms.READ}=0 AND ${Sms.TYPE}=${Sms.MESSAGE_TYPE_INBOX}") { it.getLong(0) } +
            resolver.ask(Mms.CONTENT_URI, arrayOf(Mms.THREAD_ID), "${Mms.READ}=0 AND ${Mms.MESSAGE_BOX}=${Mms.MESSAGE_BOX_INBOX}") { it.getLong(0) }
        ).groupingBy { it }.eachCount()

    /** The last message of each conversation, the same one that stands at its end. */
    private fun lastMessages(): Map<Long, Message> {
        val texts = lastIds(Sms.CONTENT_URI, Sms.DATE, SHOWN_TEXTS)
        val letters = lastIds(Mms.CONTENT_URI, Mms.DATE, SHOWN_LETTERS)
        val all = sms("_id IN (${texts.joinToString()})", texts.size) + bare("_id IN (${letters.joinToString()})", letters.size)
        return all.groupBy { it.thread }.mapValues { (_, two) -> two.maxWith(ORDER) }
    }

    /** The number of the last message in each conversation, among those of [where] that are [shown]. */
    private fun lastIds(where: Uri, date: String, shown: String): List<Long> =
        resolver.ask(where, arrayOf("_id", "thread_id"), shown, order = "$date DESC, _id DESC") { it.getLong(0) to it.getLong(1) }.distinctBy { it.second }.map { it.first }

    /** The last [most] messages of [thread], the oldest first. */
    fun messages(thread: Long, most: Int): List<Message> = find("thread_id=$thread", "thread_id=$thread", most)

    /** The last [most] messages that came or went in [span], in the conversations [threads] or in all; the oldest first. */
    fun during(span: Span, threads: List<Long>?, most: Int): List<Message> {
        val where = threads?.let { "thread_id IN (${it.joinToString()}) AND " }.orEmpty()
        // Android keeps the time of messages with pictures in seconds.
        return find("$where${Sms.DATE} BETWEEN ${span.since} AND ${span.until}", "$where${Mms.DATE} BETWEEN ${span.since / 1000} AND ${span.until / 1000}", most).filter { it.at in span }
    }

    /** The last [most] messages with [words] in them, the oldest first. */
    fun search(words: String, most: Int): List<Message> {
        val like = arrayOf("%" + words.replace(Regex("[\\\\%_]")) { "\\" + it.value } + "%")
        val letters = resolver.ask(PARTS, arrayOf(Mms.Part.MSG_ID), "${Mms.Part.CONTENT_TYPE}='text/plain' AND ${Mms.Part.TEXT} LIKE ? ESCAPE '\\'", like, "_id DESC LIMIT $most") { it.getLong(0) }
        return (sms("${Sms.BODY} LIKE ? ESCAPE '\\'", most, like) + mms("_id IN (${letters.joinToString()})", most)).sortedBy { it.at }.takeLast(most)
    }

    fun one(id: MessageId): Message? = (if (id.mms) mms("_id=${id.id}", 1) else sms("_id=${id.id}", 1)).firstOrNull()

    private fun find(sms: String, mms: String, most: Int) = (sms(sms, most) + mms(mms, most)).sortedWith(ORDER).takeLast(most)

    private fun sms(which: String, most: Int, values: Array<String>? = null): List<Message> = resolver.ask(
        Sms.CONTENT_URI, arrayOf("_id", Sms.THREAD_ID, Sms.ADDRESS, Sms.BODY, Sms.DATE, Sms.TYPE, Sms.STATUS, Sms.SUBSCRIPTION_ID, Sms.READ), "($which) AND $SHOWN_TEXTS", values, "${Sms.DATE} DESC LIMIT $most",
    ) { row ->
        val came = row.getInt(5) == Sms.MESSAGE_TYPE_INBOX
        val stage = when (row.getInt(5)) {
            Sms.MESSAGE_TYPE_INBOX -> Stage.ARRIVED
            Sms.MESSAGE_TYPE_OUTBOX, Sms.MESSAGE_TYPE_QUEUED -> Stage.SENDING
            Sms.MESSAGE_TYPE_FAILED -> Stage.FAILED
            else -> if (row.getInt(6) == TextBasedSmsColumns.STATUS_COMPLETE) Stage.DELIVERED else Stage.SENT
        }
        Message(MessageId(false, row.getLong(0)), row.getLong(1), if (came) row.text(2).ifEmpty { UNKNOWN } else "", row.text(3), row.getLong(4), stage, row.getInt(7), unread = came && row.getInt(8) == 0)
    }

    private fun mms(which: String, most: Int): List<Message> = bare(which, most).map { if (it.mine) it else it.copy(from = senderOf(it.id.id)) }

    /** Messages with pictures, without who sent them: that takes a question for each. */
    private fun bare(which: String, most: Int): List<Message> {
        val bare = resolver.ask(
            Mms.CONTENT_URI, arrayOf("_id", Mms.THREAD_ID, Mms.SUBJECT, Mms.DATE, Mms.MESSAGE_BOX, Mms.MESSAGE_TYPE, Mms.STATUS, Mms.SUBSCRIPTION_ID, Mms.READ), "($which) AND $SHOWN_LETTERS", order = "${Mms.DATE} DESC LIMIT $most",
        ) { row ->
            val came = row.getInt(4) == Mms.MESSAGE_BOX_INBOX
            val stage = when {
                row.getInt(5) == OFFER -> if (row.getInt(6) == FETCHING) Stage.FETCHING else Stage.OFFERED
                came -> Stage.ARRIVED
                row.getInt(4) == Mms.MESSAGE_BOX_OUTBOX -> Stage.SENDING
                row.getInt(4) == Mms.MESSAGE_BOX_FAILED -> Stage.FAILED
                else -> Stage.SENT
            }
            Message(MessageId(true, row.getLong(0)), row.getLong(1), if (came) UNKNOWN else "", asSaid(row.text(2)), row.getLong(3) * 1000, stage, row.getInt(7), unread = came && row.getInt(8) == 0)
        }
        val parts = parts(bare.map { it.id.id })
        return bare.map { message -> filled(message, parts[message.id.id].orEmpty()) }
    }

    /** A part as Android keeps it: words, or a file. */
    private class Row(val letter: Long, val piece: Piece, val text: String?)

    private fun parts(letters: List<Long>): Map<Long, List<Row>> = if (letters.isEmpty()) emptyMap() else resolver.ask(PARTS, arrayOf(Mms.Part.MSG_ID, "_id", Mms.Part.CONTENT_TYPE, Mms.Part.TEXT, Mms.Part.CONTENT_LOCATION, Mms.Part.NAME), "${Mms.Part.MSG_ID} IN (${letters.joinToString()})") { row ->
        val type = row.text(2)
        Row(row.getLong(0), Piece("$PARTS/${row.getLong(1)}", type, row.text(4).ifEmpty { row.text(5) }), if (type == "text/plain") row.text(3) else null)
    }.filter { it.piece.type != "application/smil" }.groupBy { it.letter }

    private fun filled(message: Message, parts: List<Row>) = message.copy(
        text = (listOf(message.text) + parts.mapNotNull { it.text }).filter(String::isNotBlank).joinToString("\n"),
        pieces = parts.filter { it.text == null }.map { it.piece },
    )

    private fun senderOf(letter: Long): String = resolver.ask(addressesOf(letter), arrayOf(Mms.Addr.ADDRESS), "${Mms.Addr.TYPE}=$FROM") { it.text(0) }.firstOrNull { it.isNotBlank() && it != "insert-address-token" } ?: UNKNOWN
}

/** Every row of [where] for which [which] holds, as [read] makes it. */
internal fun <T : Any> ContentResolver.ask(where: Uri, columns: Array<String>, which: String? = null, values: Array<String>? = null, order: String? = null, read: (Cursor) -> T): List<T> = try {
    query(where, columns, which, values, order)?.use { row -> buildList { while (row.moveToNext()) add(read(row)) } }.orEmpty()
} catch (refused: SecurityException) {
    throw Problem("Hermoder Messenger may not see your messages yet.", Why.NO_ACCESS, refused)
}

private fun Cursor.text(column: Int) = getString(column).orEmpty()

/** Android keeps a subject as one letter for each byte of it. This makes the words of that again, and leaves other texts as they are. */
internal fun asSaid(kept: String): String = if (kept.all { it.code < 0x80 } || kept.any { it.code > 0xFF }) kept else try {
    Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(kept.toByteArray(Charsets.ISO_8859_1))).toString()
} catch (_: CharacterCodingException) {
    kept
}

internal fun asKept(said: String): String = String(said.toByteArray(), Charsets.ISO_8859_1)

internal val PARTS: Uri = Uri.parse("content://mms/part")
internal fun addressesOf(letter: Long): Uri = Uri.parse("content://mms/$letter/addr")
private val TALKS: Uri = MmsSms.CONTENT_CONVERSATIONS_URI.buildUpon().appendQueryParameter("simple", "true").build()
private val ADDRESSES: Uri = Uri.parse("content://mms-sms/canonical-addresses")

/** The kinds of message with pictures, and of the addresses in them, by the numbers of their format. */
internal const val SENDING = 128
internal const val OFFER = 130
internal const val LETTER = 132
internal const val FROM = 137
internal const val TO = 151
internal const val COPY = 130

/** The mark on a message that is being fetched. */
internal const val FETCHING = 129
internal const val UNKNOWN = "Unknown"

/** Drafts and mere reports aren't shown. */
private const val SHOWN_TEXTS = "${Sms.TYPE}!=${Sms.MESSAGE_TYPE_DRAFT}"
private const val SHOWN_LETTERS = "${Mms.MESSAGE_BOX}!=${Mms.MESSAGE_BOX_DRAFTS} AND ${Mms.MESSAGE_TYPE} IN ($SENDING,$OFFER,$LETTER)"

/** How messages stand in a conversation. */
private val ORDER = compareBy<Message>({ it.at }, { it.id.id })
