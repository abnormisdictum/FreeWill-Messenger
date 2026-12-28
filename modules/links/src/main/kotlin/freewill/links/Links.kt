package freewill.links

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.provider.Settings
import freewill.contracts.Meeting
import freewill.contracts.Piece
import freewill.contracts.Problem

/** Opens other apps for what this one doesn't do itself. The person sees each of them and goes on there. */
class Links(private val context: Context) {
    fun call(number: String) = open(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)), "There is no phone app here.")

    /** Shows the card at [card], or offers to write one for [number]. */
    fun person(card: Uri?, number: String) = open(if (card != null) Intent(Intent.ACTION_VIEW, card) else Intent(Intent.ACTION_INSERT_OR_EDIT).setType("vnd.android.cursor.item/contact").putExtra("phone", number), "There is no app for contacts here.")

    /** Opens a website. Nothing but a website can be opened from a message. */
    fun website(link: String) {
        val address = Uri.parse(if ("://" in link) link else "https://$link")
        if (address.scheme?.lowercase() !in setOf("http", "https")) throw Problem("That isn't a website.")
        open(Intent(Intent.ACTION_VIEW, address).addCategory(Intent.CATEGORY_BROWSABLE), "There is no browser here.")
    }

    /** Has the calendar app write down [meeting] with [person]. The person looks at it there and saves it. */
    fun meeting(meeting: Meeting, person: String) = open(
        Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, meeting.at).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, meeting.at + HOUR_MS).putExtra(CalendarContract.Events.TITLE, person),
        "There is no calendar app here that can take that.",
    )

    fun file(piece: Piece) = open(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(piece.where), piece.type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "There is no app here that opens such a file. You can save it instead.")

    /** Android's page for the notifications of this app. */
    fun notifications() = show(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
    fun show(screen: Intent) = open(screen, "Android has no such page here.")

    private fun open(what: Intent, otherwise: String) = try {
        context.startActivity(what.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (none: ActivityNotFoundException) {
        throw Problem(otherwise, cause = none)
    } catch (refused: SecurityException) {
        throw Problem(otherwise, cause = refused)
    }

    private companion object {
        const val HOUR_MS = 60 * 60 * 1000L
    }
}
