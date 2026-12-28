package freewill.drafts

import freewill.contracts.Draft
import freewill.contracts.Piece
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** Keeps in a [file] of this app what is written but not sent yet, by conversation. */
class Drafts(private val file: File) {
    @Synchronized fun all(): Map<String, Draft> = if (!file.exists()) emptyMap() else JSONObject(file.readText()).run { keys().asSequence().associateWith { draft(getJSONObject(it)) } }

    /** Keeps [draft] for the conversation called [key], or lets go of it when it is empty. */
    @Synchronized fun put(key: String, draft: Draft): Map<String, Draft> {
        val drafts = if (draft.isEmpty) all() - key else all() + (key to draft)
        file.writeText(JSONObject(drafts.mapValues { json(it.value) }).toString())
        return drafts
    }

    private fun json(draft: Draft) = JSONObject().put("text", draft.text).put("byLauncher", draft.byLauncher).put("numbers", JSONArray(draft.numbers)).put("pieces", JSONArray(draft.pieces.map { JSONObject().put("where", it.where).put("type", it.type).put("name", it.name) }))

    private fun draft(json: JSONObject) = json.getJSONArray("pieces").let { pieces ->
        Draft(json.getString("text"), (0 until pieces.length()).map(pieces::getJSONObject).map { Piece(it.getString("where"), it.getString("type"), it.getString("name")) }, json.getBoolean("byLauncher"), json.getJSONArray("numbers").let { all -> (0 until all.length()).map(all::getString) })
    }
}
