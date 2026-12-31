package freewill.app

import freewill.announcing.LauncherLine
import freewill.contracts.Listening
import freewill.contracts.Newsroom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Tells the launcher that it has other tools here than before, if it listens. The app never waits for it, and does the same without it. */
class NewsDesk(private val modules: () -> Modules, private val door: (Boolean) -> Unit) : Newsroom {
    private val sending = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    override var listening: Listening?
        get() = modules().line.use { it.listening }
        set(value) {
            if (value != listening) modules().note("The launcher listens" + if (value == null) " no more" else ", also for other tools: ${value.ofTools}")
            modules().line.use { it.listening = value }
        }

    /**
     * What the launcher may do here may be another way now. It is told so, and its door is open while it may do anything at all.
     * The last news go out before the door shuts, and nothing works behind it meanwhile.
     */
    fun settled() {
        sending.launch {
            quietly {
                val mayDo = modules().choices().switches.isNotEmpty()
                if (mayDo) door(true)
                quietly { tellTools() }
                if (!mayDo) door(false)
            }
        }
    }

    private fun tellTools() {
        if (!modules().line.use { it.isOther(modules().mcp.use { mcp -> mcp.offer() }) }) return
        val listening = listening
        val whyNot = if (listening?.ofTools != true) "it doesn't want to hear that" else send(modules().mcp.use { it.toolsChanged(listening) })
        modules().note("The launcher has other tools now. " + if (whyNot == null) "It was told" else "It wasn't told: $whyNot")
    }

    /** Hands [message] to the launcher. Gives why that couldn't be done, or null when it was. */
    private fun send(message: String): String? {
        if (!modules().security.use { it.isLaunchers(LauncherLine.DOOR) }) return "its door for news is closed, or it isn't the real launcher"
        modules().line.use { it.send(message) }
        return null
    }

    /** Whatever goes wrong with the launcher is no matter of the person's. */
    private inline fun quietly(job: () -> Unit) = try {
        job()
    } catch (fault: Exception) {
        modules().note("The launcher couldn't be told", fault)
    }
}
