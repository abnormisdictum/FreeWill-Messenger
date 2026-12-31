package freewill.app

import android.content.Context
import android.content.Intent
import android.util.Log
import freewill.alerts.Alerts
import freewill.blocking.Blocking
import freewill.clipboard.Clipboard
import freewill.announcing.LauncherLine
import freewill.codes.Codes
import freewill.consent.Readers
import freewill.contracts.Asked
import freewill.contracts.Newsroom
import freewill.contracts.Problem
import freewill.contracts.Reply
import freewill.contracts.View
import freewill.dates.Dates
import freewill.diary.Diary
import freewill.drafts.Drafts
import freewill.finding.Finding
import freewill.github.GitHub
import freewill.later.Later
import freewill.links.Links
import freewill.logbook.Logbook
import freewill.marks.Marks
import freewill.mcp.Mcp
import freewill.mms.Mms
import freewill.people.Contacts
import freewill.pictures.Pictures
import freewill.radio.Radio
import freewill.role.Role
import freewill.security.Security
import freewill.settings.SettingsHandler
import freewill.sims.Sims
import freewill.texts.Texts
import freewill.tools.Asking
import freewill.tools.Past
import freewill.tools.Telling
import freewill.tools.Toolbox
import freewill.updates.Installer
import freewill.updates.Releases
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** Every module, each in its own [Slot]. This is the only place that knows how they are made and what each is handed. */
class Modules(context: Context, private val view: MutableStateFlow<View>, news: Newsroom, run: (Asked) -> Reply) {
    private val slots = mutableListOf<Slot<*>>()

    val logbook: Slot<Logbook> = slot("Debug log", { text, fault -> Log.e("HermoderMessenger", text, fault) }) { Logbook(context) { view.value.choices.verbose } }
    val role = slot("App for messages") { Role(context) }
    val texts = slot("Messages") { Texts(context) }
    val radio = slot("Sending") { Radio(context) }
    val mms = slot("Messages with pictures") { Mms() }
    val sims = slot("SIMs") { Sims(context) }
    val people = slot("Contacts") { Contacts(context) }
    val pictures = slot("Pictures") { Pictures(context) }
    val finding = slot("Search") { Finding() }
    val codes = slot("Codes") { Codes() }
    val dates = slot("Dates") { Dates() }
    val drafts = slot("Drafts") { Drafts(File(context.filesDir, "drafts.json")) }
    val later = slot("Sending later") { Later(context, File(context.filesDir, "later.json")) }
    val marks = slot("Marks") { Marks(File(context.filesDir, "by-launcher.txt")) }
    val blocking = slot("Blocked numbers") { Blocking(context) }
    val alerts = slot("Notifications") { Alerts(context, Intent(context, MainActivity::class.java)) }
    val clipboard = slot("Copying") { Clipboard(context) }
    val links = slot("Other apps") { Links(context) }
    val settings = slot("Settings") { SettingsHandler(context) }
    val diary = slot("What the launcher did") { Diary(File(context.filesDir, "deeds.txt")) }
    val security = slot("Security") { Security(context) }
    val toolbox = slot("Tools") { Toolbox() }
    val asking = slot("Questions") { Asking() }
    val consents = slot("Codes for a yes") { freewill.consent.Codes() }
    val readers = slot("Who may read") { Readers() }
    val telling = slot("Answers") { Telling() }
    val past = slot("Times") { Past() }
    val github = slot("GitHub") { GitHub() }
    val releases = slot("Releases") { Releases(BuildConfig.VERSION_NAME, "https://api.github.com/repos/$REPOSITORY/releases/latest", "https://github.com/$REPOSITORY/releases/download/") { version -> "Hermoder-Messenger-$version.apk" } }
    val installer = slot("Installer") { Installer(context) }
    val line = slot("Telling the launcher") { LauncherLine(context) }
    val mcp = slot("Launcher messages") { Mcp(BuildConfig.VERSION_NAME, { name -> toolbox.use { it.find(name, choices().launcherDays) } }, { choices().let { now -> toolbox.use { it.on(now.switches, now.launcherDays) } } }, news, ::note, run) }

    fun tryAgain(name: String) = slots.first { it.name == name }.tryAgain()

    /** The choices as they are kept, and not as shown, because a message or the launcher may come before there is a screen. */
    fun choices() = settings.use { it.read() }

    /** Notes in the debug log what happened. It must not hold anyone's words or name. Without a log the app goes on. */
    fun note(text: String, fault: Throwable? = null) { try { logbook.use { it.note(text, fault) } } catch (_: Problem) { } }

    /** As [note], for a small [step] that only a verbose log has. */
    fun detail(step: String) { try { logbook.use { it.detail(step) } } catch (_: Problem) { } }

    private fun <M : Any> slot(name: String, note: (String, Throwable) -> Unit = ::note, make: () -> M) = Slot(name, { view.update { now -> now.copy(broken = slots.filter { it.broken }.map { it.name }) } }, note, make).also(slots::add)

    private companion object {
        /** Where new versions of this app come from. */
        const val REPOSITORY = "abnormisdictum/Hermoder-Messenger"
    }
}
