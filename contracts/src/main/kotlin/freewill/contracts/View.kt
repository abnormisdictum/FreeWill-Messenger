package freewill.contracts

enum class Page { WELCOME, MESSAGES, TALK, NEW, ABOUT, SETTINGS, LOOK, LAUNCHER, SECRET, DEEDS, LOG }

/** A short word about what happened. */
data class Notice(val text: String)

/** What to begin the message box with, and to whom it goes. Each is one of its own, also when it is the same again. */
class Start(val numbers: List<String> = emptyList(), val text: String = "")

/** Everything there is to see. The screen draws this and nothing else. */
data class View(
    /** The pages that were opened one after another. The last is the one on the screen. */
    val trail: List<Page> = listOf(Page.MESSAGES),
    /** Whether this is the app for texts that the person chose in Android, and whether it can be. */
    val isMessenger: Boolean = true,
    val canBeMessenger: Boolean = true,
    /** Whether it was asked for and didn't become it. Android then may need to be told more. */
    val refused: Boolean = false,
    val choices: Choices = Choices(),
    val people: People = People(),
    /** The conversations, the last one first; null until they were read. */
    val talks: List<Talk>? = null,
    val drafts: Map<String, Draft> = emptyMap(),
    /** A code that came just now. */
    val code: Code? = null,
    /** What is written in the search, or nothing; and what fits it. */
    val query: String = "",
    val foundTalks: List<Talk> = emptyList(),
    val found: List<Found> = emptyList(),
    /** The conversation on the screen, and its messages, the oldest first. */
    val talk: Talk? = null,
    val messages: List<Message> = emptyList(),
    /** The message to begin at; the last one if there is none. */
    val goal: MessageId? = null,
    /** Whether there are older ones that aren't shown yet. */
    val hasOlder: Boolean = false,
    /** The times that some of these speak of, and the codes in them. */
    val meetings: Map<MessageId, Meeting> = emptyMap(),
    val codes: Map<MessageId, String> = emptyMap(),
    /** The messages that the launcher sent. */
    val byLauncher: Set<MessageId> = emptySet(),
    val waiting: List<Waiting> = emptyList(),
    val start: Start = Start(),
    /** The files that go with what is being written. */
    val attached: List<Piece> = emptyList(),
    /** The people to offer for a new message. */
    val offered: List<Person> = emptyList(),
    /** Whether the person on the screen is blocked. */
    val blocked: Boolean = false,
    val sims: List<Sim> = emptyList(),
    /** The SIM that Android texts with; null when it asks every time. */
    val usualSim: Sim? = null,
    val deeds: List<Deed> = emptyList(),
    /** The last lines of the debug log. */
    val log: String = "",
    val notice: Notice? = null,
    /** A newer version of this app, while the person is asked about it. */
    val update: Update? = null,
    /** The modules that are off after they stopped working. */
    val broken: List<String> = emptyList(),
) {
    val page get() = trail.last()

    /** The SIM for the conversation called [key]: the one chosen for it, or else Android's. */
    fun simFor(key: String): Sim? = sims.find { it.id == choices.sims[key] } ?: usualSim
}

/** Where a file for a message comes from. */
enum class Source { PHOTOS, CAMERA, FILES }

/** What the person does on the screen. */
sealed interface Event {
    data class Go(val page: Page) : Event
    data object Back : Event
    /** Asks Android to make this the app for texts. */
    data object BecomeMessenger : Event
    /** Android's page about this app. */
    data object ShowAppInfo : Event
    data class Search(val query: String) : Event
    /** Opens a conversation, perhaps at a message in it. */
    data class Open(val talk: Talk, val to: Message? = null) : Event
    data object Older : Event
    /** Keeps what is written in the conversation on the screen. */
    data class Write(val talk: Talk, val text: String) : Event
    data class Attach(val source: Source) : Event
    data class Detach(val piece: Piece) : Event
    /** Sends [text] and what is attached, now or [at] a time; [apart] to each on their own. */
    data class Send(val numbers: List<String>, val text: String, val sim: Sim?, val apart: Boolean = false, val at: Long? = null) : Event
    data class Again(val message: Message) : Event
    data class Fetch(val message: Message) : Event
    data class Delete(val message: Message) : Event
    data class DeleteTalk(val talk: Talk) : Event
    data class SendWaiting(val waiting: Waiting) : Event
    data class DropWaiting(val waiting: Waiting) : Event
    data class New(val text: String = "", val pieces: List<Piece> = emptyList()) : Event
    data class FindPeople(val query: String) : Event
    data class Copy(val text: String, val secret: Boolean = false) : Event
    data class OpenPiece(val piece: Piece) : Event
    /** Saves a picture or file of a message to the phone. */
    data class Keep(val piece: Piece) : Event
    data class OpenLink(val link: String) : Event
    data class AddMeeting(val meeting: Meeting, val with: String) : Event
    data class Call(val number: String) : Event
    data class ShowPerson(val number: String) : Event
    data class Block(val number: String, val on: Boolean) : Event
    data class ShowNotifications(val talk: Talk?) : Event
    data class Choose(val choices: Choices) : Event
    data object ReadNotice : Event
    data object ClearDeeds : Event
    data object ShareLog : Event
    data object ClearLog : Event
    data object LookForUpdate : Event
    data object TakeUpdate : Event
    /** Not now: also stops one that is on its way. */
    data object LeaveUpdate : Event
    data class TryAgain(val module: String) : Event
}
