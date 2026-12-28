package freewill.radio

import android.app.Activity
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.provider.Telephony.Sms
import android.telephony.SmsManager
import android.telephony.SmsMessage
import android.telephony.SubscriptionManager
import freewill.contracts.MessageId
import freewill.contracts.Signal
import freewill.contracts.SignalListener

/** Hands [signal] to the app, and tells Android when it is done with it. */
private fun BroadcastReceiver.pass(context: Context, signal: Signal) {
    val busy = goAsync()
    (context.applicationContext as SignalListener).on(signal) { busy.finish() }
}

private fun simOf(intent: Intent) = intent.getIntExtra(SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX, intent.getIntExtra("subscription", -1))

/** A text came. Only Android's radio can send this. */
class TextReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Sms.Intents.SMS_DELIVER_ACTION) return
        val parts = Sms.Intents.getMessagesFromIntent(intent)?.filterNotNull().orEmpty()
        val first = parts.firstOrNull() ?: return
        pass(context, Signal.Came(first.displayOriginatingAddress ?: "Unknown", parts.joinToString("") { it.displayMessageBody.orEmpty() }, first.timestampMillis, simOf(intent)))
    }
}

/** Word came that a message with pictures waits. Only Android's radio can send this. */
class PushReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Sms.Intents.WAP_PUSH_DELIVER_ACTION) return
        pass(context, Signal.Offered(intent.getByteArrayExtra("data") ?: return, simOf(intent)))
    }
}

/** What came of a message that was sent or fetched. Only this app's own requests lead here. */
class Results : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val about = intent.data?.schemeSpecificPart?.split('/') ?: return
        val id = MessageId.of(about[0]) ?: return
        val (part, of) = about[1].toInt() to about[2].toInt()
        val trouble = if (resultCode == Activity.RESULT_OK) null else if (intent.action == SENT) textTrouble(resultCode, intent) else letterTrouble(resultCode, intent)
        when (intent.action) {
            SENT -> pass(context, Signal.Left(id, trouble, part == of - 1))
            REACHED -> if (isThere(intent)) pass(context, Signal.Reached(id))
            POSTED -> pass(context, Signal.Posted(id, trouble, intent.getByteArrayExtra(SmsManager.EXTRA_MMS_DATA)))
            FETCHED -> pass(context, Signal.Fetched(id, trouble, "$id.come", simOf(intent)))
        }
    }

    /** The phone company may also say that it still tries, or that it gave up. */
    private fun isThere(intent: Intent): Boolean {
        val word = intent.getByteArrayExtra("pdu") ?: return false
        val status = SmsMessage.createFromPdu(word, intent.getStringExtra("format"))?.status ?: return false
        return status in 0..LAST_GOOD
    }

    internal companion object {
        const val SENT = "sent"
        const val REACHED = "reached"
        const val POSTED = "posted"
        const val FETCHED = "fetched"
        private const val LAST_GOOD = 0x1F
    }
}

/** The person turns down a call with a text: the phone app has the app for texts send it. Only Android's own part for calls can. */
class QuickReply : Service() {
    override fun onBind(intent: Intent): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val to = intent?.data?.schemeSpecificPart?.substringBefore('?')?.split(',', ';')?.map(String::trim)?.filter(String::isNotEmpty).orEmpty()
        val text = intent?.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        if (to.isEmpty() || text.isBlank()) stopSelf(startId)
        else (applicationContext as SignalListener).on(Signal.Reply(to, text)) { stopSelf(startId) }
        return START_NOT_STICKY
    }
}
