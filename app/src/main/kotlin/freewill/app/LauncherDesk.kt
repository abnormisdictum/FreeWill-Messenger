package freewill.app

import freewill.contracts.Ability
import freewill.contracts.AskToRead
import freewill.contracts.Asked
import freewill.contracts.Consent
import freewill.contracts.Outcome
import freewill.contracts.Problem
import freewill.contracts.Question
import freewill.contracts.Reply
import freewill.contracts.Said
import freewill.contracts.Theme
import freewill.contracts.Why

/**
 * Decides whether something is done for Alfodr Launcher. The order of the checks is that of the link's description, 14.4: what is
 * switched off is refused before anything else is said about it, and the person is never asked about what can't work.
 * [changed] is told when the screen has something else to show.
 */
class LauncherDesk(private val modules: Modules, post: PostDesk, private val changed: () -> Unit) {
    private val reading = LauncherReading(modules)
    private val writing = LauncherWriting(modules, reading, post, changed)
    private val notes = LauncherNotes(modules)

    /** Does what is [asked], or gives the question that the person has to answer first. */
    fun answer(asked: Asked): Reply {
        val reply = try {
            checked(asked)
        } catch (problem: Problem) {
            Outcome(problem.message, why = problem.why)
        }
        notes.note(asked, reply)
        return reply
    }

    private fun checked(asked: Asked): Reply {
        val agreed = (asked.consent as? Consent.Answered)?.let { agreed(asked, it) }
        checkAllowed(asked)
        val plan = plan(asked)
        val question = if (asked.tool.looks) modules.asking.use { if (inChat(asked)) it.readAll() else it.read(asked.tool.name, asked.values) } else plan.question
        if (agreed != null && agreed != question) throw Problem("It is no longer what the user said yes to. Nothing was done. Look it up again.", Why.CHANGED)
        if (agreed == null && question != null && needsYes(asked)) return Question(modules.consents.use { it.make(asked.tool.name, asked.values, question) }, question)
        if (agreed != null && asked.tool.looks && inChat(asked)) modules.readers.use { it.allow(asked.chat, asked.tool.part) }
        return plan.act()
    }

    /** The question that the person said yes to. The code is used up here, whatever they said. */
    private fun agreed(asked: Asked, answered: Consent.Answered): String {
        val question = modules.consents.use { it.take(answered.code, asked.tool.name, asked.values) } ?: throw Problem("That yes is no longer valid. Nothing was done now. Tell the user.", Why.EXPIRED)
        return when (answered.said) {
            Said.YES -> question
            Said.NO -> throw Problem("The user said no. Nothing was done. Do not ask again unless the user brings it up.", Why.DECLINED)
            Said.NOTHING -> throw Problem("The user did not answer. Nothing was done. Do not try again by yourself.", Why.NO_ANSWER)
        }
    }

    private fun checkAllowed(asked: Asked) {
        val tool = asked.tool
        if (tool.ability !in modules.choices().switches) throw Problem("Access denied. The user has switched off “${tool.title}” in Hermoder Messenger. Do not try again or look for another way. Tell the user.", Why.OFF)
        if (modules.security.use { it.isLocked }) throw Problem("Unlock your phone first.", Why.LOCKED)
        if (tool.ability != Ability.THEME && !modules.role.use { it.isHeld }) throw Problem("Hermoder Messenger isn’t the app for messages on this phone.", Why.NO_ACCESS)
        asked.wrong?.let { throw Problem(it, Why.BAD_REQUEST) }
    }

    private fun needsYes(asked: Asked): Boolean = when {
        asked.consent == Consent.Given || asked.tool.launcherOnly -> false
        asked.tool.looks -> !mayRead(asked)
        else -> true
    }

    /** Whether the person lets the assistant read without another question. */
    private fun mayRead(asked: Asked): Boolean = asked.consent == Consent.Given || modules.choices().askToRead == AskToRead.NEVER || inChat(asked) && modules.readers.use { it.may(asked.chat, asked.tool.part) }

    /** Whether one yes to reading is for the whole chat. */
    private fun inChat(asked: Asked) = asked.chat.isNotEmpty() && modules.choices().askToRead == AskToRead.ONCE_PER_CHAT

    private fun plan(asked: Asked): Plan = when {
        asked.tool.ability == Ability.THEME -> Plan { theme(asked.values.getValue("theme")) }
        asked.tool.looks -> reading.plan(asked.tool, asked.values)
        else -> writing.plan(asked.tool, asked.values, mayLook = mayRead(asked) && Ability.READ in modules.choices().switches)
    }

    private fun theme(name: String): Outcome {
        modules.settings.use { it.write(it.read().copy(theme = Theme.valueOf(name.uppercase()))) }
        changed()
        return Outcome("Hermoder Messenger has the theme $name now.")
    }
}
