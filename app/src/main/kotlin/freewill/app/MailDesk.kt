package freewill.app

import freewill.alerts.Line
import freewill.alerts.News
import freewill.contracts.Choices
import freewill.contracts.Draft
import freewill.contracts.Letter
import freewill.contracts.Message
import freewill.contracts.MessageId
import freewill.contracts.Notice
import freewill.contracts.Page
import freewill.contracts.People
import freewill.contracts.Problem
import freewill.contracts.Signal
import freewill.contracts.Stage
import freewill.contracts.Talk
import freewill.contracts.Trouble
import freewill.contracts.View
import freewill.contracts.endOf
import freewill.contracts.keyOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** Handles what comes from the phone's radio and from notifications, also while the app has no screen. */
class MailDesk(private val modules: Modules, private val view: MutableStateFlow<View>, private val post: PostDesk, private val screens: Screens, private val choose: (Choices) -> Unit) {

    fun on(signal: Signal) {
        modules.detail("From Android: ${signal.javaClass.simpleName}")
        when (signal) {
            is Signal.Came -> if (!isBlocked(signal.from)) tell(modules.texts.use { it.came(signal.from, signal.text, signal.at, signal.sim) })
            is Signal.Offered -> offered(signal)
            is Signal.Left -> left(signal)
            is Signal.Reached -> modules.texts.use { it.stage(signal.id, Stage.DELIVERED) }
            is Signal.Posted -> posted(signal)
            is Signal.Fetched -> fetched(signal)
            is Signal.Reply -> reply(signal)
            is Signal.Seen -> seen(signal.thread)
            is Signal.CopyCode -> modules.clipboard.use { it.copy(signal.digits, secret = true) }
            Signal.Time -> sendWaiting()
        }
    }

    private fun isBlocked(number: String) = modules.blocking.use { it.isBlocked(number) }

    /** A long text goes in parts. It is sent when the last one is, and failed when any did. */
    private fun left(signal: Signal.Left) {
        val stage = modules.texts.use { it.one(signal.id) }?.stage
        val trouble = signal.trouble
        if (trouble != null) { if (stage != Stage.FAILED) failed(signal.id, trouble) } else if (signal.last && stage == Stage.SENDING) modules.texts.use { it.stage(signal.id, Stage.SENT) }
    }

    private fun posted(signal: Signal.Posted) {
        val trouble = signal.trouble ?: REFUSED.takeUnless { modules.mms.use { it.isTaken(signal.said) } }
        if (trouble != null) return failed(signal.id, trouble)
        modules.note("${signal.id}: sent")
        modules.texts.use { it.stage(signal.id, Stage.SENT) }
    }

    private fun failed(id: MessageId, trouble: Trouble) {
        modules.note("$id: not sent, ${trouble.short}")
        explain(trouble)
        modules.texts.use { it.stage(id, Stage.FAILED) }
        val message = modules.texts.use { it.one(id) } ?: return
        val talk = talkOf(message.thread) ?: return
        if (!isOnScreen(message.thread)) modules.alerts.use { it.failed(message.thread, people().name(talk.numbers)) }
    }

    /** Tells the person what they can do about [trouble], if anything. */
    private fun explain(trouble: Trouble) { trouble.words?.let { words -> view.update { it.copy(notice = Notice(words)) } } }

    private fun offered(signal: Signal.Offered) {
        val offer = modules.mms.use { it.offer(signal.word) } ?: return
        if (isBlocked(offer.from)) return
        val id = modules.texts.use { it.offered(offer, signal.sim) } ?: return
        if (modules.choices().fetch) post.fetch(id, signal.sim) else tell(id)
    }

    private fun fetched(signal: Signal.Fetched) {
        val waiting = modules.texts.use { it.one(signal.id) } ?: return
        val content = modules.radio.use { it.fetched(signal.name) }
        val letter = if (signal.trouble == null) modules.mms.use { it.letter(content) } else null
        modules.note("${signal.id}: ${if (letter != null) "fetched, ${content.size} bytes" else "not fetched, ${signal.trouble?.short ?: "${content.size} bytes that can't be read"}"}")
        signal.trouble?.let(::explain)
        if (letter == null) { modules.texts.use { it.stage(signal.id, Stage.OFFERED) }; return tell(signal.id) }
        val (location, mark) = modules.texts.use { it.placeOf(signal.id) }
        val id = modules.texts.use { it.fetched(signal.id, letter, others(letter, waiting.sim), waiting.sim) }
        tell(id)
        modules.radio.use { it.thank(id, modules.mms.use { mms -> mms.thanks(mark) }, location, waiting.sim) }
    }

