package freewill.alerts

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import freewill.contracts.Signal
import freewill.contracts.SignalListener

/** Passes on what is tapped or written on a notification. Only Android, for this app, can reach it. */
class ButtonReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val thread = intent.data?.schemeSpecificPart?.toLongOrNull() ?: return
        val signal = when (intent.action) {
            REPLY -> Signal.Reply(intent.getStringArrayExtra(NUMBERS)?.toList().orEmpty(), RemoteInput.getResultsFromIntent(intent)?.getCharSequence(ANSWER)?.toString().orEmpty())
            READ -> Signal.Seen(thread)
            COPY -> Signal.CopyCode(intent.getStringExtra(CODE).orEmpty())
            else -> return
        }
        val busy = goAsync()
        (context.applicationContext as SignalListener).on(signal) { busy.finish() }
    }

    internal companion object {
        const val REPLY = "reply"
        const val READ = "read"
        const val COPY = "copy"
        const val NUMBERS = "numbers"
        const val ANSWER = "answer"
        const val CODE = "code"
    }
}
