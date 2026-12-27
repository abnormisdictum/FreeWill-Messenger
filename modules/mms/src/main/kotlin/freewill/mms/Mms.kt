package freewill.mms

import freewill.contracts.Letter
import freewill.contracts.Offer
import freewill.contracts.Part

/**
 * Reads and writes messages with pictures (MMS) as phone companies pass them on: the format of the Open
 * Mobile Alliance, "MMS Encapsulation Protocol". It only turns bytes into words and back; Android sends them.
 */
class Mms {
    /** What [word] says; null when it isn't about a message that waits. */
    fun offer(word: ByteArray): Offer? = reading {
        val heads = Heads(Bytes(word))
        if (heads.type != OFFER) return null
        val until = heads.one(EXPIRY)?.let { value -> val isTime = value.byte() == 0x80; value.number().let { if (isTime) it else System.currentTimeMillis() / 1000 + it } } ?: 0
        Offer(heads.text(TRANSACTION), heads.text(LOCATION), heads.from(), heads.one(SIZE)?.let(::plain) ?: 0, until, heads.said(SUBJECT))
    }

    /** The message in [content]; null when there is none in it, as when the phone company has it no more. */
    fun letter(content: ByteArray): Letter? = reading {
        val all = Bytes(content)
        val heads = Heads(all)
        if (heads.type != LETTER || !all.hasMore) return null
        Letter(heads.from(), heads.all(TO).map(::address), heads.all(COPY).map(::address), heads.one(DATE)?.number() ?: 0, heads.said(SUBJECT), body(heads, all), heads.text(TRANSACTION))
    }

    /** A message can also be one part alone, without a list of parts. */
    private fun body(heads: Heads, rest: Bytes): List<Part> {
        val kind = readKind(heads.one(CONTENT_TYPE) ?: throw Garbled("It has no type."))
        return if ("multipart" in kind.type) readParts(rest) else listOf(Part(kind.type, rest.rest(), kind.name, kind.charset))
    }

    /** What to send to have [parts] brought to all of [to], under a [transaction] of our own. */
    fun toSend(to: List<String>, parts: List<Part>, transaction: String, report: Boolean): ByteArray = Out().apply {
        byte(TYPE).byte(SENDING).byte(TRANSACTION).text(transaction).byte(VERSION).byte(VERSION_1_2)
        byte(DATE).number(System.currentTimeMillis() / 1000)
        byte(FROM).long(byteArrayOf(0x81.toByte())) // The phone company fills in the number.
        to.forEach { byte(TO).text(if ('@' in it) it else it.filter { sign -> sign.isDigit() || sign in "+*#" } + PHONE) }
        byte(REPORT).byte(if (report) YES else NO)
        val type = Out().short(RELATED).byte(0x8A).text("<smil>").byte(0x89).text("application/smil").toByteArray()
        byte(CONTENT_TYPE).long(type)
        writeParts(parts, this)
    }.toByteArray()

    /** Tells the phone company that the message of [transaction] is here, or it would send word again. */
    fun thanks(transaction: String): ByteArray = Out().byte(TYPE).byte(ANSWER).byte(TRANSACTION).text(transaction).byte(VERSION).byte(VERSION_1_2).byte(STATUS).byte(FETCHED).toByteArray()

    /** Whether the phone company took the message, by what it [said]. When it said nothing, it did. */
    fun isTaken(said: ByteArray?): Boolean = said == null || said.isEmpty() || reading { Heads(Bytes(said)).one(RESPONSE)?.byte() } in listOf(null, OK)

    private inline fun <T> reading(read: () -> T?): T? = try { read() } catch (_: Garbled) { null }

    private fun plain(value: Bytes): Long = value.number()

    /** The heads of a message by their number. The type comes last, and what follows is the body. */
    private inner class Heads(all: Bytes) {
        private val found = mutableListOf<Pair<Int, ByteArray>>()
        val type: Int?

        init {
            while (all.hasMore) {
                if (all.look() < 0x80) { all.text(); all.text(); continue } // a head of the sender's own
                val which = all.byte()
                found += which to if (which in NUMBERS) numberAsIs(all) else all.value().rest()
                if (which == CONTENT_TYPE) break
            }
            type = one(TYPE)?.byte()
        }

        /** A number keeps the byte that says how long it is, as [Bytes.number] reads it. */
        private fun numberAsIs(all: Bytes): ByteArray = if (all.look() >= 0x80) byteArrayOf(all.byte().toByte()) else all.byte().let { size -> byteArrayOf(size.toByte()) + all.take(size).rest() }

        fun all(which: Int) = found.filter { it.first == which }.map { Bytes(it.second) }.filter { it.hasMore }
        fun one(which: Int) = all(which).firstOrNull()
        fun text(which: Int) = one(which)?.text().orEmpty()
        fun said(which: Int) = one(which)?.let(::words).orEmpty()

        /** Without an address there is a mark alone. */
        fun from(): String = one(FROM)?.let { if (it.byte() == 0x80 && it.hasMore) address(if (it.look() in 0..31) it.value() else it) else "" }.orEmpty()
    }

    /** A text that may have its charset before it. */
    private fun words(value: Bytes): String = if (value.look() in 32..127) value.text() else charsetOf(value.number()).let(value::text)

    private fun address(value: Bytes): String = words(value).substringBefore("/TYPE=").trim()

    private companion object {
        const val SENDING = 128
        const val OFFER = 130
        const val ANSWER = 131
        const val LETTER = 132

        const val COPY = 0x82
        const val LOCATION = 0x83
        const val CONTENT_TYPE = 0x84
        const val DATE = 0x85
        const val REPORT = 0x86
        const val EXPIRY = 0x88
        const val FROM = 0x89
        const val TYPE = 0x8C
        const val VERSION = 0x8D
        const val SIZE = 0x8E
        const val RESPONSE = 0x92
        const val STATUS = 0x95
        const val SUBJECT = 0x96
        const val TO = 0x97
        const val TRANSACTION = 0x98
        val NUMBERS = setOf(DATE, SIZE)

        const val VERSION_1_2 = 0x92
        const val FETCHED = 129
        const val OK = 128
        const val YES = 128
        const val NO = 129
        const val PHONE = "/TYPE=PLMN"
    }
}