    /** Who is in the conversation of [letter] besides the person here. Sent to one number alone, that number is the person's own. */
    private fun others(letter: Letter, sim: Int): List<String> {
        val all = letter.to + letter.copies
        val choices = modules.choices()
        val own = (modules.sims.use { it.all() }.map { it.number } + choices.ownNumber.split(',')).map(::endOf).filter(String::isNotEmpty).toSet()
        val from = letter.from.ifEmpty { "Unknown" }
        if (all.size > 1) return (listOf(from) + all).filter { endOf(it) !in own }.distinctBy(::endOf).ifEmpty { listOf(from) }
        val mine = all.singleOrNull()
        if (mine != null && endOf(mine) !in own && modules.sims.use { it.all() }.find { it.id == sim }?.number.isNullOrEmpty()) choose(choices.copy(ownNumber = listOf(choices.ownNumber, mine).filter(String::isNotBlank).joinToString(",")))
        return listOf(from)
    }

    /** An answer from the notification, or the text with which a call was turned down. */
    private fun reply(signal: Signal.Reply) {
        if (signal.numbers.isEmpty() || signal.text.isBlank()) return
        seen(modules.texts.use { it.threadFor(signal.numbers) })
        try {
            post.send(signal.numbers, signal.text).problem?.let { throw it }
        } catch (problem: Problem) {
            notSent(signal.numbers, signal.text, problem)
        }
    }

    /** Nobody may be looking, so a notification says it. What isn't in the conversation as not sent becomes a draft there. */
    private fun notSent(numbers: List<String>, text: String, problem: Problem) {
        val thread = modules.texts.use { it.threadFor(numbers) }
        val written = modules.texts.use { it.messages(thread, 1) }.any { it.stage == Stage.FAILED && it.text == text }
        if (!written) modules.drafts.use { it.put(keyOf(numbers), Draft(text, numbers = numbers)) }
        modules.alerts.use { it.failed(thread, people().name(numbers)) }
        modules.note("An answer or a planned text wasn't sent", problem)
    }

    fun seen(thread: Long) {
        modules.texts.use { it.read(thread) }
        modules.alerts.use { it.clear(thread) }
    }

    /** Sends the texts whose time has come. */
    private fun sendWaiting() {
        val now = System.currentTimeMillis()
        modules.later.use { it.all() }.filter { it.at <= now }.forEach { waiting ->
            if (!modules.later.use { it.take(waiting) }) return@forEach
            try {
                val gone = post.send(waiting.numbers, waiting.text, sim = waiting.sim, apart = waiting.apart)
                if (waiting.byLauncher) gone.ids.forEach { id -> modules.marks.use { it.add(id) } }
                gone.problem?.let { throw it }
            } catch (problem: Problem) {
                notSent(waiting.numbers, waiting.text, problem)
            }
        }
        modules.later.use { it.wake() }
    }

    /** Tells the person of the message [id]: on the screen if its conversation is open there, or else by a notification. */
    private fun tell(id: MessageId) {
        val message = modules.texts.use { it.one(id) } ?: return
        if (isOnScreen(message.thread)) return seen(message.thread)
        val talk = talkOf(message.thread) ?: return
        val new = modules.texts.use { it.messages(message.thread, MOST_LINES) }.filter { it.unread }
        modules.alerts.use { it.show(news(talk, message, new)) }
    }

    private fun news(talk: Talk, last: Message, new: List<Message>): News {
        val people = people()
        val photo = talk.numbers.singleOrNull()?.let(people::who)?.photo?.takeIf(String::isNotEmpty)
        return News(
            talk.thread, talk.numbers, people.name(talk.numbers), new.map { Line(people.name(it.from), it.line, it.at) }, photo?.let { from -> modules.pictures.use { it.load(from, PHOTO) } },
            modules.codes.use { it.find(last.text) }, talk.canAnswer, talk.key in modules.choices().quiet,
        )
    }

    private fun isOnScreen(thread: Long) = screens.isInFront && view.value.let { it.page == Page.TALK && it.talk?.thread == thread }
    private fun talkOf(thread: Long): Talk? = modules.texts.use { it.talks() }.find { it.thread == thread }

    /** A message can come before the contacts were read for a screen. */
    private fun people(): People = view.value.people.takeIf { it.all.isNotEmpty() } ?: modules.people.use { it.read() }

    private companion object {
        const val MOST_LINES = 8
        const val PHOTO = 192
        val REFUSED = Trouble("refused in the phone company's answer", "The phone company refused the message with pictures.")
    }
}
