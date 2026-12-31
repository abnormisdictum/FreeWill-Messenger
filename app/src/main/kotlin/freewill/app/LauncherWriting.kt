package freewill.app

import freewill.contracts.Draft
import freewill.contracts.MessageId
import freewill.contracts.Outcome
import freewill.contracts.Problem
import freewill.contracts.Sim
import freewill.contracts.Tool
import freewill.contracts.Waiting
import freewill.contracts.Why
import freewill.contracts.endOf
import freewill.contracts.keyOf
import freewill.tools.Asking
import freewill.tools.To

/** Plans for the launcher what writes, sends or changes messages. [LauncherDesk] has checked before that it may. [changed] is told when the screen has something else to show. */
class LauncherWriting(private val modules: Modules, private val reading: LauncherReading, private val post: PostDesk, private val changed: () -> Unit) {

    /** What [tool] will do. Who else is in the contacts is only told if the launcher [mayLook]. */
    fun plan(tool: Tool, values: Map<String, String>, mayLook: Boolean): Plan = when (tool.name) {
        "draft_text" -> draft(values.getValue("person"), whom(values.getValue("person"), mayLook), words(values))
        "send_sms" -> send(whom(values.getValue("person"), mayLook), words(values), sim(values.getValue("sim")))
        "send_later" -> sendLater(whom(values.getValue("person"), mayLook), words(values), values.getValue("time"))
        "send_group_text" -> sendMany(values.getValue("people").split(',').map(String::trim).filter(String::isNotEmpty).map { whom(it, mayLook) }.distinctBy { endOf(it.number) }, words(values), alone = values.getValue("how") == "alone")
        "mark_read" -> markRead(values.getValue("talk_id"), values.getValue("talk"))
        "delete_text" -> delete(values.getValue("text_id"), values.getValue("text"))
        else -> throw Problem("Hermoder Messenger can't do that.")
    }

    // Writing.

    /** The one number that [said] means, and whose it is. */
    private fun whom(said: String, mayLook: Boolean): To {
        val people = modules.people.use { it.read() }
        val lately = modules.texts.use { it.talks() }.mapNotNull { it.numbers.singleOrNull() }
        val (number, name) = modules.telling.use { it.number(said, modules.finding.use { finding -> finding.who(said, people) }, lately, mayLook) { one, other -> endOf(one) == endOf(other) } }
        return To(number, if (name == number) people.who(number)?.name.orEmpty() else name)
    }

    private fun nameOf(to: To) = to.name.ifEmpty { to.number }

    /** What is sent is what the person reads in the question. */
    private fun words(values: Map<String, String>) = Asking.plain(values.getValue("message"), lines = true).ifEmpty { throw Problem("The message is empty.", Why.BAD_REQUEST) }

    private fun draft(said: String, to: To, words: String): Plan {
        val key = keyOf(listOf(to.number))
        val there = modules.drafts.use { it.all() }[key]
        // The person's own words are never written over.
        if (there?.byLauncher == false) throw Problem("The user is writing to $said already. That draft stays as it is.", Why.CHANGED)
        return Plan(modules.asking.use { it.draft(to, words, instead = there != null) }) {
            modules.drafts.use { it.put(key, Draft(words, byLauncher = true, numbers = listOf(to.number))) }
            changed()
            Outcome("The draft to ${nameOf(to)} is in Hermoder Messenger. It isn’t sent.")
        }
    }

    private fun send(to: To, words: String, wanted: Sim?): Plan {
        val sim = post.simFor(listOf(to.number), wanted?.id, modules.choices())
        return Plan(modules.asking.use { it.send(to.copy(sim = nameOf(sim)), words) }) {
            marked(post.send(listOf(to.number), words, sim = sim))
            Outcome("The text to ${nameOf(to)} is on its way.")
        }
    }

