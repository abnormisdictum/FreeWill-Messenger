package freewill.app

import freewill.contracts.Part
import freewill.mms.Mms
import java.lang.reflect.Method
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Compares what the module writes and reads with Android's own code for the same format, which apps can't use. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class MmsTest {
    private val mms = Mms()
    private val picture = ByteArray(5_000) { (it * 7).toByte() }
    private val parts = listOf(Part("image/jpeg", picture, "photo.jpg"), Part("text/plain", "Hej på dig 👋".toByteArray(), "text.txt"))

    private fun android(content: ByteArray): Any = Class.forName("com.google.android.mms.pdu.PduParser").let { kind -> kind.getMethod("parse").invoke(kind.getConstructor(ByteArray::class.java, Boolean::class.java).newInstance(content, true)) } ?: error("Android can't read it")
    private fun Any.ask(name: String, vararg values: Any): Any? = javaClass.methods.first { it.name == name && it.parameterCount == values.size && fits(it, values) }.invoke(this, *values)
    private fun fits(method: Method, values: Array<out Any>) = method.parameterTypes.zip(values).all { (type, value) -> type.kotlin.javaObjectType.isInstance(value) }
    private fun said(value: Any?) = value!!.ask("getString") as String

    @Test fun `Android reads what is sent`() {
        val sent = android(mms.toSend(listOf("+46 70-111 11 11", "0702222222"), parts, "T123", report = true))
        assertEquals("SendReq", sent.javaClass.simpleName)
        assertEquals("T123", String(sent.ask("getTransactionId") as ByteArray))
        assertEquals(listOf("+46701111111", "0702222222"), (sent.ask("getTo") as Array<*>).map(::said))
        assertEquals(128, sent.ask("getDeliveryReport"))
        val body = sent.ask("getBody")!!
        val all = (0 until body.ask("getPartsNum") as Int).map { body.ask("getPart", it)!! }
        assertEquals(listOf("application/smil", "image/jpeg", "text/plain"), all.map { String(it.ask("getContentType") as ByteArray) })
        assertArrayEquals(picture, all[1].ask("getData") as ByteArray)
        assertEquals("Hej på dig 👋", String(all[2].ask("getData") as ByteArray))
    }

    /** What comes is built like what goes, but for its type. */
    private fun letter() = mms.toSend(listOf("+46701111111", "0702222222"), parts, "T9", report = false).also { it[1] = 132.toByte() }

    @Test fun `reads what comes as Android does`() {
        val letter = mms.letter(letter())!!
        val android = android(letter())
        assertEquals("RetrieveConf", android.javaClass.simpleName)
        assertEquals((android.ask("getTo") as Array<*>).map { said(it).substringBefore('/') }, letter.to)
        assertEquals("T9", letter.transaction)
        val (photo, text) = letter.parts.filter { it.type != "application/smil" }
        assertArrayEquals(picture, photo.content)
        assertEquals("Hej på dig 👋", text.text)
    }

    @Test fun `reads the word that a message waits`() {
        fun text(head: Int, text: String) = byteArrayOf(head.toByte()) + text.toByteArray() + 0
        val from = "+46701111111/TYPE=PLMN".toByteArray()
        val word = byteArrayOf(0x8C.toByte(), 130.toByte()) + text(0x98, "abc") + byteArrayOf(0x8D.toByte(), 0x92.toByte()) + byteArrayOf(0x89.toByte(), (from.size + 2).toByte(), 0x80.toByte()) + from + 0 +
            byteArrayOf(0x8A.toByte(), 0x80.toByte(), 0x8E.toByte(), 2, 0x20, 0x10) + byteArrayOf(0x88.toByte(), 5, 0x81.toByte(), 3, 0x03, 0xF4.toByte(), 0x80.toByte()) + text(0x83, "http://mms.example/1?x=2")
        val offer = mms.offer(word)!!
        val android = android(word)
        assertEquals(said(android.ask("getFrom")).substringBefore('/'), offer.from)
        assertEquals(String(android.ask("getContentLocation") as ByteArray), offer.location)
        assertEquals(android.ask("getMessageSize"), offer.size)
        assertEquals((android.ask("getExpiry") as Long).toDouble(), offer.until.toDouble(), 5.0)
        assertEquals("abc", offer.transaction)
    }

    @Test fun `thanks as Android would`() = assertEquals("NotifyRespInd", android(mms.thanks("abc")).javaClass.simpleName)

    @Test fun `knows whether it was taken`() {
        assertTrue(mms.isTaken(null))
        assertTrue(mms.isTaken(byteArrayOf(0x8C.toByte(), 129.toByte(), 0x92.toByte(), 128.toByte())))
        assertFalse(mms.isTaken(byteArrayOf(0x8C.toByte(), 129.toByte(), 0x92.toByte(), 130.toByte())))
    }

    @Test fun `nothing that is broken stops it`() {
        val whole = letter()
        val chance = java.util.Random(1)
        repeat(3_000) {
            val broken = whole.copyOf(chance.nextInt(600)).also { bytes -> repeat(3) { if (bytes.isNotEmpty()) bytes[chance.nextInt(bytes.size)] = chance.nextInt(256).toByte() } }
            mms.letter(broken)
            mms.offer(broken)
        }
        assertNull(mms.letter(ByteArray(0)))
    }
}
