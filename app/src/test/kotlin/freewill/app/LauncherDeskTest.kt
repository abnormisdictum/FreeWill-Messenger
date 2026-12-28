package freewill.app

import android.app.Application
import android.app.role.RoleManager
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.provider.Telephony.Sms
import freewill.contracts.Ability
import freewill.contracts.Choices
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
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Asks for messages as the launcher does, from a small copy of Android's storage. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class LauncherDeskTest {
    private val app = RuntimeEnvironment.getApplication()
    private val modules = Modules(app, MutableStateFlow(View())) { _, _ -> Outcome("") }
    private val desk = LauncherDesk(modules, PostDesk(modules)) {}

    @Before fun fill() {
        listOf("sms", "mms", "mms-sms", "com.android.contacts").forEach { Robolectric.buildContentProvider(Storage::class.java).create(it) }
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
    private fun row(table: String, vararg values: Pair<String, Any>) = Storage.database.insertOrThrow(table, null, ContentValues().apply { values.forEach { (name, value) -> put(name, "$value") } })
    private fun contact(id: Int, name: String, number: String) = row("phones", "contact_id" to id, "display_name" to name, "data1" to number, "data2" to 2)
    private fun talk(id: Int, number: String) { row("addresses", "_id" to id, "address" to number); row("talks", "_id" to id, "recipient_ids" to id, "message_count" to 1, "date" to id) }
    private fun text(thread: Int, words: String, hoursAgo: Int) = row("sms", "thread_id" to thread, "address" to "x", "body" to words, "date" to System.currentTimeMillis() - hoursAgo * 3_600_000L, "type" to Sms.MESSAGE_TYPE_INBOX, "read" to 1)

    private fun ask(tool: String, vararg values: Pair<String, String>): Outcome = modules.toolbox.use { it.find(tool)!! }.let { found: Tool -> desk.run(found, found.needs.associate { it.name to "" } + values) }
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
            val mcp = Mcp("test", { name -> modules.toolbox.use { it.find(name) } }, { modules.toolbox.use { it.on(setOf(Ability.READ)) } }, desk::run)
            return JSONObject(mcp.answer("""{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"read_sms","arguments":$values,"_meta":{"io.modelcontextprotocol/protocolVersion":"2026-07-28","io.modelcontextprotocol/clientCapabilities":{}}}}""")).getJSONObject("result")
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

    /** Answers for all of Android's storages that the app reads. */
    class Storage : ContentProvider() {
        override fun onCreate(): Boolean = true.also { database = SQLiteDatabase.create(null).apply { TABLES.forEach(::execSQL) } }

        override fun query(uri: Uri, columns: Array<String>?, which: String?, values: Array<String>?, order: String?): Cursor = database.query(tableOf("$uri"), columns, which, values, null, null, order)

        private fun tableOf(uri: String) = when {
            "canonical-addresses" in uri -> "addresses"
            "conversations" in uri -> "talks"
            "mms/part" in uri -> "parts"
            uri.startsWith("content://sms") -> "sms"
            uri.startsWith("content://mms") -> "mms"
            "phones" in uri -> "phones"
            else -> "data"
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, which: String?, values: Array<String>?) = 0
        override fun update(uri: Uri, new: ContentValues?, which: String?, values: Array<String>?) = 0

        companion object {
            lateinit var database: SQLiteDatabase
            private val TABLES = listOf(
                "CREATE TABLE addresses (_id INTEGER, address)", "CREATE TABLE talks (_id INTEGER, recipient_ids, snippet, date INTEGER, error INTEGER, message_count INTEGER)",
                "CREATE TABLE sms (_id INTEGER PRIMARY KEY, thread_id INTEGER, address, body, date INTEGER, type INTEGER, status INTEGER, sub_id INTEGER, read INTEGER)",
                "CREATE TABLE mms (_id INTEGER PRIMARY KEY, thread_id INTEGER, sub, date INTEGER, msg_box INTEGER, m_type INTEGER, st INTEGER, sub_id INTEGER, read INTEGER)",
                "CREATE TABLE parts (_id INTEGER, mid INTEGER, ct, text, cl, name)", "CREATE TABLE data (contact_id INTEGER, mimetype, data1, data2, data3)",
                "CREATE TABLE phones (contact_id INTEGER, lookup, display_name, photo_uri, data1, data2 INTEGER, data3, is_super_primary INTEGER, sort_key)",
            )
        }
    }
}
