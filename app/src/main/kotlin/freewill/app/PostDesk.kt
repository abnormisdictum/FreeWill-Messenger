package freewill.app

import freewill.contracts.Choices
import freewill.contracts.MessageId
import freewill.contracts.Part
import freewill.contracts.Piece
import freewill.contracts.Problem
import freewill.contracts.Stage
import freewill.contracts.Why
import freewill.contracts.keyOf
import java.util.UUID

/** The messages that were written down to go, and why one of them was refused, if so. It then stands in its conversation as not sent. */
class Gone(val ids: List<MessageId>, val problem: Problem? = null)

/** Leads a message that goes through the modules for it: written down first, then handed to the radio, so that none is lost on the way. */
class PostDesk(private val modules: Modules) {

    /** Sends [text] and [pieces]: to all [numbers] as one group, or [apart] to each on their own. */
    fun send(numbers: List<String>, text: String, pieces: List<Piece> = emptyList(), sim: Int? = null, apart: Boolean = false): Gone {
        if (numbers.isEmpty() || text.isBlank() && pieces.isEmpty()) throw Problem("There is nothing to send, or nobody to send it to.", Why.BAD_REQUEST)
        val choices = modules.choices()
        // All that can be wrong beforehand comes first, so that either everything is written down to go or nothing is.
        val parts = if (pieces.isEmpty() && (apart || numbers.size == 1)) null else parts(text, pieces, simFor(numbers, sim, choices))
        val each = (if (apart) numbers.map(::listOf) else listOf(numbers)).map { it to simFor(it, sim, choices) }
        return gone(each.map { (to, by) -> if (parts == null) text(to.single(), text, by, choices) else letter(to, parts, by, choices) })
    }

    private fun gone(all: List<Gone>) = Gone(all.flatMap { it.ids }, all.firstNotNullOfOrNull { it.problem })

    /** The SIM to send with: [wanted], or the one chosen for this conversation, or Android's. */
    private fun simFor(numbers: List<String>, wanted: Int?, choices: Choices): Int {
        val sims = modules.sims.use { it.all() }
        val sim = sims.find { it.id == wanted } ?: sims.find { it.id == choices.sims[keyOf(numbers)] } ?: modules.sims.use { it.usual(sims) }
        if (sim == null && sims.size > 1) throw Problem("Android is set to ask which SIM to text with. Tap the SIM beside the message to choose one.", Why.BAD_REQUEST)
        return sim?.id ?: NO_SIM
    }

    private fun text(to: String, text: String, sim: Int, choices: Choices): Gone {
        val id = modules.texts.use { it.going(to, text, sim, choices.reports) }
        modules.note("$id: a text of ${text.length} letters goes with SIM $sim")
        return launched(id) { modules.radio.use { it.send(id, to, text, sim, choices.reports) } }
    }

    private fun parts(text: String, pieces: List<Piece>, sim: Int): List<Part> {
        val words = listOf(Part("text/plain", text.toByteArray(), "text.txt")).filter { text.isNotBlank() }
        val room = modules.radio.use { it.room(sim) } - ROOM_FOR_HEADS
        return modules.pictures.use { it.parts(pieces, room - text.toByteArray().size) } + words
    }

    private fun letter(to: List<String>, parts: List<Part>, sim: Int, choices: Choices): Gone {
        val mark = "T${UUID.randomUUID().toString().filter { it != '-' }.take(24)}"
        val content = modules.mms.use { it.toSend(to, parts, mark, choices.reports) }
        val id = modules.texts.use { it.going(to, parts, mark, sim) }
        modules.note("$id: a message with ${parts.joinToString { "${it.type} of ${it.content.size} bytes" }} goes to ${to.size} with SIM $sim, which takes ${modules.radio.use { it.room(sim) }} bytes")
        return launched(id) { modules.radio.use { it.send(id, content, sim) } }
    }

    private fun launched(id: MessageId, send: () -> Unit): Gone = try {
        send()
        Gone(listOf(id))
    } catch (problem: Problem) {
        modules.note("$id: Android refused it", problem)
        modules.texts.use { it.stage(id, Stage.FAILED) }
        Gone(listOf(id), problem)
    }

    /** Sends a message again that wasn't sent. */
    fun again(id: MessageId, numbers: List<String>): Gone {
        val message = modules.texts.use { it.one(id) } ?: throw Problem("That message is gone.", Why.NOT_FOUND)
        val choices = modules.choices()
        val sim = simFor(numbers, message.sim, choices)
        val gone = if (id.mms) modules.texts.use { it.again(id) }.let { (to, parts) -> letter(to.ifEmpty { numbers }, parts, sim, choices) } else text(numbers.single(), message.text, sim, choices)
        modules.texts.use { it.delete(id) }
        return gone
    }

    /** Has the message [id] fetched, which waits at the phone company. */
    fun fetch(id: MessageId, sim: Int) {
        val (location, _) = modules.texts.use { it.placeOf(id) }
        modules.note("$id: is fetched with SIM $sim")
        modules.texts.use { it.stage(id, Stage.FETCHING) }
        try {
            modules.radio.use { it.fetch(id, location, sim) }
        } catch (problem: Problem) {
            modules.texts.use { it.stage(id, Stage.OFFERED) }
            throw problem
        }
    }

    private companion object {
        const val NO_SIM = -1

        /** What a message takes besides the pictures and words in it. */
        const val ROOM_FOR_HEADS = 4 * 1024
    }
}
