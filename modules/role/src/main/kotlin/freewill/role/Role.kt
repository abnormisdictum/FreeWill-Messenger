package freewill.role

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent

/** Knows whether this is the app for messages, which the person chooses in Android. Only that one gets messages and may write them down. */
class Role(context: Context) {
    private val roles = context.getSystemService(RoleManager::class.java)

    val isHeld get() = roles.isRoleHeld(RoleManager.ROLE_SMS)

    /** A device that can't text has no such app. */
    val isAvailable get() = roles.isRoleAvailable(RoleManager.ROLE_SMS)

    /** Android's own question whether this should be it. */
    fun question(): Intent = roles.createRequestRoleIntent(RoleManager.ROLE_SMS)
}
