package freewill.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import freewill.contracts.Event
import freewill.drawing.FreeWillScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The one screen. It draws what there is to see and passes on what the person does. */
class MainActivity : ComponentActivity() {
    private val app get() = application as MessengerApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        app.screens.open = this
        setContent {
            val view by app.view.collectAsState()
            BackHandler(view.trail.size > 1) { app.orchestrator.on(Event.Back) }
            FreeWillScreen(view, app::photo, app.orchestrator::on)
        }
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.RESUMED) { while (true) { delay(60_000); app.orchestrator.eachMinute() } } }
        if (savedInstanceState == null) receive(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    override fun onResume() {
        super.onResume()
        app.screens.open = this
        app.screens.isInFront = true
        app.orchestrator.shown()
    }

    override fun onPause() {
        app.screens.isInFront = false
        super.onPause()
    }

    override fun onDestroy() {
        if (app.screens.open === this) app.screens.open = null
        super.onDestroy()
    }

    private fun receive(intent: Intent) { Wish.from(intent)?.let(app.orchestrator::receive) }
}
