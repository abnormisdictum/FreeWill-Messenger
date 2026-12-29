package freewill.radio

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.telephony.SmsManager
import androidx.core.content.FileProvider
import freewill.contracts.MessageId
import freewill.contracts.Problem
import freewill.contracts.Why
import java.io.File

/**
 * Hands messages to Android, which sends them. Messages with pictures travel over the phone company's own
 * network, and Android does that too: this app opens no connection. What came of it, [Results] hears.
 */
class Radio(private val context: Context) {

    /** Sends [text], in as many parts as it needs. */
    fun send(id: MessageId, to: String, text: String, sim: Int, report: Boolean) = refusing {
        val radio = radio(sim)
        val parts = radio.divideMessage(text)
        val sent = parts.indices.map { result(Results.SENT, id, it, parts.size) }
        val reached = parts.indices.map { if (report && it == parts.lastIndex) result(Results.REACHED, id, it, parts.size) else null }
        radio.sendMultipartTextMessage(to, null, parts, ArrayList(sent), ArrayList(reached))
    }

    /** Sends a message with pictures, already in the format of such messages. */
    fun send(id: MessageId, letter: ByteArray, sim: Int) = refusing {
        val file = file("$id.go").apply { writeBytes(letter) }
        radio(sim).sendMultimediaMessage(context, shared(file), null, null, result(Results.POSTED, id))
    }

    /** Tells the phone company at [location] that a message is here. Whether that arrives doesn't matter to anyone here. */
    fun thank(id: MessageId, word: ByteArray, location: String, sim: Int) = refusing {
        val file = file("$id.thanks").apply { writeBytes(word) }
        radio(sim).sendMultimediaMessage(context, shared(file), location, null, null)
    }

    /** Fetches the message that waits at [location] into a file. */
    fun fetch(id: MessageId, location: String, sim: Int) = refusing {
        val file = file("$id.come").apply { writeBytes(ByteArray(0)) }
        radio(sim).downloadMultimediaMessage(context, location, shared(file), null, result(Results.FETCHED, id))
    }

    /** What was fetched into the file called [name], which is then gone. */
    fun fetched(name: String): ByteArray = file(name).let { file -> file.readBytes().also { file.delete() } }

    /** The most bytes that the phone company takes in one message. */
    fun room(sim: Int): Int = radio(sim).carrierConfigValues?.getInt(SmsManager.MMS_CONFIG_MAX_MESSAGE_SIZE, USUAL_ROOM)?.takeIf { it > 0 } ?: USUAL_ROOM

    /** Deletes what earlier messages left here. */
    fun tidy() { folder().listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - DAY_MS }?.forEach(File::delete) }

    private fun radio(sim: Int): SmsManager = when {
        Build.VERSION.SDK_INT >= 31 -> context.getSystemService(SmsManager::class.java).let { if (sim >= 0) it.createForSubscriptionId(sim) else it }
        sim >= 0 -> @Suppress("DEPRECATION") SmsManager.getSmsManagerForSubscriptionId(sim)
        else -> @Suppress("DEPRECATION") SmsManager.getDefault()
    }

    /** Android fills in what came of it, so this has to be open to change. It can only reach [Results]. */
    private fun result(what: String, id: MessageId, part: Int = 0, of: Int = 1): PendingIntent {
        val answer = Intent(what, Uri.parse("message:$id/$part/$of"), context, Results::class.java)
        return PendingIntent.getBroadcast(context, 0, answer, PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
    }

    private fun file(name: String) = File(folder(), name)
    private fun folder() = File(context.cacheDir, "letters").apply { mkdirs() }
    private fun shared(file: File) = FileProvider.getUriForFile(context, "${context.packageName}.letters", file)

    private inline fun <T> refusing(send: () -> T): T = try {
        send()
    } catch (refused: SecurityException) {
        throw Problem("Hermoder Messenger may not send messages yet.", Why.NO_ACCESS, refused)
    } catch (wrong: IllegalArgumentException) {
        throw Problem("Android can't send that.", cause = wrong)
    } catch (none: UnsupportedOperationException) {
        throw Problem("This device can't send messages.", cause = none)
    }

    private companion object {
        const val USUAL_ROOM = 300 * 1024
        const val DAY_MS = 24 * 60 * 60 * 1000L
    }
}

/** Lets Android's own part for messages with pictures read and write those files, and nobody else. */
class LetterProvider : FileProvider()
