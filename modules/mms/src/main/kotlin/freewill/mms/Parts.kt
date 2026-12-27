package freewill.mms

import freewill.contracts.Part
import java.nio.charset.Charset

/** A content type, with what is said about it. */
internal class Kind(val type: String, val name: String, val charset: Charset)

internal fun readKind(value: Bytes): Kind {
    val type = if (value.look() >= 0x80) KNOWN[value.byte() and 0x7F] ?: OTHER else value.text().lowercase()
    var (name, charset) = "" to Charsets.UTF_8
    while (value.hasMore) {
        val which = if (value.look() >= 0x80) value.byte() else { value.text(); 0 }
        val said = value.value()
        when (which) {
            CHARSET -> charset = if (said.look() in 32..127) named(said.text()) else charsetOf(said.number())
            NAME, NAME_NEW, FILE_NAME, FILE_NAME_NEW -> name = said.text()
        }
    }
    return Kind(type, name, charset)
}

/** The parts in the body of a message. One that is a set of parts itself is opened too. */
internal fun readParts(body: Bytes, depth: Int = 0): List<Part> {
    if (depth > MOST_DEEP) return emptyList()
    return List(body.size().coerceAtMost(MOST_PARTS)) { if (body.hasMore) readPart(body, depth) else emptyList() }.flatten()
}

private fun readPart(body: Bytes, depth: Int): List<Part> {
    val (headSize, size) = body.size() to body.size()
    val head = body.take(headSize)
    val content = body.take(size)
    val kind = readKind(typeOf(head))
    if (kind.type.startsWith("application/vnd.wap.multipart") || kind.type.startsWith("multipart/")) return readParts(content, depth + 1)
    val named = kind.name.ifEmpty { nameIn(head) }
    return listOf(Part(kind.type, content.rest(), named, kind.charset))
}

/** The type stands first: in one byte, as a text, or with its length before it. */
internal fun typeOf(head: Bytes): Bytes = head.value()

/** What a part is called in the rest of its head. */
private fun nameIn(head: Bytes): String {
    var name = ""
    while (head.hasMore) {
        val which = if (head.look() >= 0x80) head.byte() else { head.text(); 0 }
        if (!head.hasMore) break
        val said = head.value()
        if (which == LOCATION) name = said.text()
    }
    return name
}

/** [parts] as the body of a message, with a page before them that says how to show them. */
internal fun writeParts(parts: List<Part>, out: Out) {
    val named = parts.mapIndexed { at, part -> "part$at${part.name.substringAfterLast('.', "").filter(Char::isLetterOrDigit).take(5).let { if (it.isEmpty()) "" else ".$it" }}" to part }
    out.size(named.size + 1)
    writePart("smil.xml", "smil", Part("application/smil", page(named).toByteArray()), out)
    named.forEach { (name, part) -> writePart(name, name, part, out) }
}

private fun writePart(name: String, id: String, part: Part, out: Out) {
    val type = Out().text(part.type).apply { if (part.isText) byte(CHARSET).short(UTF_8) }.byte(NAME).text(name).toByteArray()
    val head = Out().long(type).byte(ID).text("\"<$id>").byte(LOCATION).text(name).toByteArray()
    out.size(head.size).size(part.content.size).apply { write(head); write(part.content) }
}

/** Some older phones show nothing without such a page. */
private fun page(parts: List<Pair<String, Part>>): String {
    fun tag(part: Part) = when (part.type.substringBefore('/')) { "text" -> "text"; "image" -> "img"; "video" -> "video"; "audio" -> "audio"; else -> "ref" }
    val body = parts.joinToString("") { (name, part) -> "<par dur=\"5000ms\"><${tag(part)} src=\"$name\"${if (part.isText) " region=\"Text\"" else if (part.type.startsWith("image/")) " region=\"Image\"" else ""}/></par>" }
    return "<smil><head><layout><root-layout/><region id=\"Image\" fit=\"meet\" top=\"0\" left=\"0\" height=\"80%\" width=\"100%\"/><region id=\"Text\" top=\"80%\" left=\"0\" height=\"20%\" width=\"100%\"/></layout></head><body>$body</body></smil>"
}

internal fun charsetOf(number: Long): Charset = when (number) {
    3L, 106L -> Charsets.UTF_8
    1000L, 1015L -> Charsets.UTF_16
    1013L -> Charsets.UTF_16BE
    1014L -> Charsets.UTF_16LE
    17L -> named("Shift_JIS")
    2026L -> named("Big5")
    in 4L..12L -> named("ISO-8859-${number - 3}")
    else -> Charsets.UTF_8
}

private fun named(name: String): Charset = try { Charset.forName(name) } catch (_: IllegalArgumentException) { Charsets.UTF_8 }

internal const val UTF_8 = 106
internal const val RELATED = 0x33
private const val CHARSET = 0x81
private const val NAME = 0x85
private const val FILE_NAME = 0x86
private const val NAME_NEW = 0x97
private const val FILE_NAME_NEW = 0x98
private const val LOCATION = 0x8E
private const val ID = 0xC0
private const val MOST_PARTS = 100
private const val MOST_DEEP = 3
private const val OTHER = "application/octet-stream"

/** The types that have a number, as far as they turn up in such messages. */
private val KNOWN = mapOf(
    0x02 to "text/html", 0x03 to "text/plain", 0x06 to "text/x-vcalendar", 0x07 to "text/x-vcard", 0x0B to "multipart/*", 0x0C to "multipart/mixed", 0x0F to "multipart/alternative",
    0x1D to "image/gif", 0x1E to "image/jpeg", 0x1F to "image/tiff", 0x20 to "image/png", 0x21 to "image/vnd.wap.wbmp",
    0x22 to "application/vnd.wap.multipart.*", 0x23 to "application/vnd.wap.multipart.mixed", 0x26 to "application/vnd.wap.multipart.alternative", 0x27 to "application/xml", RELATED to "application/vnd.wap.multipart.related",
)
