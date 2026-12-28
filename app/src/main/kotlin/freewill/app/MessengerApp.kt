package freewill.app

import android.app.Application
import android.graphics.Bitmap
import freewill.contracts.Answerer
import freewill.contracts.Problem
import freewill.contracts.Signal
import freewill.contracts.SignalListener
import freewill.contracts.View
import kotlinx.coroutines.flow.MutableStateFlow

/** Holds what lives as long as the app does, so that turning the phone or leaving the screen loses nothing. */
class MessengerApp : Application(), Answerer, SignalListener {
    val view = MutableStateFlow(View())
    val screens by lazy { Screens(this) }
    val modules: Modules by lazy { Modules(this, view) { tool, values -> desk.run(tool, values) } }
    private val post by lazy { PostDesk(modules) }
    private val desk by lazy { LauncherDesk(modules, post, orchestrator::changedByLauncher) }
    val orchestrator: Orchestrator by lazy { modules.logbook.use { it.watchCrashes() }; Orchestrator(this, modules, view, post, screens).also(Orchestrator::start) }

    override fun on(signal: Signal, done: () -> Unit) = orchestrator.receive(signal, done)

    /** The picture at [from] for the screen; none when the module for pictures has a fault. */
    fun photo(from: String, side: Int): Bitmap? = try {
        modules.pictures.use { it.load(from, side) }
    } catch (_: Problem) {
        null
    }

    override fun answer(caller: String?, uid: Int, message: String): String {
        if (!modules.security.use { it.isLauncher(caller, uid) }) throw SecurityException("Only LocalAI Launcher may ask this.")
        return modules.mcp.use { it.answer(message) }
    }
}
