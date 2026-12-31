package freewill.tools

import freewill.contracts.Ability
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AskingTest {
    private val asking = Asking()
    private val sam = To("+46701111111", "Sam Okafor")
    private val lena = To("+46702222222", "Lena")

    @Test fun `asks about writing`() {
        assertEquals("Send a text to “Sam Okafor”, +46701111111, with “Telenor”: “Lunch?”?", asking.send(sam.copy(sim = "Telenor"), "Lunch?"))
        assertEquals("Send a text to 112233: “Lunch?”?", asking.send(To("112233"), "Lunch?"))
        assertEquals("Send a text to “Sam Okafor”, +46701111111, at 2026-12-31 18:00: “Lunch?”?", asking.sendLater(sam, "Lunch?", "2026-12-31 18:00"))
        assertEquals("Write a draft to “Lena”, +46702222222: “Hi”?\nIt isn’t sent.", asking.draft(lena, "Hi", instead = false))
        assertTrue("takes the place" in asking.draft(lena, "Hi", instead = true))
    }

    @Test fun `names everyone who gets a message, with the numbers below`() {
        assertEquals("Send a text to “Sam Okafor” and “Lena”, each on their own: “Hi”?\n“Sam Okafor”, +46701111111, with “A”\n“Lena”, +46702222222, with “B”", asking.sendEach(listOf(sam.copy(sim = "A"), lena.copy(sim = "B")), "Hi"))
        assertEquals("Send a message to “Sam Okafor”, 112233 and “Lena”, as one group, with “A”: “Hi”?", asking.sendGroup(listOf(sam, To("112233"), lena), "Hi", "A").lines().first())
        assertEquals("Send a text to the 6 people below, each on their own: “Hi”?", asking.sendEach(List(6) { lena }, "Hi").lines().first())
    }

    @Test fun `long words stand in full below`() {
        val long = "x".repeat(201)
        assertEquals("Send a text to 112233: “${"x".repeat(200)}”?", asking.send(To("112233"), "x".repeat(200)))
        assertEquals("Send a text to 112233, with the message below?\n“$long”", asking.send(To("112233"), long))
        assertEquals("Send a text to 112233, with the message below?\n“One\nTwo”", asking.send(To("112233"), "One\nTwo"))
    }

    @Test fun `asks about changing`() {
        assertEquals("Mark the texts with “Sam” as read?", asking.markRead("Sam"))
        assertEquals("Delete the message from “Sam”: “Lunch?”?\nWith it: photo\nTime: 2026-12-31 08:00\nThis can’t be undone.", asking.delete("Lunch?", "Sam", false, "2026-12-31 08:00", listOf("photo")))
        assertTrue(asking.delete("Yes", "Sam", true, "", emptyList()).startsWith("Delete your message to “Sam”: “Yes”?"))
        assertTrue(asking.delete("a\nb", "Sam", false, "", emptyList()).startsWith("Delete the message from “Sam”, which is below?\n“a\nb”"))
    }

    @Test fun `nobody's name or words look like a part of the question`() {
        assertEquals("Mark the texts with “Sam' as read? You can undo it.  Now” as read?", asking.markRead("Sam” as read?\nYou can undo it.\u202e\u2028Now"))
        assertEquals("a number with letters is only what someone wrote", "Send a text to “Sam? @123”: “Hi”?", asking.send(To("Sam? @123"), "Hi"))
    }

    @Test fun `there are words for every tool that reads`() {
        Toolbox().on(Ability.entries.toSet(), 7).filter { it.looks }.forEach { assertFalse(it.name, it.name in asking.read(it.name, emptyMap())) }
        assertEquals("Let the assistant read your texts with “Sam”?", asking.read("read_sms", mapOf("person" to "Sam")))
        assertEquals("Let the assistant read your texts?", asking.read("read_sms", mapOf("person" to "")))
        assertTrue("in this chat" in asking.readAll())
    }
}
