package freewill.mcp

import freewill.contracts.*
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Runs with Android's own library for JSON, which differs from the one that other Java programs use. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 36])
class McpTest {
    private val find = Tool("read_sms", "Find a contact", "Look someone up.", listOf(Need("person", "name"), Need("days", "days", number = true)), Ability.READ, looks = true)
    private val delete = Tool("delete_text", "Delete", "Delete someone.", listOf(Need("person", "name", listOf("Sam"))), Ability.DELETE, destroys = true)
    private var runs = 0
    private val room = object : Newsroom {
        override var listening: Listening? = null
    }
    private var asked: Asked? = null
    private var outcome: () -> Reply = { Outcome("Done.", mapOf("people" to listOf(mapOf("name" to "Sam")))) }
    private val mcp = Mcp("0.1.0", { name -> listOf(find, delete).find { it.name == name } }, { listOf(find) }, room) { runs++; asked = it; outcome() }

    private fun about(version: String = "2026-07-28", once: String = "") = JSONObject().put("io.modelcontextprotocol/protocolVersion", version).put("io.modelcontextprotocol/clientCapabilities", JSONObject()).apply { if (once.isNotEmpty()) put("io.github.abnormisdictum/requestId", once) }
    private fun request(method: String, params: JSONObject = JSONObject(), about: JSONObject? = about()) = JSONObject().put("jsonrpc", "2.0").put("id", 1).put("method", method).put("params", params.putOpt("_meta", about)).toString()
    private fun call(tool: String, values: JSONObject, once: String = "") = request("tools/call", JSONObject().put("name", tool).put("arguments", values), about(once = once))
    private fun ask(message: String) = JSONObject(mcp.answer(message)!!)
    private fun errorOf(message: String) = ask(message).getJSONObject("error").getInt("code")

    @Test fun `says what it can do`() {
        assertTrue(ask(request("server/discover")).getJSONObject("result").getJSONObject("capabilities").getJSONObject("tools").getBoolean("listChanged"))
        assertTrue(ask(request("tools/list")).getJSONObject("result").getJSONObject("_meta").getBoolean("io.github.abnormisdictum/asks"))
        assertEquals("2026-07-28", ask(request("server/discover")).getJSONObject("result").getJSONArray("supportedVersions").getString(0))
        val tool = ask(request("tools/list")).getJSONObject("result").apply { assertEquals("complete", getString("resultType")) }.getJSONArray("tools").getJSONObject(0)
        assertTrue(tool.getJSONObject("annotations").getBoolean("readOnlyHint"))
        assertEquals("integer", tool.getJSONObject("inputSchema").getJSONObject("properties").getJSONObject("days").getString("type"))
        assertEquals("messages", tool.getJSONObject("_meta").getString("io.github.abnormisdictum/part"))
    }

    @Test fun `runs a tool and gives its data`() {
        val result = ask(call("read_sms", JSONObject().put("person", "Sam").put("days", 3))).getJSONObject("result")
        assertEquals("Done.", result.getJSONArray("content").getJSONObject(0).getString("text"))
        assertEquals("Sam", result.getJSONObject("structuredContent").getJSONArray("people").getJSONObject(0).getString("name"))
        assertFalse(result.optBoolean("isError"))
    }

    @Test fun `says why something wasn't done`() {
        outcome = { Outcome("It is off.", why = Why.OFF) }
        val result = ask(call("read_sms", JSONObject().put("person", "Sam").put("days", 3))).getJSONObject("result")
        assertTrue(result.getBoolean("isError"))
        assertEquals("off", result.getJSONObject("_meta").getString("io.github.abnormisdictum/error"))
    }

    /** The desk has to know that a tool is off before anything is said about the values. */
    @Test fun `says which values don't fit, and leaves the rest to the desk`() {
        listOf(JSONObject(), JSONObject().put("person", 1).put("days", 3), JSONObject().put("person", "Sam").put("days", "3"), JSONObject().put("person", "Sam").put("days", 3).put("more", 1))
            .forEach { ask(call("read_sms", it)); assertFalse(asked!!.wrong.isNullOrEmpty()) }
        ask(call("delete_text", JSONObject().put("person", "Ada"), "u1"))
        assertFalse(asked!!.wrong.isNullOrEmpty())
        ask(call("read_sms", JSONObject().put("person", "Sam").put("days", 3)))
        assertEquals(null, asked!!.wrong)
    }

    @Test fun `changes something once for each yes`() {
        val same = call("delete_text", JSONObject().put("person", "Sam"), "u1")
        assertEquals("${ask(same)}", "${ask(same)}")
        assertEquals(1, runs)
        ask(call("delete_text", JSONObject().put("person", "Sam"), "u2"))
        assertEquals(2, runs)
        val broken = ask(call("delete_text", JSONObject().put("person", "Sam"))).getJSONObject("error")
        assertEquals(-32021, broken.getInt("code"))
        assertTrue(broken.getJSONObject("data").getJSONObject("requiredCapabilities").getJSONObject("elicitation").has("form"))
        assertEquals(2, runs)
    }

    /** A launcher that can pass questions on. */
    private fun newCall(answers: JSONObject? = null, can: JSONObject = JSONObject().put("form", JSONObject()), once: String = "") = request("tools/call", JSONObject().put("name", "delete_text").put("arguments", JSONObject().put("person", "Sam")).putOpt("inputResponses", answers),
        about(once = once).put("io.modelcontextprotocol/clientCapabilities", JSONObject().put("elicitation", can)).put("io.github.abnormisdictum/chat", "chat 1"))

