package freewill.app

import android.app.KeyguardManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.pm.PackageManager
import android.telephony.SmsManager
import freewill.app.FakeStorage.Companion.contact
import freewill.app.FakeStorage.Companion.talk
import freewill.app.FakeStorage.Companion.text
import freewill.contracts.Ability
import freewill.contracts.AskToRead
import freewill.contracts.Choices
import freewill.contracts.Draft
import freewill.contracts.Event
import freewill.contracts.Listening
import freewill.contracts.keyOf
import freewill.door.LauncherDoor
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowSmsManager

/** The whole way from the launcher's message to Android's storage and back, with the app's own question in between. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 36], application = MessengerApp::class, shadows = [RadioThatWorks::class])
class PermissionTest {
    private val app = RuntimeEnvironment.getApplication() as MessengerApp
    private var lunch = 0L
    private val delete get() = arrayOf("text_id" to "s$lunch", "text" to "Lunch")
    private val send = arrayOf("person" to "sam okafor", "message" to "On my way", "sim" to "")

    @Before fun start() {
        FakeStorage.start()
        contact(1, "Sam Okafor", "+46701111111")
        contact(2, "Lena Berg", "+46702222222")
        talk(1, "+46701111111")
        talk(2, "+46702222222")
        lunch = text(1, "Lunch tomorrow?", hoursAgo = 2, read = 0)
        text(2, "The code word is 482107", hoursAgo = 1)
        shadowOf(app.getSystemService(RoleManager::class.java)).apply { addAvailableRole(RoleManager.ROLE_SMS); addHeldRole(RoleManager.ROLE_SMS) }
        allow()
    }

    private fun allow(change: Choices.() -> Choices = { this }) = app.modules.settings.use { it.write(Choices(abilities = Ability.entries.toSet()).change()) }

    // What the launcher sends.

    private fun ask(tool: String, vararg values: Pair<String, Any>, answers: JSONObject? = null, chat: String = "", canAsk: Boolean = true, once: String = ""): JSONObject {
        val about = JSONObject().put("io.modelcontextprotocol/protocolVersion", "2026-07-28").put("io.modelcontextprotocol/clientCapabilities", JSONObject().apply { if (canAsk) put("elicitation", JSONObject().put("form", JSONObject())) })
        mapOf("chat" to chat, "requestId" to once).filterValues(String::isNotEmpty).forEach { (name, value) -> about.put("io.github.abnormisdictum/$name", value) }
        val params = JSONObject().put("name", tool).put("arguments", JSONObject(values.toMap())).put("_meta", about).putOpt("inputResponses", answers)
        return JSONObject(app.modules.mcp.use { it.answer(JSONObject().put("jsonrpc", "2.0").put("id", 1).put("method", "tools/call").put("params", params).toString()) }!!)
    }

    private fun answer(code: String, action: String = "accept") = JSONObject().put(code, JSONObject().put("action", action).put("content", JSONObject()))
    private fun JSONObject.result() = getJSONObject("result")
    private fun JSONObject.isQuestion() = result().getString("resultType") == "input_required"
    private fun JSONObject.newCode() = result().getJSONObject("inputRequests").keys().next()
    private fun JSONObject.question() = result().getJSONObject("inputRequests").run { getJSONObject(keys().next()).getJSONObject("params").getString("message") }
    private fun JSONObject.why() = result().optJSONObject("_meta")?.optString("io.github.abnormisdictum/error").orEmpty()
    private fun JSONObject.text() = result().getJSONArray("content").getJSONObject(0).getString("text")
    private fun yes(tool: String, vararg values: Pair<String, Any>) = ask(tool, *values, answers = answer(ask(tool, *values).newCode()))
    private fun deeds() = app.modules.diary.use { it.read() }
    private fun log() = app.modules.logbook.use { it.latest(100_000) }

    // What is in the storage now.

    private fun texts() = FakeStorage.database.rawQuery("SELECT body FROM sms ORDER BY _id", null).use { all -> generateSequence { if (all.moveToNext()) all.getString(0) else null }.toList() }
    private fun change(id: Long, words: String) = FakeStorage.database.execSQL("UPDATE sms SET body=? WHERE _id=$id", arrayOf(words))

    // Changing something.

    @Test fun `nothing is done before the yes, and it is done once after it`() {
        val asked = ask("delete_text", *delete)
        assertEquals("Delete the message from “Sam Okafor”: “Lunch tomorrow?”?", asked.question().lines().first())
        assertEquals(2, texts().size)
        val code = asked.newCode()
        val done = ask("delete_text", *delete, answers = answer(code))
        assertEquals("complete" to "The text is deleted.", done.result().getString("resultType") to done.text())
        val again = ask("delete_text", *delete, answers = answer(code))
        assertEquals("expired" to "That yes is no longer valid. Nothing was done now. Tell the user.", again.why() to again.text())
        assertEquals(listOf("The code word is 482107"), texts())
        assertEquals(listOf("Asked you, ${code.take(8)}", "Delete “Lunch”", "Delete “Lunch”"), deeds().map { it.what })
        assertEquals("You said yes, ${code.take(8)}. The text is deleted.", deeds()[1].result)
        assertTrue(code.take(8) in log())
        assertFalse("Sam" in log() || "Lunch" in log())
    }

    @Test fun `no, no answer and anything else do nothing, and use up the code`() {
        mapOf("decline" to "declined", "cancel" to "no_answer", "yes" to "no_answer").forEach { (action, why) ->
            val code = ask("delete_text", *delete).newCode()
            assertEquals(why, ask("delete_text", *delete, answers = answer(code, action)).why())
            assertEquals("expired", ask("delete_text", *delete, answers = answer(code)).why())
        }
        assertEquals(2, texts().size)
        assertEquals("You said no", deeds()[1].result.substringBefore(','))
    }

    @Test fun `a yes is for that action alone`() {
        val code = ask("send_sms", *send).newCode()
        assertEquals("expired", ask("send_sms", "person" to "sam okafor", "message" to "Something else", "sim" to "", answers = answer(code)).why())
        assertEquals("expired", ask("send_sms", *send, answers = answer(code)).why())
        assertEquals("expired", ask("send_sms", *send, answers = answer("made-up")).why())
        assertEquals(2, texts().size)
    }

    @Test fun `nothing is done when it isn't what the person said yes to any more`() {
        val code = ask("delete_text", *delete).newCode()
        change(lunch, "Lunch on Friday?")
        assertEquals("changed", ask("delete_text", *delete, answers = answer(code)).why())
        assertEquals(2, texts().size)

        val sending = ask("send_sms", *send).newCode()
        FakeStorage.database.execSQL("UPDATE phones SET data1='+46709999999' WHERE contact_id=1")
        assertEquals("changed", ask("send_sms", *send, answers = answer(sending)).why())
        assertEquals(2, texts().size)
    }

    @Test fun `two answers at once do it once`() {
        val code = ask("send_sms", *send).newCode()
        val pool = Executors.newFixedThreadPool(4)
        val all = pool.invokeAll(List(4) { Callable { ask("send_sms", *send, answers = answer(code)).why() } }).map { it.get() }
        pool.shutdown()
        assertEquals(listOf("", "expired", "expired", "expired"), all.sorted())
        assertEquals(1, texts().count { it == "On my way" })
    }

    @Test fun `asks who really gets it, and sends what was read`() {
        assertEquals("Send a text to “Sam Okafor”, +46701111111: “On my way”?", ask("send_sms", *send).question())
        assertEquals("a number is given its name", "Send a text to “Lena Berg”, 0702222222: “Hi”?", ask("send_sms", "person" to "0702222222", "message" to "Hi", "sim" to "").question())
        assertEquals("The text to Sam Okafor is on its way.", yes("send_sms", "person" to "Sam", "message" to "On\u202e my way ", "sim" to "").text())
        assertEquals("On  my way", texts().last())
        assertTrue(app.modules.marks.use { it.all() }.isNotEmpty())
    }

    @Test fun `every other change asks too`() {
        val many = arrayOf("people" to "Sam, Lena", "message" to "Hi", "how" to "alone")
        assertEquals(listOf("Send a text to “Sam Okafor” and “Lena Berg”, each on their own: “Hi”?", "“Sam Okafor”, +46701111111", "“Lena Berg”, +46702222222"), ask("send_group_text", *many).question().lines())
        yes("send_group_text", *many)
        assertEquals(2, texts().count { it == "Hi" })

        val later = arrayOf("person" to "Lena", "message" to "Hello", "time" to java.time.LocalDateTime.now().plusDays(1).withNano(0).toString().take(16))
        assertTrue(ask("send_later", *later).isQuestion() && app.modules.later.use { it.all() }.isEmpty())
        yes("send_later", *later)
        assertEquals("Hello", app.modules.later.use { it.all() }.single().text)

        val read = arrayOf("talk_id" to "1", "talk" to "Sam Okafor")
        assertEquals("Mark the texts with “Sam Okafor” as read?", ask("mark_read", *read).question())
        assertEquals("changed", ask("mark_read", "talk_id" to "1", "talk" to "Lena Berg").why())
        yes("mark_read", *read)
        assertEquals(0, app.modules.texts.use { it.talks() }.first { it.thread == 1L }.unread)
    }

    @Test fun `a draft waits for a yes, and never takes the place of the person's own`() {
        val draft = arrayOf("person" to "Lena", "message" to "Hello")
        val key = keyOf(listOf("+46702222222"))
        fun kept() = app.modules.drafts.use { it.all() }[key]
        assertEquals("Write a draft to “Lena Berg”, +46702222222: “Hello”?\nIt isn’t sent.", ask("draft_text", *draft).question())
        assertNull(kept())
        yes("draft_text", *draft)
        assertEquals("Hello", kept()?.text)
        val code = ask("draft_text", *draft).newCode()
        app.modules.drafts.use { it.put(key, Draft("Mine", numbers = listOf("+46702222222"))) }
        assertEquals("changed", ask("draft_text", *draft, answers = answer(code)).why())
        assertEquals("Mine", kept()?.text)
    }

    @Test fun `the person isn't asked about what can't work`() {
        assertEquals("not_found", ask("delete_text", "text_id" to "s999", "text" to "Lunch").why())
        assertEquals("changed", ask("delete_text", "text_id" to "s$lunch", "text" to "Dinner").why())
        assertEquals("a login code stays secret", "not_found", ask("delete_text", "text_id" to "s${lunch + 1}", "text" to "The").why())
        assertEquals("bad_request", ask("delete_text", "text_id" to "s$lunch").why())
        assertEquals("not_found", ask("send_sms", "person" to "Ada", "message" to "Hi", "sim" to "").why())
        assertEquals("bad_request", ask("send_sms", "person" to "Sam", "message" to " ", "sim" to "").why())
        assertEquals("bad_request", ask("send_later", "person" to "Sam", "message" to "Hi", "time" to "2020-01-01 10:00").why())
        assertEquals("bad_request", ask("read_sms", "since" to "whenever").why())
        assertEquals(-32602, ask("format_phone").getJSONObject("error").getInt("code"))
    }

    // Switched off.

    @Test fun `what is switched off is denied before anything else is said`() {
        allow { copy(abilities = setOf(Ability.READ)) }
        val denied = "Access denied. The user has switched off “Delete a text” in Hermoder Messenger. Do not try again or look for another way. Tell the user."
        assertEquals("off" to denied, ask("delete_text", "wrong" to 1).run { why() to text() })
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(true)
        assertEquals("off", ask("delete_text", *delete).why())
        assertEquals("locked", ask("read_sms", "wrong" to 1).why())
    }

    @Test fun `a yes doesn't help when it was switched off meanwhile`() {
        val code = ask("delete_text", *delete).newCode()
        allow { copy(abilities = emptySet()) }
        assertEquals("off", ask("delete_text", *delete, answers = answer(code)).why())
        assertEquals(2, texts().size)
    }

    @Test fun `one switch turns everything off, and the others keep their places`() {
        allow { copy(forLauncher = false) }
        assertEquals(Ability.entries.toSet(), app.modules.choices().abilities)
        assertEquals("off", ask("read_sms").why())
        assertEquals("off", ask("set_theme", "theme" to "dark").why())
        assertEquals("[]", app.modules.mcp.use { it.offer() })
    }

    // Reading.

    private fun read(chat: String, answers: JSONObject? = null) = ask("read_sms", "person" to "Sam", chat = chat, answers = answers)

    @Test fun `one yes to reading is for one chat`() {
        val asked = read("a")
        assertEquals("Let the assistant read your texts in this chat?", asked.question())
        assertEquals("declined", read("a", answer(asked.newCode(), "decline")).why())
        assertEquals("Sam Okafor: Lunch tomorrow?", read("a", answer(read("a").newCode())).text())
        assertFalse(read("a").isQuestion() || ask("unread_texts", chat = "a").isQuestion())
        assertTrue(read("b").isQuestion())
        assertEquals("Let the assistant read your texts with “Sam”?", read("").question())
        assertTrue("changing still needs a yes", ask("delete_text", *delete, chat = "a").isQuestion())
    }

    @Test fun `the person can be asked every time or never`() {
        allow { copy(askToRead = AskToRead.EACH_TIME) }
        repeat(2) { assertEquals("", read("a", answer(read("a").newCode())).why()) }
        allow { copy(askToRead = AskToRead.NEVER) }
        assertFalse(read("a").isQuestion())
        assertTrue(ask("send_sms", *send, chat = "a").isQuestion())
    }

    @Test fun `who else is in the contacts isn't told by way of a text`() {
        contact(3, "Sam Frostberg", "+46703333333")
        fun said() = ask("send_sms", "person" to "Sam", "message" to "Hi", "sim" to "", chat = "a").text()
        assertFalse("Frostberg" in said())
        read("a", answer(read("a").newCode()))
        assertTrue("Frostberg" in said())
    }

    // Launchers from before.

    @Test fun `a launcher that asked the person itself gets it done once, without another question`() {
        repeat(2) { assertEquals("", ask("send_sms", *send, canAsk = false, once = "u1").why()) }
        assertEquals(1, texts().count { it == "On my way" })
        assertEquals("2 messages: Sam Okafor (2).", ask("read_sms", "person" to "Sam", canAsk = false).text())
        assertEquals(-32021, ask("send_sms", *send, canAsk = false).getJSONObject("error").getInt("code"))
        assertTrue("an old mark is no yes", ask("send_sms", *send, once = "u2").isQuestion())
        assertEquals(1, texts().count { it == "On my way" })
    }

    @Test fun `the theme needs no yes`() = assertEquals("Hermoder Messenger has the theme dark now.", ask("set_theme", "theme" to "dark").text())

    // News of changed settings.

    private fun changes() = log().split("The launcher has other tools now").size - 1
    private fun soon(what: String, isSo: () -> Boolean) { repeat(100) { if (isSo()) return; Thread.sleep(50) }; throw AssertionError(what) }
    private fun choose(change: Choices.() -> Choices) = app.orchestrator.on(Event.Choose(app.view.value.choices.change()))
    private fun door() = app.packageManager.getComponentEnabledSetting(ComponentName(app, LauncherDoor::class.java))

    @Test fun `each change of the tools is told once, and the door follows the switches`() {
        app.news.listening = Listening("[\"launcher-news\"]", ofTools = true)
        app.orchestrator
        soon("open") { door() == PackageManager.COMPONENT_ENABLED_STATE_ENABLED && !app.modules.line.use { it.isOther(app.modules.mcp.use { mcp -> mcp.offer() }) } }
        choose { copy(reports = false) }
        choose { copy(abilities = abilities - Ability.DELETE) }
        soon("one ability less") { changes() == 1 }
        choose { copy(launcherDays = 30) }
        soon("more days") { changes() == 2 }
        choose { copy(forLauncher = false) }
        soon("shut") { door() == PackageManager.COMPONENT_ENABLED_STATE_DISABLED }
        assertEquals(3, changes())
        assertEquals("it still listens", "[\"launcher-news\"]", app.news.listening?.id)
        choose { copy(forLauncher = true) }
        soon("on again") { changes() == 4 && door() == PackageManager.COMPONENT_ENABLED_STATE_ENABLED }
    }
}

/** Android's radio, which takes every text. The simulated one has none that could say into how many parts a text goes. */
@Implements(SmsManager::class)
class RadioThatWorks : ShadowSmsManager() {
    @Implementation fun divideMessage(text: String): ArrayList<String> = arrayListOf(text)
}
