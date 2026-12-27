package freewill.finding

import freewill.contracts.Found
import freewill.contracts.Message
import freewill.contracts.MessageId
import freewill.contracts.Number
import freewill.contracts.People
import freewill.contracts.Person
import freewill.contracts.Stage
import freewill.contracts.Talk
import org.junit.Assert.assertEquals
import org.junit.Test

class FindingTest {
    private fun person(id: Long, name: String, number: String, relation: String = "") = Person(id, "$id", name, relation = relation, numbers = listOf(Number(number)))
    private val people = People(listOf(person(1, "Samuel Lind", "+46701111111"), person(2, "Ana Sam", "+46702222222"), person(3, "José Vega", "+46703333333", "Brother"), person(4, "Sam Okafor", "070-444 44 44")))
    private val finding = Finding()
    private fun talk(id: Long, number: String) = Talk(id, listOf(number))
    private val talks = listOf(talk(1, "0701111111"), talk(2, "0702222222"), talk(3, "+46703333333"), talk(4, "+46704444444"), talk(5, "AIRTEL"))

    @Test fun `whole words come first`() {
        assertEquals(listOf(2L, 4L, 1L), finding.talks("sam", talks, people).map { it.thread })
        assertEquals(listOf(2L, 4L, 1L), finding.people("sam", people).map { it.id })
    }

    @Test fun `accents, order and parts of words don't matter`() {
        assertEquals(listOf(3L), finding.talks("veg jose", talks, people).map { it.thread })
        assertEquals(listOf(5L), finding.talks("airt", talks, people).map { it.thread })
    }

    @Test fun `finds by number, however it is written`() {
        assertEquals(listOf(4L), finding.talks("070-444", talks, people).map { it.thread })
        assertEquals(listOf(4L), finding.people("0704444", people).map { it.id })
    }

    @Test fun `messages with the whole word come before newer ones`() {
        fun found(id: Long, text: String) = Found(Message(MessageId(false, id), 1, "x", text, id, Stage.ARRIVED), talks[0])
        assertEquals(listOf(3L, 1L, 4L), finding.messages("car", listOf(found(1, "The car is here"), found(3, "My car?"), found(4, "I care"))).map { it.message.id.id })
    }

    @Test fun `knows whom someone means`() {
        assertEquals(listOf(3L), finding.who("my brother", people).map { it.id })
        assertEquals(listOf(4L), finding.who("Sam Okafor", people).map { it.id })
        assertEquals(listOf(2L, 4L), finding.who("sam", people).map { it.id })
        assertEquals(emptyList<Long>(), finding.who("", people).map { it.id })
    }
}
