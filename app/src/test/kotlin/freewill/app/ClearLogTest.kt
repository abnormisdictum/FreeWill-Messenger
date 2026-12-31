package freewill.app

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import freewill.contracts.Event
import freewill.contracts.Outcome
import freewill.contracts.Page
import freewill.contracts.View
import freewill.drawing.FreeWillScreen
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The real buttons of the debug log, with the real app behind them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h891dp-port-xhdpi")
class ClearLogTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app = RuntimeEnvironment.getApplication()
    private val view = MutableStateFlow(View())
    private val news: NewsDesk = NewsDesk({ modules }) {}
    private val modules: Modules by lazy { Modules(app, view, news) { _ -> Outcome("") } }
    private val orchestrator = Orchestrator(modules, view, PostDesk(modules), Screens(app), news)

    /** The empty screen for the test isn't in the app itself. */
    init { shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java)) }

    @Test fun `Clear it empties the page and what is shared`() {
        modules.note("Something failed")
        view.value = view.value.copy(trail = listOf(Page.SETTINGS))
        orchestrator.on(Event.Go(Page.LOG))
        rule.setContent { FreeWillScreen(view.collectAsState().value, { _, _ -> null }, orchestrator::on) }
        see("Something failed")
        assertTrue("Something failed" in shared())

        rule.onNodeWithText("Clear it").performClick()
        see("The log is cleared.")
        see("Nothing yet.")
        assertFalse("Something failed" in shared())
    }

    private fun see(words: String) = rule.waitUntil(10_000) { rule.onAllNodes(hasText(words, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    /** What another app gets after a tap on "Share the log". */
    private fun shared(): String {
        rule.onNodeWithText("Share the log").performClick()
        var chooser: Intent? = null
        rule.waitUntil(10_000) { chooser = shadowOf(app).nextStartedActivity; chooser != null }
        val file = chooser!!.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)!!
        return app.contentResolver.openInputStream(file)!!.reader().readText()
    }
}
