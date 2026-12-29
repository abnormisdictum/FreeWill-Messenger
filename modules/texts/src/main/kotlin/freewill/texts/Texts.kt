package freewill.texts

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Telephony.Mms
import android.provider.Telephony.MmsSms
import android.provider.Telephony.Sms
import android.provider.Telephony.Threads
import freewill.contracts.Letter
import freewill.contracts.Message
import freewill.contracts.MessageId
import freewill.contracts.Offer
import freewill.contracts.Part
import freewill.contracts.Problem
import freewill.contracts.Span
import freewill.contracts.Stage
import freewill.contracts.Talk
import java.io.IOException

/** Android's own storage for messages, which every app for texts shares. Nothing is copied out of it. */
class Texts(private val context: Context) {
    private val resolver = context.contentResolver
    private val reader = Reader(resolver)

    fun talks(): List<Talk> = reader.talks()
    fun messages(thread: Long, most: Int): List<Message> = reader.messages(thread, most)
    fun during(span: Span, threads: List<Long>?, most: Int): List<Message> = reader.during(span, threads, most)
    fun search(words: String, most: Int): List<Message> = reader.search(words, most)
    fun one(id: MessageId): Message? = reader.one(id)

    /** Android's number for the conversation with [numbers], which it begins if there is none. */
    fun threadFor(numbers: List<String>): Long = Threads.getOrCreateThreadId(context, numbers.toSet())

