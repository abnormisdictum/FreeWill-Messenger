package freewill.drawing

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import freewill.contracts.Event
import freewill.contracts.Page
import freewill.contracts.Start
import freewill.contracts.View
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What a person does on the pages reaches the app as they mean it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-port-xhdpi")
class DoingTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val done = mutableListOf<Event>()
    private var view by mutableStateOf(View())

    private fun show(first: View) { view = first; rule.setContent { FreeWillScreen(view, Sample::photo) { done += it } } }

    @Test fun `sends what is written, once, with the SIM that is shown`() {
        show(Sample.view(Page.TALK).copy(start = Start(Sample.sam.numbers)))
        rule.onNodeWithContentDescription("Message").performTextInput("On my way ")
        rule.onNodeWithContentDescription("Send").performClick()
        rule.waitForIdle()
        assertEquals(listOf(Event.Send(Sample.sam.numbers, "On my way", Sample.SIMS[1])), done.filterIsInstance<Event.Send>())
        rule.onNodeWithContentDescription("Send").assertDoesNotExist()
    }

    @Test fun `gives back what couldn't be sent`() {
        show(Sample.view(Page.TALK).copy(start = Start(Sample.sam.numbers)))
        view = view.copy(start = Start(Sample.sam.numbers, "Once more"))
        rule.onNodeWithText("Once more").assertExists()
    }

    @Test fun `keeps what is written when the conversation is left`() {
        show(Sample.view(Page.TALK).copy(start = Start(Sample.sam.numbers)))
        rule.onNodeWithContentDescription("Message").performTextInput("Half a")
        view = view.copy(trail = listOf(Page.MESSAGES), talk = null)
        rule.waitForIdle()
        assertEquals(Event.Write(Sample.sam, "Half a"), done.filterIsInstance<Event.Write>().last())
    }

    @Test fun `a tap on the SIM takes the other one for this conversation`() {
        show(Sample.view(Page.TALK))
        rule.onNodeWithContentDescription("Texts with Telenor SE").performClick()
        assertEquals(mapOf(Sample.sam.key to 1), (done.last { it is Event.Choose } as Event.Choose).choices.sims)
    }

    @Test fun `asks before it deletes`() {
        show(Sample.view(Page.TALK))
        rule.onNodeWithText("Yes! I’ll be ten minutes late though.").performTouchInput { longClick() }
        rule.onNodeWithText("Delete").performClick()
        assertTrue(done.none { it is Event.Delete })
        rule.onNodeWithText("Delete").performClick()
        assertEquals("s5", "${(done.last { it is Event.Delete } as Event.Delete).message.id}")
    }

    @Test fun `several people get it each on their own unless a group is chosen`() {
        show(Sample.view(Page.NEW))
        rule.onNodeWithText("As one group").performClick()
        rule.onNodeWithText("Send").performClick()
        assertEquals(false, (done.last { it is Event.Send } as Event.Send).apart)
    }

    @Test fun `searches while it is typed`() {
        show(Sample.view(Page.MESSAGES).copy(trail = listOf(Page.MESSAGES)))
        rule.onNodeWithContentDescription("Search").performClick()
        rule.onNodeWithContentDescription("Name, number or words").performTextInput("Thursday")
        assertEquals(Event.Search("Thursday"), done.last())
        view = Sample.found().copy(trail = listOf(Page.MESSAGES))
        rule.onNodeWithText("In messages").assertExists()
    }

    @Test fun `shows the part of a long text that was looked for`() = assertTrue(around("word ".repeat(40) + "harbour at six", "harbour").let { it.startsWith("…") && "harbour" in it })
}
