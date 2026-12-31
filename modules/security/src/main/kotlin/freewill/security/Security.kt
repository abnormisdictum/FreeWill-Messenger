package freewill.security

import android.app.KeyguardManager
import android.content.Context
import android.content.pm.PackageManager
import freewill.contracts.Choices
import freewill.contracts.Found
import freewill.contracts.Message
import freewill.contracts.Talk

/** Decides who may ask this app for something, and what they may see. */
class Security(private val context: Context) {

    /** Whether the app that calls itself [caller] and runs as [uid] is Alfodr Launcher, signed with its one key. */
    fun isLauncher(caller: String?, uid: Int): Boolean = caller == LAUNCHER && context.packageManager.getPackagesForUid(uid)?.contains(LAUNCHER) == true && context.packageManager.hasSigningCertificate(uid, KEY, PackageManager.CERT_INPUT_SHA256)

    /** Whether the [door] of another app, by its authority, belongs to Alfodr Launcher, signed with its one key. */
    fun isLaunchers(door: String): Boolean = context.packageManager.resolveContentProvider(door, 0)?.packageName == LAUNCHER && context.packageManager.hasSigningCertificate(LAUNCHER, KEY, PackageManager.CERT_INPUT_SHA256)

    val isLocked: Boolean get() = context.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    companion object {
        const val LAUNCHER = "app.locallauncher"

        /** The fingerprint of the launcher's certificate. */
        private val KEY = "91296253c8e1e4d199cb0b6599f374c5808684ca105f7a962e457dcb05bc2057".chunked(2).map { it.toInt(16).toByte() }.toByteArray()

        /**
         * The messages of [talks] as the launcher may see them: none from conversations that the person keeps
         * from it, none older than they allow, and nothing that [isSecret], such as a code to sign in.
         */
        fun forLauncher(messages: List<Message>, talks: List<Talk>, choices: Choices, now: Long, isSecret: (String) -> Boolean): List<Found> {
            val open = talks.filter { it.key !in choices.secret }.associateBy { it.thread }
            val since = now - choices.launcherDays * DAY_MS
            return messages.filter { it.at >= since && !isSecret(it.text) }.mapNotNull { message -> open[message.thread]?.let { Found(message, it) } }
        }

        private const val DAY_MS = 24 * 60 * 60 * 1000L
    }
}
