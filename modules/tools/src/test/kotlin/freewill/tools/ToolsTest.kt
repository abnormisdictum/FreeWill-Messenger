package freewill.tools

import freewill.contracts.Ability
import freewill.contracts.Found
import freewill.contracts.Message
import freewill.contracts.MessageId
import freewill.contracts.Number
import freewill.contracts.People
import freewill.contracts.Person
import freewill.contracts.Problem
import freewill.contracts.Stage
import freewill.contracts.Talk
import freewill.contracts.Why
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class ToolsTest {
    private val telling = Telling(ZoneOffset.UTC)
    private val sam = Person(1, "k", "Sam Okafor", numbers = listOf(Number("+46701111111", "Mobile"), Number("+4681234567", "Work")))
    private val people = People(listOf(sam))
    private val same = { one: String, other: String -> one.takeLast(7) == other.takeLast(7) }
    private fun found(id: Long, text: String, from: String = "+46701111111") = Found(Message(MessageId(false, id), 7, from, text, 0, Stage.ARRIVED, unread = true), Talk(7, listOf("+46701111111")))

    @Test fun `only what is switched on is there`() {
        assertEquals(emptyList<String>(), Toolbox().on(emptySet(), 7).map { it.name })
        assertEquals(listOf("send_sms", "send_later"), Toolbox().on(setOf(Ability.SEND), 7).map { it.name })
        assertEquals("every ability has a tool", Ability.entries.toSet(), Toolbox().on(Ability.entries.toSet(), 7).map { it.ability }.toSet())
    }

    /** The person is asked for a yes each time only for what doesn't say that it looks alone. */
    @Test fun `everything that sends or deletes needs a yes`() = Toolbox().on(setOf(Ability.SEND, Ability.SEND_MANY, Ability.DELETE), 7).forEach { assertFalse(it.name, it.looks) }

    @Test fun `says who wrote what`() {
        assertEquals("Sam Okafor: Hello", telling.messages(listOf(found(1, "Hello")), people, "none").sentence)
        assertEquals("You to Sam Okafor: Hello", telling.messages(listOf(found(1, "Hello", from = "")), people, "none").sentence)
        val many = telling.messages((1L..50).map { found(it, "Hi $it") }, people, "none")
        assertEquals(40, (many.data["texts"] as List<*>).size)
        assertEquals(true, many.data["cut"])
        assertEquals("never more than fit", 40, (telling.messages((1L..50).map { found(it, "Hi") }, people, "none", most = 500).data["texts"] as List<*>).size)
        assertEquals("s50", ((many.data["texts"] as List<*>).last() as Map<*, *>)["id"])
        assertEquals("none", telling.messages(emptyList(), people, "none").sentence)
    }

    @Test fun `takes the number written with last, or the mobile`() {
        assertEquals("+4681234567" to "Sam Okafor", telling.number("Sam", listOf(sam), listOf("081234567"), true, same))
        assertEquals("+46701111111" to "Sam Okafor", telling.number("Sam", listOf(sam), emptyList(), true, same))
        assertEquals("112233" to "112233", telling.number("112233", emptyList(), emptyList(), true, same))
    }

    @Test fun `never guesses whom to write to`() {
        fun why(said: String, found: List<Person>) = assertThrows(Problem::class.java) { telling.number(said, found, emptyList(), true, same) }.why
        assertEquals(Why.NOT_FOUND, why("Bo", emptyList()))
        assertEquals(Why.BAD_REQUEST, why("Sam", listOf(sam, sam.copy(id = 2, name = "Sam Lind"))))
        assertEquals(Why.BAD_REQUEST, why("Sam", listOf(sam.copy(numbers = listOf(Number("1111111"), Number("2222222"))))))
    }

    @Test fun `names nobody else to someone who may not look`() {
        fun said(found: List<Person>, mayLook: Boolean) = assertThrows(Problem::class.java) { telling.number("Sam", found, emptyList(), mayLook, same) }.message
        val two = listOf(sam, sam.copy(id = 2, name = "Sam Lind"))
        val several = listOf(sam.copy(numbers = listOf(Number("1111111"), Number("2222222"))))
        assertEquals(listOf(true, true), listOf("Lind" in said(two, true), "1111111" in said(several, true)))
        assertEquals(listOf(false, false), listOf("Lind" in said(two, false), "1111111" in said(several, false)))
    }

    @Test fun `how far back it may look is a part of what is offered`() = assertFalse(Toolbox().on(setOf(Ability.READ), 7).map { it.about } == Toolbox().on(setOf(Ability.READ), 30).map { it.about })

    @Test fun `understands a time that is to come, and no other`() {
        val now = LocalDateTime.parse("2026-12-27T12:00").toInstant(ZoneOffset.UTC).toEpochMilli()
        assertEquals("2026-12-31 18:00", telling.timeSaid(telling.time("2026-12-31 18:00", now)))
        listOf("2026-12-27 11:00", "2030-01-01 10:00", "tomorrow", "").forEach { said -> assertThrows(said, Problem::class.java) { telling.time(said, now) } }
    }
}
