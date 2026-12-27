package freewill.mms

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset

/** The sender wrote something that isn't the format of these messages. */
class Garbled(what: String) : Exception(what)

/** Reads the parts that such messages are made of, one after another. */
internal class Bytes(private val all: ByteArray, private var at: Int = 0, private val end: Int = all.size) {
    val hasMore get() = at < end

    fun byte(): Int = if (hasMore) all[at++].toInt() and 0xFF else throw Garbled("It ends too early.")
    fun look(): Int = if (hasMore) all[at].toInt() and 0xFF else throw Garbled("It ends too early.")

    /** The next [size] bytes as a piece of its own. */
    fun take(size: Int): Bytes {
        if (size < 0 || size > end - at) throw Garbled("It ends too early.")
        return Bytes(all, at, at + size).also { at += size }
    }

    fun rest(): ByteArray = all.copyOfRange(at, end)

    /** A number in groups of seven bits. */
    fun size(): Int {
        var value = 0
        repeat(5) { val next = byte(); value = value shl 7 or (next and 0x7F); if (next < 0x80) return value }
        throw Garbled("A number is too long.")
    }

    /** One value, whatever it means: how it begins says how long it is. */
    fun value(): Bytes = when (look()) {
        in 0..30 -> take(byte())
        31 -> { byte(); take(size()) }
        in 32..127 -> { val from = at; while (byte() != 0) Unit; Bytes(all, from, at) }
        else -> take(1)
    }

    /** Text up to a zero, without the quote sign that may stand before it. */
    fun text(charset: Charset = Charsets.UTF_8): String {
        if (hasMore && (look() == 0x7F || look() == 0x22)) byte()
        val from = at
        while (hasMore && look() != 0) at++
        return String(all, from, at - from, charset).also { if (hasMore) byte() }
    }

    /** A number, in one byte or in as many as the first one says. */
    fun number(): Long = byte().let { first -> if (first >= 0x80) (first and 0x7F).toLong() else take(first).run { var value = 0L; while (hasMore) value = value shl 8 or byte().toLong(); value } }
}

/** Writes such parts. */
internal class Out : ByteArrayOutputStream() {
    fun byte(value: Int) = apply { write(value) }

    /** A number below 128, in one byte. */
    fun short(value: Int) = byte(value or 0x80)
    fun text(text: String) = apply { write(text.toByteArray()); write(0) }
    fun size(value: Int) = apply { listOf(28, 21, 14, 7).filter { value shr it != 0 }.forEach { byte(value shr it and 0x7F or 0x80) }; byte(value and 0x7F) }

    /** [content] with its length before it. */
    fun long(content: ByteArray) = apply { if (content.size <= 30) byte(content.size) else byte(31).size(content.size); write(content) }

    fun number(value: Long) = apply { val bytes = generateSequence(value) { it ushr 8 }.takeWhile { it != 0L }.map { it.toByte() }.toList().ifEmpty { listOf<Byte>(0) }.reversed().toByteArray(); byte(bytes.size); write(bytes) }
}
