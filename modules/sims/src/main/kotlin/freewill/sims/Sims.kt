package freewill.sims

import android.Manifest.permission.READ_PHONE_NUMBERS
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.os.Build
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import freewill.contracts.Sim

/** Knows the SIMs, and which of them Android texts with. */
class Sims(private val context: Context) {
    private val android = context.getSystemService(SubscriptionManager::class.java)

    /** The SIMs in the order of their slots. */
    @SuppressLint("MissingPermission") // The app for texts has it, and a refusal is caught.
    fun all(): List<Sim> = try {
        android?.activeSubscriptionInfoList.orEmpty().sortedBy { it.simSlotIndex }.map { Sim(it.subscriptionId, it.displayName?.toString().orEmpty().ifBlank { "SIM ${it.simSlotIndex + 1}" }, numberOf(it)) }
    } catch (_: SecurityException) {
        emptyList()
    }

    /** The one among [sims] that Android texts with; null when it asks every time. */
    fun usual(sims: List<Sim>): Sim? = sims.singleOrNull() ?: sims.find { it.id == SubscriptionManager.getDefaultSmsSubscriptionId() }

    /** Many SIMs don't know their number. */
    @SuppressLint("MissingPermission")
    private fun numberOf(sim: SubscriptionInfo): String = when {
        context.checkSelfPermission(READ_PHONE_NUMBERS) != PERMISSION_GRANTED -> ""
        Build.VERSION.SDK_INT >= 33 -> android.getPhoneNumber(sim.subscriptionId)
        else -> @Suppress("DEPRECATION") sim.number.orEmpty()
    }
}
