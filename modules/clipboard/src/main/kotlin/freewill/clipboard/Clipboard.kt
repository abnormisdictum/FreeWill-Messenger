package freewill.clipboard

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle

/** Copies words, for the person to paste somewhere else. */
class Clipboard(private val context: Context) {

    /** Copies [text]. Android doesn't show a [secret] one on the screen when it is copied. */
    fun copy(text: String, secret: Boolean) {
        val clip = ClipData.newPlainText("Text", text)
        if (secret) clip.description.extras = PersistableBundle().apply { putBoolean(SENSITIVE, true) }
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
    }

    private companion object {
        /** The value of [ClipDescription.EXTRA_IS_SENSITIVE], which only newer versions of Android name. */
        const val SENSITIVE = "android.content.extra.IS_SENSITIVE"
    }
}
