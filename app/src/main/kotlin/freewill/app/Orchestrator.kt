package freewill.app

import android.content.Context
import android.net.Uri
import android.os.Build
import freewill.contracts.Choices
import freewill.contracts.Code
import freewill.contracts.Draft
import freewill.contracts.Event
import freewill.contracts.Found
import freewill.contracts.Message
import freewill.contracts.Notice
import freewill.contracts.Page
import freewill.contracts.Piece
import freewill.contracts.Problem
import freewill.contracts.Signal
import freewill.contracts.Source
import freewill.contracts.Span
import freewill.contracts.Start
import freewill.contracts.Talk
import freewill.contracts.View
import freewill.contracts.Waiting
import freewill.contracts.keyOf
import freewill.door.LauncherDoor
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The main app: it starts the modules, passes what the person does to the one that handles it, and shows
 * what goes wrong. It does nothing itself. Everything here runs one after the other, off the screen's thread.
 */
class Orchestrator(private val context: Context, private val modules: Modules, private val view: MutableStateFlow<View>, private val post: PostDesk, private val screens: Screens) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val mail = MailDesk(modules, view, post, screens, ::choose)
    private val updates = UpdateKeeper(modules, view, ::choose)

    /** Bringing a newer version of the app. */
    private var updating: Job? = null

    private var watching = false
    private var reading: Job? = null

    /** How many messages of the conversation on the screen are shown. */
    private var most = PAGE

    /** What is typed is looked up on its own, so that it never waits for the rest. Only the last letters typed count. */
    private val searching = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private var search: Job? = null

    /** Starts what has work to do from the beginning. Each on its own: one that fails doesn't stop the others. */
    fun start() {
        // Before anything is drawn, so that nothing the person chooses meanwhile is lost.
        guarded { view.update { it.copy(choices = modules.choices()) } }
        run { openDoor(view.value.choices) }
        run { kept() }
        run { modules.pictures.use { it.tidy(modules.drafts.use { drafts -> drafts.all() }.values.flatMap { draft -> draft.pieces }) } }
        run { modules.radio.use { it.tidy() } }
        run { if (modules.role.use { it.isHeld }) modules.texts.use { it.giveUp(System.currentTimeMillis() - HOPE_MS) } }
        run { modules.later.use { it.wake() } }
    }

    /** Something came from the radio or a notification. [done] tells Android that the app may rest again. */
    fun receive(signal: Signal, done: () -> Unit) { run { mail.on(signal); if (signal == Signal.Time || signal is Signal.Reply) kept() }.invokeOnCompletion { done() } }

    /** The app came to the front. Android may have been told something else about it meanwhile. */
    fun shown() {
        run(::seeRole)
        run { if (view.value.isMessenger) seeSims() }
        run { view.value.talk?.takeIf { view.value.page == Page.TALK }?.let { mail.seen(it.thread) } }
    }

    fun eachMinute() {
        run { updates.lookWhenDue() }
        run { if (view.value.code != null) view.update { it.copy(code = lastCode(it.talks.orEmpty())) } }
    }

    /** The launcher wrote a draft, planned a text or changed the theme. */
    fun changedByLauncher() { run { kept(); view.update { it.copy(choices = modules.choices()) }; if (view.value.isMessenger) read(); giveDraft() } }

    /** Reads again what this app keeps itself. */
    private fun kept() = view.update { it.copy(drafts = modules.drafts.use { drafts -> drafts.all() }, waiting = modules.later.use { later -> later.all() }, byLauncher = modules.marks.use { marks -> marks.all() }) }

    /** Puts a draft of the launcher into the conversation that is open for it. */
    private fun giveDraft() {
        val talk = view.value.talk ?: return
        view.value.drafts[talk.key]?.takeIf { it.byLauncher }?.let { draft -> view.update { it.copy(start = Start(talk.numbers, draft.text)) } }
    }

    /** Shows the messages when this is the app for them, or else the way to make it that. */
    private fun seeRole() {
        val (held, available) = modules.role.use { it.isHeld to it.isAvailable }
        view.update { now ->
            val trail = if (!held) listOf(Page.WELCOME) else (now.trail - Page.WELCOME).ifEmpty { listOf(Page.MESSAGES) }
            now.copy(isMessenger = held, canBeMessenger = available, refused = now.refused && !held, trail = trail)
        }
        if (held) begin()
    }

    private fun begin() {
        if (watching) return
        watching = true
        run { screens.allow(); seeSims(); readPeople(); modules.people.use { it.watch { run { readPeople() } } } }
        read()
        modules.texts.use { it.watch(::readSoon) }
    }

    private fun seeSims() = modules.sims.use { sims -> sims.all().let { all -> view.update { it.copy(sims = all, usualSim = sims.usual(all)) } } }

    private fun readPeople() {
        val people = modules.people.use { it.read() }
        modules.pictures.use { it.forget() }
        view.update { it.copy(people = people) }
    }

    /** What another app or a notification wants. */
    fun receive(wish: Wish) = run {
        seeRole()
        if (!view.value.isMessenger) return@run
        when (wish) {
            is Wish.Open -> talks().find { it.thread == wish.thread }?.let { open(it) }
            is Wish.Write -> if (wish.numbers.isEmpty()) new(wish.text, emptyList()) else open(talkWith(wish.numbers), wish.text)
            is Wish.Share -> new(wish.text, wish.files)
        }
    }

    private fun talks(): List<Talk> { if (view.value.talks == null) read(); return view.value.talks.orEmpty() }

    /** The conversation with [numbers], also when nothing was written in it yet. */
    private fun talkWith(numbers: List<String>): Talk = modules.texts.use { it.threadFor(numbers) }.let { thread -> talks().find { it.thread == thread } ?: Talk(thread, numbers) }

    /** Does what the person wants. What they type and choose shows at once; the rest is done in turn. */
    fun on(event: Event) {
        if (event !is Event.Write && event !is Event.Search && event !is Event.FindPeople) modules.detail("The person: ${event.javaClass.simpleName}${(event as? Event.Go)?.page ?: ""}")
        when (event) {
            is Event.Search -> { view.update { it.copy(query = event.query) }; search { look(event.query) } }
            is Event.FindPeople -> search { view.update { now -> now.copy(offered = modules.finding.use { it.people(event.query, now.people) }) } }
            is Event.Choose -> { view.update { it.copy(choices = event.choices) }; inTurn(event) }
            else -> inTurn(event)
        }
    }

    private fun search(job: () -> Unit) {
        search?.cancel()
        search = searching.launch { guarded(job) }
    }

    private fun inTurn(event: Event) = run {
        when (event) {
            is Event.Go -> go(event.page)
            Event.Back -> back()
            Event.BecomeMessenger -> { screens.becomeMessenger(modules.role.use { it.question() }); view.update { it.copy(refused = true) }; seeRole() }
            Event.ShowAppInfo -> modules.links.use { it.show(screens.appInfo()) }
            is Event.Search, is Event.FindPeople -> Unit // done already
            is Event.Open -> open(if (event.talk.thread == NOT_BEGUN) talkWith(event.talk.numbers) else event.talk, to = event.to)
            Event.Older -> { most += PAGE; readTalk() }
            is Event.Write -> write(event.talk, event.text)
            is Event.Attach -> attach(event.source)
            is Event.Detach -> { view.update { it.copy(attached = it.attached - event.piece) }; modules.pictures.use { it.drop(listOf(event.piece)) }; keepAttached() }
            is Event.Send -> send(event)
            is Event.Again -> { post.again(event.message.id, talk().numbers).problem?.let { say(it.message) }; readTalk() }
            is Event.Fetch -> { post.fetch(event.message.id, event.message.sim); readTalk() }
            is Event.Delete -> { modules.texts.use { it.delete(event.message.id) }; read() }
            is Event.DeleteTalk -> deleteTalk(event.talk)
            is Event.SendWaiting -> if (modules.later.use { it.take(event.waiting) }) { kept(); send(Event.Send(event.waiting.numbers, event.waiting.text, view.value.sims.find { it.id == event.waiting.sim }, event.waiting.apart)) }
            is Event.DropWaiting -> { modules.later.use { it.take(event.waiting) }; kept() }
            is Event.New -> new(event.text, event.pieces.map { Uri.parse(it.where) })
            is Event.Copy -> { modules.clipboard.use { it.copy(event.text, event.secret) }; if (Build.VERSION.SDK_INT < 33) say("Copied.") }
            is Event.OpenPiece -> modules.links.use { it.file(event.piece) }
            is Event.Keep -> { modules.pictures.use { it.save(event.piece) }; say(if (event.piece.isPicture) "Saved to your pictures." else "Saved to your downloads.") }
            is Event.OpenLink -> modules.links.use { it.website(event.link) }
            is Event.AddMeeting -> modules.links.use { it.meeting(event.meeting, event.with) }
            is Event.Call -> modules.links.use { it.call(event.number) }
            is Event.ShowPerson -> modules.links.use { links -> links.person(view.value.people.who(event.number)?.let { person -> modules.people.use { it.cardOf(person) } }, event.number) }
            is Event.Block -> { modules.blocking.use { it.block(event.number, event.on) }; view.update { it.copy(blocked = event.on) } }
            is Event.ShowNotifications -> modules.links.use { it.notifications() }
            is Event.Choose -> choose(view.value.choices) // something newer may have been chosen since
            Event.ReadNotice -> view.update { it.copy(notice = null) }
            Event.ShareLog -> modules.logbook.use { it.share() }
            Event.ClearLog -> { modules.logbook.use { it.clear() }; seeLog(); say("The log is cleared.") }
            Event.ClearDeeds -> { modules.diary.use { it.clear() }; seeDeeds() }
            Event.LookForUpdate -> { say("Asking GitHub."); if (updates.look()) view.update { it.copy(notice = null) } else say("You have the newest version.") }
            Event.TakeUpdate -> updating = run { updates.install() }
            Event.LeaveUpdate -> { updating?.cancelAndJoin(); updates.later() }
            is Event.TryAgain -> { modules.tryAgain(event.module); read() }
        }
    }

    // Where the person is.

    private fun go(page: Page) {
        if (page == Page.NEW) return new("", emptyList())
        view.update { it.at(if (page == Page.MESSAGES) listOf(page) else it.trail - page + page) }
        if (page == Page.DEEDS) seeDeeds()
        if (page == Page.LOG) seeLog()
    }

    private fun back() {
        letGo(view.value.trail.dropLast(1))
        view.update { if (it.trail.size > 1) it.at(it.trail.dropLast(1)) else it }
    }

    /** The view with this [trail]. The conversation that is no longer in it is let go. */
    private fun View.at(trail: List<Page>) = if (Page.TALK in trail) copy(trail = trail) else copy(trail = trail, talk = null, messages = emptyList(), attached = if (Page.NEW in trail) attached else emptyList())

    /** What was attached to a new message that is left goes; that of a conversation stays in its draft. */
    private fun letGo(trail: List<Page>) { if (view.value.page == Page.NEW && Page.NEW !in trail) modules.pictures.use { it.drop(view.value.attached) } }

    private fun seeDeeds() = modules.diary.use { diary -> view.update { it.copy(deeds = diary.read()) } }

    private fun seeLog() = modules.logbook.use { log -> view.update { it.copy(log = log.latest(MOST_LOG)) } }

    /** Opens [talk] with its draft, or with [text] to send, at the message [to] or else at the end. */
    private fun open(talk: Talk, text: String = "", to: Message? = null) {
        letGo(listOf(Page.MESSAGES))
        most = PAGE
        val draft = view.value.drafts[talk.key] ?: Draft()
        val blocked = talk.numbers.singleOrNull()?.let { number -> modules.blocking.use { it.isBlocked(number) } } == true
        val messages = messagesUpTo(talk.thread, to)
        view.update { it.copy(trail = listOf(Page.MESSAGES, Page.TALK), talk = talk, start = Start(talk.numbers, text.ifEmpty { draft.text }), attached = draft.pieces, blocked = blocked, goal = to?.id) }
        show(messages)
        mail.seen(talk.thread)
    }

    /** The last messages of [thread], and as many before them as it takes to have [to] among them. */
    private fun messagesUpTo(thread: Long, to: Message?): List<Message> {
        while (true) {
            val messages = modules.texts.use { it.messages(thread, most) }
            if (to == null || messages.size < most || messages.first().at < to.at) return messages
            most *= 2
        }
    }

    /** Begins a new message, with copies of [files]. */
    private fun new(text: String, files: List<Uri>) {
        letGo(listOf(Page.MESSAGES))
        val pieces = files.map { file -> modules.pictures.use { it.hold(file) } }
        view.update { it.copy(trail = listOf(Page.MESSAGES, Page.NEW), talk = null, start = Start(text = text), attached = pieces, offered = emptyList()) }
    }

    // What there is to see.

    private fun talk(): Talk = view.value.talk ?: throw Problem("That conversation is closed.")

    private fun read() {
        val talks = modules.texts.use { it.talks() }.let { begun(it) + it }
        modules.detail("${talks.size} conversations, the last one failed: ${talks.firstOrNull()?.failed}")
        view.update { now -> now.copy(talks = talks, code = lastCode(talks), talk = now.talk?.let { open -> talks.find { it.thread == open.thread } ?: open }) }
        readTalk()
    }

    /** Those to whom something is written or waits to be sent, but with whom there is no conversation in [talks] yet. */
    private fun begun(talks: List<Talk>): List<Talk> {
        val there = talks.map { it.key }.toSet()
        val whom = view.value.drafts.values.map { it.numbers } + view.value.waiting.filter { it.numbers.size == 1 || !it.apart }.map { it.numbers }
        return whom.filter { it.isNotEmpty() && keyOf(it) !in there }.distinctBy(::keyOf).map { Talk(NOT_BEGUN, it) }
    }

    private fun readTalk() {
        val talk = view.value.talk ?: return
        show(modules.texts.use { it.messages(talk.thread, most) })
        if (screens.isInFront && view.value.page == Page.TALK && view.value.messages.any { it.unread }) mail.seen(talk.thread)
    }

    /** Shows [messages], with the times and codes that they speak of. */
    private fun show(messages: List<Message>) {
        val now = System.currentTimeMillis()
        val theirs = messages.filterNot { it.mine }
        modules.detail("Shows ${messages.size} messages. The last: ${messages.takeLast(3).joinToString { "${it.id} ${it.stage}" }}")
        val meetings = modules.dates.use { dates -> theirs.mapNotNull { one -> dates.find(one.text, one.at, now)?.let { one.id to it } }.toMap() }
        val codes = modules.codes.use { codes -> theirs.mapNotNull { one -> codes.find(one.text)?.let { one.id to it } }.toMap() }
        view.update { it.copy(messages = messages, hasOlder = messages.size >= most, meetings = meetings, codes = codes, byLauncher = modules.marks.use { marks -> marks.all() }) }
    }

    /** The code that came within the last minutes, for the top of the list. */
    private fun lastCode(talks: List<Talk>): Code? {
        val new = modules.texts.use { it.during(Span(System.currentTimeMillis() - CODE_MS, Long.MAX_VALUE), null, PAGE) }.filterNot { it.mine }.sortedByDescending { it.at }
        return new.firstNotNullOfOrNull { message ->
            val digits = modules.codes.use { it.find(message.text) } ?: return@firstNotNullOfOrNull null
            talks.find { it.thread == message.thread }?.let { Code(digits, message, it) }
        }
    }

    /** One message makes Android call many times, so this waits for the last. */
    private fun readSoon() {
        reading?.cancel()
        reading = scope.launch { delay(CALM_MS); guarded { read() } }
    }

    /** Looks for [query] in the names and in all messages. */
    private fun look(query: String) {
        val now = view.value
        val talks = now.talks.orEmpty()
        val byName = modules.finding.use { it.talks(query, talks, now.people) }
        view.update { if (it.query == query) it.copy(foundTalks = byName, found = if (query.isBlank()) emptyList() else it.found) else it }
        if (query.isBlank()) return
        val threads = talks.associateBy { it.thread }
        val found = modules.texts.use { it.search(query, MOST_FOUND) }.mapNotNull { message -> threads[message.thread]?.let { Found(message, it) } }
        val ranked = modules.finding.use { it.messages(query, found) }
        view.update { if (it.query == query) it.copy(found = ranked) else it }
    }

    private fun choose(choices: Choices) {
        modules.settings.use { it.write(choices) }
        view.update { it.copy(choices = choices) }
        openDoor(choices)
    }

    /** The door for the launcher is open while it may do anything at all. */
    private fun openDoor(choices: Choices) = LauncherDoor.open(context, choices.abilities.isNotEmpty())

    // Writing.

    /** Keeps what is written. A draft of the launcher is the person's own once they change it. */
    private fun write(talk: Talk, text: String) {
        val old = view.value.drafts[talk.key] ?: Draft()
        if (text != old.text) keep(talk.key, Draft(text, if (view.value.talk?.key == talk.key) view.value.attached else old.pieces, numbers = talk.numbers))
    }

    private fun keep(key: String, draft: Draft) = modules.drafts.use { drafts -> drafts.put(key, draft).let { all -> view.update { it.copy(drafts = all) } } }

    private fun keepAttached() { view.value.talk?.let { keep(it.key, (view.value.drafts[it.key] ?: Draft()).copy(pieces = view.value.attached, numbers = it.numbers)) } }

    private suspend fun attach(source: Source) {
        val files = when (source) {
            Source.PHOTOS -> screens.photos()
            Source.CAMERA -> listOfNotNull(screens.camera(modules.pictures.use { it.placeForCamera() }))
            Source.FILES -> listOfNotNull(screens.file())
        }
        files.forEach { file -> modules.pictures.use { it.hold(file) }.let { piece -> view.update { it.copy(attached = it.attached + piece) } } }
        keepAttached()
    }

    /** Sends what was written. When it can't go at all, it is given back to the person. */
    private fun send(event: Event.Send) {
        val attached = view.value.attached
        try {
            if (event.at == null) sendNow(event, attached) else sendLater(event, event.at!!, attached)
        } catch (problem: Problem) {
            view.update { it.copy(start = Start(event.numbers, event.text)) }
            throw problem
        }
    }

    private fun sendNow(event: Event.Send, attached: List<Piece>) {
        val gone = post.send(event.numbers, event.text, attached, event.sim?.id, event.apart)
        done(event, attached)
        if (view.value.page == Page.NEW) gone.ids.singleOrNull()?.let { id -> modules.texts.use { it.one(id) } }?.let { open(Talk(it.thread, event.numbers)) } ?: go(Page.MESSAGES)
        read()
        gone.problem?.let { say(it.message) }
    }

    private fun sendLater(event: Event.Send, at: Long, attached: List<Piece>) {
        if (attached.isNotEmpty()) throw Problem("Only words can be sent later. Take the picture or file off first.")
        if (at <= System.currentTimeMillis()) throw Problem("That time has passed.")
        val waiting = modules.later.use { it.add(Waiting(0, event.numbers, event.text, at, event.sim?.id, event.apart)) }
        view.update { it.copy(waiting = waiting) }
        done(event, attached)
        if (view.value.page == Page.NEW) if (event.numbers.size == 1 || !event.apart) open(talkWith(event.numbers)) else go(Page.MESSAGES)
        say("It will be sent then, if your phone is on.")
    }

    /** What was sent is no draft any more. */
    private fun done(event: Event.Send, attached: List<Piece>) {
        keep(keyOf(event.numbers), Draft())
        view.update { it.copy(attached = emptyList()) }
        modules.pictures.use { it.drop(attached) }
    }

    private fun deleteTalk(talk: Talk) {
        modules.texts.use { it.deleteAll(talk.thread) }
        view.value.drafts[talk.key]?.let { draft -> modules.pictures.use { it.drop(draft.pieces) } }
        keep(talk.key, Draft())
        view.value.waiting.filter { keyOf(it.numbers) == talk.key }.forEach { waiting -> modules.later.use { it.take(waiting) } }
        kept()
        view.update { it.at(listOf(Page.MESSAGES)) }
        read()
    }

    private fun say(text: String) = view.update { it.copy(notice = Notice(text)) }

    private fun run(job: suspend () -> Unit): Job = scope.launch { guarded { job() } }

    /** Shows what goes wrong instead of stopping the app. */
    private inline fun guarded(job: () -> Unit) = try {
        job()
    } catch (stopped: CancellationException) {
        throw stopped
    } catch (problem: Problem) {
        modules.detail("Told the person: ${problem.why}, from ${problem.stackTrace.firstOrNull()}")
        say(problem.message)
    } catch (fault: Exception) {
        modules.note("Something unexpected went wrong", fault)
        say("Something went wrong. Please try again.")
    }

    private companion object {
        const val PAGE = 100
        const val MOST_LOG = 6_000
        const val NOT_BEGUN = -1L
        const val MOST_FOUND = 200
        const val CALM_MS = 300L

        /** How long a code stands at the top of the list. */
        const val CODE_MS = 10 * 60_000L

        /** After this long, a message that is still on its way won't get there. */
        const val HOPE_MS = 60 * 60_000L
    }
}