    private fun sim(said: String): Sim? = if (said.isBlank()) null else modules.sims.use { it.all() }.let { sims ->
        sims.find { it.name.equals(said, ignoreCase = true) } ?: sims.singleOrNull { it.name.contains(said, ignoreCase = true) } ?: throw Problem("The SIMs are ${sims.joinToString(" and ") { it.name }.ifEmpty { "not known" }}.", Why.BAD_REQUEST)
    }

    /** What the [sim] is called; null when there is no other. */
    private fun nameOf(sim: Int): String? = modules.sims.use { it.all() }.takeIf { it.size > 1 }?.find { it.id == sim }?.name

    /** Remembers that the launcher sent these. */
    private fun marked(gone: Gone) {
        gone.ids.forEach { id -> modules.marks.use { it.add(id) } }
        changed()
        gone.problem?.let { throw it }
    }

    private fun sendLater(to: To, words: String, time: String): Plan {
        val at = modules.telling.use { it.time(time, System.currentTimeMillis()) }
        val said = modules.telling.use { it.timeSaid(at) }
        return Plan(modules.asking.use { it.sendLater(to, words, said) }) {
            modules.later.use { it.add(Waiting(0, listOf(to.number), words, at, byLauncher = true)) }
            changed()
            Outcome("The text to ${nameOf(to)} goes at $said, if the phone is on.")
        }
    }

    private fun sendMany(to: List<To>, words: String, alone: Boolean): Plan {
        if (to.size !in 2..MOST_PEOPLE) throw Problem("Name 2 to $MOST_PEOPLE people.", Why.BAD_REQUEST)
        val choices = modules.choices()
        fun simOf(numbers: List<String>) = nameOf(post.simFor(numbers, null, choices))
        val question = modules.asking.use { asking -> if (alone) asking.sendEach(to.map { it.copy(sim = simOf(listOf(it.number))) }, words) else asking.sendGroup(to, words, simOf(to.map { it.number })) }
        return Plan(question) {
            marked(post.send(to.map { it.number }, words, apart = alone))
            Outcome("The message to ${to.joinToString { nameOf(it) }} is on its way.")
        }
    }

    // Changing.

    private fun markRead(thread: String, said: String): Plan {
        val choices = modules.choices()
        val talk = modules.texts.use { it.talks() }.find { "${it.thread}" == thread && it.key !in choices.secret } ?: throw Problem("There is no such conversation. Look at the unread texts again.", Why.NOT_FOUND)
        val name = modules.people.use { it.read() }.name(talk.numbers)
        if (said.isBlank() || !name.contains(said.trim(), ignoreCase = true)) throw Problem("That conversation is with someone else. Look at the unread texts again.", Why.CHANGED)
        return Plan(modules.asking.use { it.markRead(name) }) {
            modules.texts.use { it.read(talk.thread) }
            modules.alerts.use { it.clear(talk.thread) }
            Outcome("The texts with $name are marked as read.")
        }
    }

    private fun delete(textId: String, begins: String): Plan {
        val id = MessageId.of(textId) ?: throw Problem("There is no such text.", Why.BAD_REQUEST)
        val one = reading.open(listOfNotNull(modules.texts.use { it.one(id) })).singleOrNull() ?: throw Problem("There is no such text. Read the texts again.", Why.NOT_FOUND)
        val message = one.message
        val said = begins.trim().trimEnd('…', '.')
        if (said.isEmpty() || !message.line.startsWith(said, ignoreCase = true)) throw Problem("That text begins otherwise. Read the texts again.", Why.CHANGED)
        val people = modules.people.use { it.read() }
        val name = if (message.mine) people.name(one.talk.numbers) else people.name(message.from)
        val time = modules.telling.use { it.timeSaid(message.at) }
        return Plan(modules.asking.use { it.delete(message.line, name, message.mine, time, message.pieces.map { piece -> piece.word.lowercase() }) }) {
            modules.texts.use { it.delete(id) }
            Outcome("The text is deleted.")
        }
    }

    private companion object {
        const val MOST_PEOPLE = 20
    }
}
