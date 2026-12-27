package freewill.later

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import freewill.contracts.Signal
import freewill.contracts.SignalListener
import freewill.contracts.Waiting
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** Keeps the texts that are to be sent later, and has Android wake the app when it is time. */
class Later(private val context: Context, private val file: File) {
    @Synchronized fun all(): List<Waiting> = if (!file.exists()) emptyList() else JSONArray(file.readText()).let { all -> (0 until all.length()).map { waiting(all.getJSONObject(it)) } }

    /** Adds [new], which gets a number of its own. */
    @Synchronized fun add(new: Waiting): List<Waiting> = all().let { all -> keep(all + new.copy(id = (all.maxOfOrNull { it.id } ?: 0) + 1)) }

    /** Lets go of [waiting]. Says whether it was still there, so that nothing is sent twice. */
    @Synchronized fun take(waiting: Waiting): Boolean = all().let { all -> all.any { it.id == waiting.id }.also { if (it) keep(all.filter { one -> one.id != waiting.id }) } }

    /** Asks Android for the next time that something is due. */
    fun wake() {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val ring = PendingIntent.getBroadcast(context, 0, Intent(context, Clock::class.java), PendingIntent.FLAG_IMMUTABLE)
        val next = all().minOfOrNull { it.at } ?: return alarms.cancel(ring)
        if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, ring)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, ring)
    }

    private fun keep(all: List<Waiting>): List<Waiting> {
        file.writeText(JSONArray(all.map(::json)).toString())
        wake()
        return all
    }

    private fun json(one: Waiting) = JSONObject().put("id", one.id).put("numbers", JSONArray(one.numbers)).put("text", one.text).put("at", one.at).put("sim", one.sim ?: -1).put("apart", one.apart).put("byLauncher", one.byLauncher)

    private fun waiting(json: JSONObject) = json.getJSONArray("numbers").let { numbers ->
        Waiting(json.getInt("id"), (0 until numbers.length()).map(numbers::getString), json.getString("text"), json.getLong("at"), json.getInt("sim").takeIf { it >= 0 }, json.getBoolean("apart"), json.getBoolean("byLauncher"))
    }
}

/** Android calls this when it is time, and after the phone was started or its clock was set, as alarms are gone or wrong then. */
class Clock : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val busy = goAsync()
        (context.applicationContext as SignalListener).on(Signal.Time) { busy.finish() }
    }
}
