package freewill.logbook

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/**
 * Notes on this phone what the app does and what goes wrong, for the person to share when something
 * fails. It never leaves by itself. With [verbose] it also notes every small step. Phone numbers are never in it.
 */
class Logbook(private val context: Context, private val verbose: () -> Boolean) {
    private val file = File(context.filesDir, "log.txt")
    private val older = File(context.filesDir, "log-older.txt")

    /** When the person last cleared the log. Android keeps its own notes, so older ones are left out. */
    private val cleared = File(context.filesDir, "log-cleared.txt")

    fun note(text: String, fault: Throwable? = null) = write(text + fault?.let { "\n" + Log.getStackTraceString(it) }.orEmpty())

    /** Notes a small [step], if the person wants those. */
    fun detail(step: String) { if (verbose()) write(step) }

    /** From now on, notes what ends the app before it ends. */
    fun watchCrashes() {
        val usual = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, fault ->
            note("The app crashed in ${thread.name}", fault)
            usual?.uncaughtException(thread, fault)
        }
    }

    /** All there is to share since it was cleared: the phone, how the app ended lately, its notes, and what Android noted about it. */
    fun read(): String = listOf(
        "THIS PHONE" to aboutPhone(context),
        "HOW THE APP ENDED LATELY" to withoutNumbers(lastEnds(context, clearedAt())),
        "ITS NOTES" to notes(),
        "ANDROID'S NOTES ABOUT IT" to withoutNumbers(systemNotes(clearedAt())),
    ).joinToString("\n\n") { (title, text) -> "== $title ==\n${text.trim().ifEmpty { "Nothing." }}" }

    /** The app's own last notes, as many as fit in [most] letters. */
    fun latest(most: Int): String = notes().takeLast(most)

    /** Lets the person choose where the log goes. */
    fun share() {
        val shared = File(context.cacheDir, "log/freewill-messenger-log.txt").apply { parentFile?.mkdirs(); writeText(read()) }
        val link = FileProvider.getUriForFile(context, "${context.packageName}.log", shared)
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, link).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri("", link)
        context.startActivity(Intent.createChooser(send, "Share the log").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Begins an empty log. */
    @Synchronized fun clear() {
        file.delete()
        older.delete()
        File(context.cacheDir, "log").deleteRecursively()
        cleared.writeText("${System.currentTimeMillis()}")
    }

    private fun clearedAt() = if (cleared.exists()) cleared.readText().toLongOrNull() ?: 0 else 0

    @Synchronized private fun notes() = listOf(older, file).filter(File::exists).joinToString("") { it.readText() }

    /** A full phone must not stop the app: then there is no note. */
    @Synchronized private fun write(text: String) {
        try {
            if (file.length() > MOST_BYTES) file.renameTo(older)
            file.appendText("${LocalDateTime.now().truncatedTo(ChronoUnit.MILLIS)}  ${withoutNumbers(text)}\n")
        } catch (failure: IOException) {
            Log.w("FreeWillMessenger", "No note was made", failure)
        }
    }

    private fun withoutNumbers(text: String) = NUMBER.replace(text, "[number]")

    private companion object {
        const val MOST_BYTES = 1_000_000L

        /** A phone number: seven digits or more, with a space or a line between them only after a + or a 0. A date is none. */
        val NUMBER = Regex("""\+\d(?:[ -]?\d){6,}|\b0\d(?:[ -]?\d){6,}|\b\d{7,}\b""")
    }
}