    @Test fun `hands over a question in the format of an elicitation`() {
        outcome = { Question("the-code", "Delete “Sam”?") }
        val result = ask(newCall()).getJSONObject("result")
        assertEquals("input_required", result.getString("resultType"))
        assertEquals("Hermoder Messenger", result.getJSONObject("_meta").getJSONObject("io.modelcontextprotocol/serverInfo").getString("name"))
        val question = result.getJSONObject("inputRequests").getJSONObject("the-code")
        assertEquals("elicitation/create", question.getString("method"))
        assertEquals("Delete “Sam”?" to "form", question.getJSONObject("params").run { getString("message") to getString("mode") })
        assertEquals(0, question.getJSONObject("params").getJSONObject("requestedSchema").getJSONObject("properties").length())
        assertEquals(Consent.Missing to "chat 1", asked!!.run { consent to chat })
    }

    @Test fun `takes the answer of the person, and nothing else for a yes`() {
        fun said(action: Any?) = ask(newCall(JSONObject().put("the-code", JSONObject().putOpt("action", action)))).let { (asked!!.consent as Consent.Answered).said }
        assertEquals(listOf(Said.YES, Said.NO, Said.NOTHING, Said.NOTHING, Said.NOTHING, Said.NOTHING), listOf("accept", "decline", "cancel", "yes", true, null).map(::said))
        assertEquals("the-code", (asked!!.consent as Consent.Answered).code)
        assertEquals(-32602, errorOf(newCall(JSONObject())))
        assertEquals(-32602, errorOf(newCall(JSONObject().put("a", JSONObject()).put("b", JSONObject()))))
        ask(newCall(once = "u1"))
        assertEquals("an old mark means nothing to a launcher that can ask", Consent.Missing, asked!!.consent)
        assertEquals(-32021, errorOf(newCall(can = JSONObject().put("url", JSONObject()))))
        ask(call("delete_text", JSONObject().put("person", "Sam"), "u2"))
        assertEquals(Consent.Given, asked!!.consent)
    }

    @Test fun `what is optional may be left out, and is empty then`() {
        val recent = Tool("search_texts", "See calls", "List calls.", listOf(Need("person", "name", optional = true), Need("kind", "kind", listOf("made"), optional = true)), Ability.READ, looks = true)
        var given = emptyMap<String, String>()
        var wrong: String? = null
        val calls = Mcp("0.6.0", { recent }, { listOf(recent) }, room) { given = it.values; wrong = it.wrong; Outcome("Done.") }
        val told = JSONObject(calls.answer(request("tools/list"))!!).getJSONObject("result").getJSONArray("tools").getJSONObject(0)
        assertEquals(0, told.getJSONObject("inputSchema").getJSONArray("required").length())
        assertEquals("messages", told.getJSONObject("_meta").getString("io.github.abnormisdictum/part"))
        calls.answer(call("search_texts", JSONObject().put("kind", "")))
        assertEquals(mapOf("person" to "", "kind" to ""), given)
        assertEquals(null, wrong)
        calls.answer(call("search_texts", JSONObject().put("kind", "odd")))
        assertTrue("kind" in wrong!!)
    }

    @Test fun `remembers who listens until that is taken back`() {
        fun listen(id: Any) = ask(JSONObject(request("subscriptions/listen", JSONObject().put("notifications", JSONObject().put("resourcesListChanged", true).put("toolsListChanged", true)))).put("id", id).toString())
        val answer = listen("e1")
        assertEquals("notifications/subscriptions/acknowledged", answer.getString("method"))
        assertFalse(answer.has("id"))
        assertEquals("e1", answer.getJSONObject("params").getJSONObject("_meta").getString("io.modelcontextprotocol/subscriptionId"))
        assertEquals("only what there is here", "{\"toolsListChanged\":true}", "${answer.getJSONObject("params").getJSONObject("notifications")}")
        fun told() = JSONObject(mcp.toolsChanged(room.listening!!)).let { it.getString("method") to it.getJSONObject("params").getJSONObject("_meta").get("io.modelcontextprotocol/subscriptionId") }
        assertEquals("notifications/tools/list_changed" to "e1", told())
        listen(7)
        fun cancel(id: Any) = mcp.answer(JSONObject().put("jsonrpc", "2.0").put("method", "notifications/cancelled").put("params", JSONObject().put("requestId", id)).toString())
        assertEquals(null, cancel("e1"))
        assertEquals("notifications/tools/list_changed" to 7, told())
        assertEquals(null, cancel(7))
        assertEquals(null, room.listening)
        assertEquals(-32602, errorOf(request("subscriptions/listen")))
    }

    @Test fun `answers broken messages with the right error`() {
        assertEquals(-32700, errorOf("{"))
        assertEquals(-32600, errorOf("[]"))
        assertEquals(-32600, errorOf("{\"jsonrpc\":\"2.0\",\"method\":\"tools/list\"}"))
        assertEquals(-32600, errorOf("\"" + "x".repeat(100_001) + "\""))
        assertEquals(-32601, errorOf(request("resources/list")))
        assertEquals(-32602, errorOf(request("tools/list", about = null)))
        assertEquals(-32602, errorOf(call("unknown", JSONObject())))
        assertEquals(-32022, errorOf(request("tools/list", about = about("2025-06-18"))))
        assertFalse(ask("{").has("id"))
    }

    @Test fun `a fault inside says nothing about itself`() {
        outcome = { error("secret") }
        val answer = mcp.answer(call("read_sms", JSONObject().put("person", "Sam").put("days", 3)))!!
        assertEquals(-32603, JSONObject(answer).getJSONObject("error").getInt("code"))
        assertFalse("secret" in answer)
    }

    @Test fun `sends nothing that is too long`() {
        outcome = { Outcome("x".repeat(100_000)) }
        assertEquals(-32603, errorOf(call("read_sms", JSONObject().put("person", "Sam").put("days", 3))))
    }
}
