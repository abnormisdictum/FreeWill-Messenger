package freewill.contracts

import java.nio.charset.Charset

/** One part of a message with pictures: a text, a picture or another file. */
class Part(val type: String, val content: ByteArray, val name: String = "", val charset: Charset = Charsets.UTF_8) {
    val isText get() = type == "text/plain"
    val text get() = String(content, charset)
}

/** Word that a message waits at [location], until [until] in seconds since 1970. */
class Offer(val transaction: String, val location: String, val from: String, val size: Long, val until: Long, val subject: String)

/** A message with pictures that was fetched. [at] is in seconds since 1970. */
class Letter(val from: String, val to: List<String>, val copies: List<String>, val at: Long, val subject: String, val parts: List<Part>, val transaction: String)
