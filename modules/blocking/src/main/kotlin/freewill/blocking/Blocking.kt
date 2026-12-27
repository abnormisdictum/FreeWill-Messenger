package freewill.blocking

import android.content.ContentValues
import android.content.Context
import android.provider.BlockedNumberContract
import android.provider.BlockedNumberContract.BlockedNumbers

/** Android's own list of blocked numbers, which holds for calls and texts alike. Only the app for texts or calls may use it. */
class Blocking(private val context: Context) {
    fun isBlocked(number: String): Boolean = number.isNotBlank() && try {
        BlockedNumberContract.isBlocked(context, number)
    } catch (_: SecurityException) {
        false
    }

    fun block(number: String, on: Boolean) {
        if (on) context.contentResolver.insert(BlockedNumbers.CONTENT_URI, ContentValues().apply { put(BlockedNumbers.COLUMN_ORIGINAL_NUMBER, number) })
        else BlockedNumberContract.unblock(context, number)
    }
}
