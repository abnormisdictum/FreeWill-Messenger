package freewill.app

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.provider.Telephony.Sms
import freewill.contracts.endOf
import org.robolectric.Robolectric

/** Answers for all of Android's storages that the app reads. */
class FakeStorage : ContentProvider() {
    override fun onCreate(): Boolean = true.also { database = SQLiteDatabase.create(null).apply { TABLES.forEach(::execSQL) } }

    override fun query(uri: Uri, columns: Array<String>?, which: String?, values: Array<String>?, order: String?): Cursor = if ("threadID" in "$uri") MatrixCursor(arrayOf("_id")).apply { addRow(arrayOf(threadOf(uri.getQueryParameter("recipient").orEmpty()))) }
        else database.query(tableOf("$uri"), columns, which(uri, which), values, null, null, order)

    private fun threadOf(number: String): Long = database.rawQuery("SELECT _id, address FROM addresses", null).use { all -> generateSequence { if (all.moveToNext()) all.getLong(0) to all.getString(1) else null }.toList() }.find { endOf(it.second) == endOf(number) }?.first ?: 99

    /** Also only the one with the id at the end of [uri], if there is one. */
    private fun which(uri: Uri, which: String?): String? = listOfNotNull(which?.let { "($it)" }, uri.lastPathSegment?.toLongOrNull()?.let { "_id=$it" }).joinToString(" AND ").ifEmpty { null }

    private fun tableOf(uri: String) = when {
        "canonical-addresses" in uri -> "addresses"
        "conversations" in uri -> "talks"
        "mms/part" in uri -> "parts"
        uri.startsWith("content://sms") -> "sms"
        uri.startsWith("content://mms") -> "mms"
        "phones" in uri -> "phones"
        else -> "data"
    }

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri = ContentUris.withAppendedId(uri, database.insertOrThrow(tableOf("$uri"), null, ContentValues(values).apply { listOf("seen", "date_sent").forEach(::remove) }))
    override fun delete(uri: Uri, which: String?, values: Array<String>?) = database.delete(tableOf("$uri"), which(uri, which), values)
    override fun update(uri: Uri, new: ContentValues?, which: String?, values: Array<String>?) = database.update(tableOf("$uri"), ContentValues(new).apply { remove("seen") }, which(uri, which), values)

    companion object {
        lateinit var database: SQLiteDatabase

        /** Puts empty storages in the place of Android's. */
        fun start() = listOf("sms", "mms", "mms-sms", "com.android.contacts").forEach { Robolectric.buildContentProvider(FakeStorage::class.java).create(it) }

        fun row(table: String, vararg values: Pair<String, Any>) = database.insertOrThrow(table, null, ContentValues().apply { values.forEach { (name, value) -> put(name, "$value") } })
        fun contact(id: Int, name: String, number: String) = row("phones", "contact_id" to id, "display_name" to name, "data1" to number, "data2" to 2)
        fun talk(id: Int, number: String) { row("addresses", "_id" to id, "address" to number); row("talks", "_id" to id, "recipient_ids" to id, "message_count" to 1, "date" to id) }
        private fun addressOf(thread: Int): String = database.rawQuery("SELECT address FROM addresses WHERE _id=$thread", null).use { it.moveToFirst(); it.getString(0) }
        fun text(thread: Int, words: String, hoursAgo: Int, read: Int = 1) = row("sms", "thread_id" to thread, "address" to addressOf(thread), "body" to words, "date" to System.currentTimeMillis() - hoursAgo * 3_600_000L, "type" to Sms.MESSAGE_TYPE_INBOX, "read" to read)
        private val TABLES = listOf(
            "CREATE TABLE addresses (_id INTEGER, address)", "CREATE TABLE talks (_id INTEGER, recipient_ids, snippet, date INTEGER, error INTEGER, message_count INTEGER)",
            "CREATE TABLE sms (_id INTEGER PRIMARY KEY, thread_id INTEGER, address, body, date INTEGER, type INTEGER, status INTEGER, sub_id INTEGER, read INTEGER)",
            "CREATE TABLE mms (_id INTEGER PRIMARY KEY, thread_id INTEGER, sub, date INTEGER, msg_box INTEGER, m_type INTEGER, st INTEGER, sub_id INTEGER, read INTEGER)",
            "CREATE TABLE parts (_id INTEGER, mid INTEGER, ct, text, cl, name)", "CREATE TABLE data (contact_id INTEGER, mimetype, data1, data2, data3)",
            "CREATE TABLE phones (contact_id INTEGER, lookup, display_name, photo_uri, data1, data2 INTEGER, data3, is_super_primary INTEGER, sort_key)",
        )
    }
}