    /** Calls [changed] whenever a message comes, goes or changes, by whomever. */
    fun watch(changed: () -> Unit) = resolver.registerContentObserver(MmsSms.CONTENT_URI, true, object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = changed()
    })

    /** Writes down a text that came. */
    fun came(from: String, text: String, sent: Long, sim: Int): MessageId = put(from, text, sim, ContentValues().apply {
        put(Sms.TYPE, Sms.MESSAGE_TYPE_INBOX)
        put(Sms.DATE_SENT, sent)
        put(Sms.READ, 0)
        put(Sms.SEEN, 0)
    })

    /** Writes down a text that is about to go. */
    fun going(to: String, text: String, sim: Int, report: Boolean): MessageId = put(to, text, sim, ContentValues().apply {
        put(Sms.TYPE, Sms.MESSAGE_TYPE_OUTBOX)
        put(Sms.STATUS, if (report) Sms.STATUS_PENDING else Sms.STATUS_NONE)
        put(Sms.READ, 1)
        put(Sms.SEEN, 1)
    })

    private fun put(number: String, text: String, sim: Int, more: ContentValues): MessageId = MessageId(false, insert(Sms.CONTENT_URI, more.apply {
        put(Sms.ADDRESS, number)
        put(Sms.THREAD_ID, threadFor(listOf(number)))
        put(Sms.BODY, text)
        put(Sms.DATE, System.currentTimeMillis())
        put(Sms.SUBSCRIPTION_ID, sim)
    }))

    /** Writes down how far a message is that goes, or that is being fetched. */
    fun stage(id: MessageId, stage: Stage) {
        val values = ContentValues().apply {
            when (stage) {
                Stage.DELIVERED -> put(Sms.STATUS, Sms.STATUS_COMPLETE)
                Stage.OFFERED -> put(Mms.STATUS, 0)
                Stage.FETCHING -> put(Mms.STATUS, FETCHING)
                else -> put(if (id.mms) Mms.MESSAGE_BOX else Sms.TYPE, BOXES.getValue(stage))
            }
        }
        resolver.update(whereIs(id), values, null, null)
    }

    /** Writes down that a message waits at the phone company; null when that is known already, as word of it can come twice. */
    fun offered(offer: Offer, sim: Int): MessageId? {
        if (resolver.ask(Mms.CONTENT_URI, arrayOf("_id"), "${Mms.CONTENT_LOCATION}=? AND ${Mms.TRANSACTION_ID}=?", arrayOf(offer.location, offer.transaction)) { it.getLong(0) }.isNotEmpty()) return null
        val from = offer.from.ifEmpty { UNKNOWN }
        val letter = letter(threadFor(listOf(from)), OFFER, Mms.MESSAGE_BOX_INBOX, sim, System.currentTimeMillis() / 1000) {
            put(Mms.SUBJECT, asKept(offer.subject))
            put(Mms.CONTENT_LOCATION, offer.location)
            put(Mms.TRANSACTION_ID, offer.transaction)
            put(Mms.EXPIRY, offer.until)
            put(Mms.MESSAGE_SIZE, offer.size)
            put(Mms.READ, 0)
            put(Mms.SEEN, 0)
        }
        address(letter, from, FROM)
        return MessageId(true, letter)
    }

    /** Where the message [id] waits, and the mark that the phone company gave it. */
    fun placeOf(id: MessageId): Pair<String, String> = resolver.ask(whereIs(id), arrayOf(Mms.CONTENT_LOCATION, Mms.TRANSACTION_ID)) { it.getString(0).orEmpty() to it.getString(1).orEmpty() }.firstOrNull() ?: throw Problem("That message is gone.")

    /** Puts the [letter] that was fetched in the place of its [offer]. The conversation is with [numbers]. */
    fun fetched(offer: MessageId, letter: Letter, numbers: List<String>, sim: Int): MessageId {
        val (location, transaction) = placeOf(offer)
        val id = letter(threadFor(numbers), LETTER, Mms.MESSAGE_BOX_INBOX, sim, System.currentTimeMillis() / 1000) {
            put(Mms.SUBJECT, asKept(letter.subject))
            put(Mms.DATE_SENT, letter.at)
            // Word of the same message can come once more.
            put(Mms.CONTENT_LOCATION, location)
            put(Mms.TRANSACTION_ID, transaction)
            put(Mms.READ, 0)
            put(Mms.SEEN, 0)
        }
        address(id, letter.from.ifEmpty { UNKNOWN }, FROM)
        letter.to.forEach { address(id, it, TO) }
        letter.copies.forEach { address(id, it, COPY) }
        letter.parts.forEach { part(id, it) }
        delete(offer)
        return MessageId(true, id)
    }

    /** Writes down a message with pictures that is about to go. */
    fun going(to: List<String>, parts: List<Part>, transaction: String, sim: Int): MessageId {
        val id = letter(threadFor(to), SENDING, Mms.MESSAGE_BOX_OUTBOX, sim, System.currentTimeMillis() / 1000) {
            put(Mms.TRANSACTION_ID, transaction)
            put(Mms.READ, 1)
            put(Mms.SEEN, 1)
        }
        to.forEach { address(id, it, TO) }
        parts.forEach { part(id, it) }
        return MessageId(true, id)
    }

    /** What the message [id] consists of, to send it again, and to whom it goes. */
    fun again(id: MessageId): Pair<List<String>, List<Part>> {
        val message = one(id) ?: throw Problem("That message is gone.")
        val to = resolver.ask(addressesOf(id.id), arrayOf(Mms.Addr.ADDRESS), "${Mms.Addr.TYPE}=$TO") { it.getString(0) }
        val text = listOf(Part("text/plain", message.text.toByteArray())).filter { message.text.isNotBlank() }
        return to to text + message.pieces.map { Part(it.type, resolver.openInputStream(Uri.parse(it.where))!!.use { from -> from.readBytes() }, it.name) }
    }

    private fun letter(thread: Long, type: Int, box: Int, sim: Int, at: Long, more: ContentValues.() -> Unit): Long = insert(Mms.CONTENT_URI, ContentValues().apply {
        put(Mms.THREAD_ID, thread)
        put(Mms.MESSAGE_TYPE, type)
        put(Mms.MESSAGE_BOX, box)
        put(Mms.DATE, at)
        put(Mms.SUBSCRIPTION_ID, sim)
        put(Mms.MMS_VERSION, VERSION)
        put(Mms.CONTENT_TYPE, "application/vnd.wap.multipart.related")
        put(Mms.SUBJECT_CHARSET, UTF_8)
        more()
    })

    private fun address(letter: Long, number: String, type: Int) { insert(addressesOf(letter), ContentValues().apply { put(Mms.Addr.ADDRESS, number); put(Mms.Addr.TYPE, type); put(Mms.Addr.CHARSET, UTF_8) }) }

    /** Words are kept in the list itself, everything else as a file of its own. */
    private fun part(letter: Long, part: Part) {
        val place = Uri.parse("content://mms/$letter/part")
        val id = insert(place, ContentValues().apply {
            put(Mms.Part.CONTENT_TYPE, part.type)
            put(Mms.Part.CONTENT_LOCATION, part.name)
            put(Mms.Part.NAME, part.name)
            if (part.isText) { put(Mms.Part.CHARSET, UTF_8); put(Mms.Part.TEXT, part.text) }
        })
        if (part.isText) return
        try {
            resolver.openOutputStream(ContentUris.withAppendedId(PARTS, id))!!.use { it.write(part.content) }
        } catch (full: IOException) {
            throw Problem("A picture couldn't be kept. Is the phone full?", cause = full)
        }
    }

    private fun insert(where: Uri, values: ContentValues): Long = resolver.insert(where, values)?.lastPathSegment?.toLongOrNull() ?: throw Problem("Android didn't keep that. Is Hermoder Messenger still your app for messages?")

    /** Marks everything in [thread] as read. */
    fun read(thread: Long) {
        val values = ContentValues().apply { put("read", 1); put("seen", 1) }
        listOf(Sms.CONTENT_URI, Mms.CONTENT_URI).forEach { resolver.update(it, values, "thread_id=$thread AND read=0", null) }
    }

    fun delete(id: MessageId) { resolver.delete(whereIs(id), null, null) }
    fun deleteAll(thread: Long) { resolver.delete(ContentUris.withAppendedId(Threads.CONTENT_URI, thread), null, null) }

    /** What was on its way when the phone went off never got there, and what was being fetched can be asked for again. */
    fun giveUp(before: Long) {
        resolver.update(Sms.CONTENT_URI, ContentValues().apply { put(Sms.TYPE, Sms.MESSAGE_TYPE_FAILED) }, "${Sms.TYPE}=${Sms.MESSAGE_TYPE_OUTBOX} AND ${Sms.DATE}<$before", null)
        resolver.update(Mms.CONTENT_URI, ContentValues().apply { put(Mms.MESSAGE_BOX, Mms.MESSAGE_BOX_FAILED) }, "${Mms.MESSAGE_BOX}=${Mms.MESSAGE_BOX_OUTBOX} AND ${Mms.DATE}<${before / 1000}", null)
        resolver.update(Mms.CONTENT_URI, ContentValues().apply { put(Mms.STATUS, 0) }, "${Mms.MESSAGE_TYPE}=$OFFER AND ${Mms.STATUS}=$FETCHING AND ${Mms.DATE}<${before / 1000}", null)
    }

    private fun whereIs(id: MessageId): Uri = ContentUris.withAppendedId(if (id.mms) Mms.CONTENT_URI else Sms.CONTENT_URI, id.id)

    private companion object {
        const val VERSION = 18
        const val UTF_8 = 106
        val BOXES = mapOf(Stage.SENDING to Sms.MESSAGE_TYPE_OUTBOX, Stage.SENT to Sms.MESSAGE_TYPE_SENT, Stage.FAILED to Sms.MESSAGE_TYPE_FAILED)
    }
}
