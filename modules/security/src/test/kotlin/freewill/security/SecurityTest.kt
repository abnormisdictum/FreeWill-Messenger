package freewill.security

import freewill.contracts.Choices
import freewill.contracts.Message
import freewill.contracts.MessageId
import freewill.contracts.Stage
import freewill.contracts.Talk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SecurityTest {
    private val day = 24 * 60 * 60 * 1000L
    private val now = 100 * day
    private val sam = Talk(1, listOf("+46701111111"))
    private val priya = Talk(2, listOf("+46702222222"))
    private fun message(id: Long, thread: Long, text: String, days: Long) = Message(MessageId(false, id), thread, "x", text, now - days * day, Stage.ARRIVED)

    @Test fun `the launcher sees no codes, nothing hidden and nothing old`() {
        val all = listOf(message(1, 1, "Hello", 1), message(2, 1, "code", 1), message(3, 2, "Hidden", 1), message(4, 1, "Old", 9), message(5, 3, "No such conversation", 1))
        // It is hidden also when the number is written otherwise.
        val seen = Security.forLauncher(all, listOf(sam, priya), Choices(secret = setOf(Talk(9, listOf("0702222222")).key)), now) { it == "code" }
        assertEquals(listOf(1L), seen.map { it.message.id.id })
    }

    @Test fun `nobody else passes for the launcher`() {
        val security = Security(RuntimeEnvironment.getApplication())
        assertFalse(security.isLauncher("org.example", 10_001))
        assertFalse(security.isLauncher(Security.LAUNCHER, 10_001))
        assertFalse(security.isLauncher(null, 0))
    }
}
