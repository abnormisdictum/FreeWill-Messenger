package freewill.app

import android.app.Application
import android.app.role.RoleManager
import android.provider.Telephony.Sms
import freewill.app.FakeStorage.Companion.contact
import freewill.app.FakeStorage.Companion.row
import freewill.app.FakeStorage.Companion.talk
import freewill.app.FakeStorage.Companion.text
import freewill.contracts.Ability
import freewill.contracts.Asked
import freewill.contracts.Choices
import freewill.contracts.Consent
import freewill.contracts.Outcome
import freewill.contracts.Tool
import freewill.contracts.View
import freewill.contracts.keyOf
import freewill.mcp.Mcp
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Asks for messages as the launcher does, from a small copy of Android's storage. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class LauncherDeskTest {
    private val app = RuntimeEnvironment.getApplication()
    private val news: NewsDesk = NewsDesk({ modules }) {}
    private val modules: Modules by lazy { Modules(app, MutableStateFlow(View()), news) { _ -> Outcome("") } }
    private val desk by lazy { LauncherDesk(modules, PostDesk(modules)) {} }

    @Before fun fill() {
        FakeStorage.start()
        shadowOf(app.getSystemService(RoleManager::class.java)).apply { addAvailableRole(RoleManager.ROLE_SMS); addHeldRole(RoleManager.ROLE_SMS) }
        choose(Choices(abilities = setOf(Ability.READ)))
        contact(1, "Sam Smith", "+46701111111")
        contact(2, "Sam Smith, ABB automation", "+46702222222")
        talk(1, "+46701111111")
        talk(2, "0702222222")
        talk(3, "AIRTEL")
        text(2, "The robot is ready", hoursAgo = 30)
        text(3, "Your bill is 300", hoursAgo = 3)
        text(3, "An old bill", hoursAgo = 24 * 20)
    }

    private fun choose(choices: Choices) = modules.settings.use { it.write(choices) }

    private fun ask(tool: String, vararg values: Pair<String, String>): Outcome = modules.toolbox.use { it.find(tool, 7)!! }.let { found: Tool -> desk.answer(Asked(found, found.needs.associate { it.name to "" } + values, Consent.Given)) as Outcome }
    private fun Outcome.texts() = (data["texts"] as List<*>).map { (it as Map<*, *>)["text"] }

    @Test fun `a part of a contact's name finds their texts`() {
        assertEquals(listOf("The robot is ready"), ask("read_sms", "person" to "Sam Smith").texts())
        assertEquals(listOf("The robot is ready"), ask("search_texts", "words" to "Sam Smith").texts())
        assertEquals(listOf("Your bill is 300"), ask("read_sms", "person" to "airt").texts())
    }

    @Test fun `texts of two people who can be meant aren't mixed`() {
        text(1, "Lunch?", hoursAgo = 1)
        val told = ask("read_sms", "person" to "Sam Smith")
        assertEquals(listOf("Lunch?"), told.texts())
        assertTrue(told.sentence, "can also be Sam Smith, ABB automation" in told.sentence)
        assertEquals(listOf("The robot is ready", "Lunch?"), ask("read_sms", "person" to "sam").texts())
    }

    @Test fun `a time frame needs no person`() {
        assertEquals(listOf("Your bill is 300"), ask("read_sms", "since" to "5 hours").texts())
        assertEquals(listOf("The robot is ready", "Your bill is 300"), ask("read_sms", "since" to "2 days").texts())
        assertEquals(listOf("The robot is ready"), ask("read_sms", "since" to "2 days", "until" to "5 hours").texts())
        assertEquals(emptyList<Any>(), ask("search_texts", "words" to "robot", "since" to "5 hours").texts())
    }

    /** The whole way of a message, as chats that began with 0.1.0 still write it. */
    @Test fun `the older way of asking still works`() {
        fun answer(values: String): JSONObject {
            val mcp = Mcp("test", { name -> modules.toolbox.use { it.find(name, 7) } }, { emptyList() }, news, run = desk::answer)
            return JSONObject(mcp.answer("""{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"read_sms","arguments":$values,"_meta":{"io.modelcontextprotocol/protocolVersion":"2026-07-28","io.modelcontextprotocol/clientCapabilities":{}}}}""")!!).getJSONObject("result")
        }
        fun count(values: String) = answer(values).getJSONObject("structuredContent").getJSONArray("texts").length()
        assertEquals(1, count("""{"person":"Sam Smith","days":2}"""))
        assertEquals(0, count("""{"person":"Sam Smith","days":1}"""))
        assertEquals(2, count("""{"person":"","days":2}"""))
        assertEquals(1, count("""{"days":1}"""))
        assertEquals(2, count("{}"))
        assertEquals("since goes first", 1, count("""{"days":2,"since":"5 hours"}"""))
    }

    /** Android marks a conversation as new and as failed when an old message in it is changed. The list goes by the messages themselves. */
    @Test fun `the list says the same as the conversation`() {
        val now = System.currentTimeMillis()
        row("mms", "thread_id" to 2, "date" to now / 1000 - 9_000_000, "msg_box" to 5, "m_type" to 128, "read" to 1)
        row("sms", "thread_id" to 2, "body" to "Old", "date" to now - 9_000_000_000, "type" to Sms.MESSAGE_TYPE_FAILED, "read" to 1)
        fun talk(thread: Long) = modules.texts.use { it.talks() }.first { it.thread == thread }
        fun last(thread: Long) = modules.texts.use { it.messages(thread, 100) }.last()
        assertEquals(listOf("The robot is ready", last(2).at, false), talk(2).run { listOf(line, at, failed) })
        assertEquals("the last to write comes first", listOf(3L, 2L), modules.texts.use { it.talks() }.map { it.thread })
        val id = row("mms", "thread_id" to 2, "date" to now / 1000, "msg_box" to 5, "m_type" to 128, "read" to 1)
        row("parts", "_id" to 1, "mid" to id, "ct" to "image/jpeg")
        assertEquals(listOf("Photo", last(2).at, true), talk(2).run { listOf(line, at, failed) })
        assertEquals("m$id", "${last(2).id}")
    }

    @Test fun `gives as many texts as asked for, and few when nothing is said`() {
        repeat(60) { text(3, "Number $it", hoursAgo = 2) }
        fun told(vararg values: Pair<String, String>) = ask("read_sms", *values).texts()
        assertEquals((55..59).map { "Number $it" }, told("count" to "5"))
        assertEquals((55..59).map { "Number $it" }, told("count" to "5", "person" to "airtel", "since" to "5 hours"))
        assertEquals(10, told().size)
        assertEquals("all of a time, as far as they fit", 40, told("since" to "5 hours").size)
        assertEquals(40, told("count" to "500").size)
        assertEquals(5, ask("search_texts", "words" to "Number", "count" to "5").texts().size)
    }

    @Test fun `nothing older than allowed, and nothing hidden, not even a name`() {
        assertFalse("An old bill" in ask("read_sms", "since" to "2020-01-01").texts())
        choose(Choices(abilities = setOf(Ability.READ), secret = setOf(keyOf(listOf("+46702222222")))))
        text(1, "Lunch?", hoursAgo = 100)
        val told = ask("read_sms", "person" to "Sam", "since" to "2 days")
        assertEquals(emptyList<Any>(), told.texts())
        assertFalse(told.sentence, "ABB" in told.sentence)
    }
}
