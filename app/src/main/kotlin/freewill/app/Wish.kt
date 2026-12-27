package freewill.app

import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import freewill.alerts.Alerts

/** What another app or a notification asks for by opening this one. Nothing is sent before the person taps Send. */
sealed interface Wish {
    /** Opens the conversation that Android calls by this number. */
    data class Open(val thread: Long) : Wish
    data class Write(val numbers: List<String>, val text: String) : Wish
    data class Share(val text: String, val files: List<Uri>) : Wish

    companion object {
        fun from(intent: Intent): Wish? = when (intent.action) {
            Intent.ACTION_SENDTO, Intent.ACTION_VIEW -> intent.data?.takeIf { it.scheme?.lowercase() in SCHEMES }?.let { write(it, intent) }
            Intent.ACTION_SEND -> Share(text(intent, Intent.EXTRA_TEXT), files(listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))))
            Intent.ACTION_SEND_MULTIPLE -> Share(text(intent, Intent.EXTRA_TEXT), files(IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()))
            else -> intent.data?.takeIf { it.scheme == Alerts.TALK }?.schemeSpecificPart?.toLongOrNull()?.let(::Open)
        }

        /** "smsto:+46701234567,+46709876543?body=Hello" */
        private fun write(address: Uri, intent: Intent): Wish {
            val numbers = Uri.decode(address.encodedSchemeSpecificPart.orEmpty().substringBefore('?')).split(',', ';').map { it.trim().trimStart('/') }.filter(String::isNotEmpty).take(MOST_NUMBERS)
            val body = address.encodedSchemeSpecificPart.orEmpty().substringAfter('?', "").split('&').find { it.startsWith("body=", ignoreCase = true) }?.substringAfter('=')?.let(Uri::decode).orEmpty()
            return Write(numbers, body.take(MOST_LETTERS).ifEmpty { text(intent, "sms_body").ifEmpty { text(intent, Intent.EXTRA_TEXT) } })
        }

        /** Only what another app hands over, and never a file of this app's own. */
        private fun files(all: List<Uri>) = all.filter { it.scheme == "content" && it.authority?.startsWith(BuildConfig.APPLICATION_ID) != true }.take(MOST_FILES)

        private fun text(intent: Intent, name: String) = intent.getCharSequenceExtra(name)?.toString().orEmpty().take(MOST_LETTERS)

        private val SCHEMES = setOf("sms", "smsto", "mms", "mmsto")
        private const val MOST_NUMBERS = 50
        private const val MOST_FILES = 10
        private const val MOST_LETTERS = 5_000
    }
}
