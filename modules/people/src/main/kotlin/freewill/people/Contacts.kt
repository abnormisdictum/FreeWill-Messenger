package freewill.people

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.Relation
import android.provider.ContactsContract.Data
import freewill.contracts.Number
import freewill.contracts.People
import freewill.contracts.Person

/** Reads from the phone's contacts who has which number. It changes nothing there. */
class Contacts(private val context: Context) {

    /** Everyone with a number. Without permission nobody has a name, and the rest of the app goes on. */
    fun read(): People = try {
        val relations = relations()
        People(rows().groupBy { it.id }.values.map { of -> of.first().run { Person(id, key, name, photo, relations[id].orEmpty(), of.map { it.number }.distinctBy { it.value.filter { sign -> !sign.isWhitespace() && sign != '-' } }) } })
    } catch (_: SecurityException) {
        People()
    }

    private class Row(val id: Long, val key: String, val name: String, val photo: String, val number: Number)

    private fun rows(): List<Row> = buildList {
        val columns = arrayOf(Phone.CONTACT_ID, Phone.LOOKUP_KEY, Phone.DISPLAY_NAME_PRIMARY, Phone.PHOTO_URI, Phone.NUMBER, Phone.TYPE, Phone.LABEL, Phone.IS_SUPER_PRIMARY)
        context.contentResolver.query(Phone.CONTENT_URI, columns, null, null, Phone.SORT_KEY_PRIMARY)?.use { row ->
            while (row.moveToNext()) {
                val number = row.getString(4) ?: continue
                val label = Phone.getTypeLabel(context.resources, row.getInt(5), row.getString(6)).toString()
                add(Row(row.getLong(0), row.getString(1).orEmpty(), row.getString(2) ?: number, row.getString(3).orEmpty(), Number(number, label, row.getInt(7) == 1)))
            }
        }
    }

    /** What people are to the person here. Gjallarhorn Phone keeps that as a relation to "me" on their card, as Android has it. */
    private fun relations(): Map<Long, String> = buildMap {
        context.contentResolver.query(Data.CONTENT_URI, arrayOf(Data.CONTACT_ID, Relation.NAME, Relation.TYPE, Relation.LABEL), "${Data.MIMETYPE}='${Relation.CONTENT_ITEM_TYPE}'", null, null)?.use { row ->
            while (row.moveToNext()) if (row.getString(1).equals(ME, ignoreCase = true)) put(row.getLong(0), Relation.getTypeLabel(context.resources, row.getInt(2), row.getString(3)).toString())
        }
    }

    /** Calls [changed] whenever something about the contacts changes. */
    fun watch(changed: () -> Unit) = try {
        context.contentResolver.registerContentObserver(ContactsContract.AUTHORITY_URI, true, object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = changed()
        })
    } catch (_: SecurityException) {
        Unit
    }

    /** The card of [person] in whichever app shows contacts. */
    fun cardOf(person: Person): Uri = ContactsContract.Contacts.getLookupUri(person.id, person.key)
}

/** How Android writes on a card that it says what someone is to the person here. */
private const val ME = "Me"
