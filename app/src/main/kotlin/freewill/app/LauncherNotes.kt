package freewill.app

import freewill.contracts.Ability
import freewill.contracts.Asked
import freewill.contracts.Consent
import freewill.contracts.Outcome
import freewill.contracts.Problem
import freewill.contracts.Question
import freewill.contracts.Reply
import freewill.contracts.Tool
import freewill.contracts.Why

/** Notes what the launcher asked and what came of it: in "What it did" for the person, and without any names or words in the debug log. */
class LauncherNotes(private val modules: Modules) {

    fun note(asked: Asked, reply: Reply) {
        log(asked, reply)
        if (asked.tool.ability == Ability.THEME) return
        val title = titleOf(asked.tool, asked.values)
        try {
            // The words of messages aren't written down again here, so of a question there is only what it was about.
            modules.diary.use { if (reply is Question) it.note("Asked you, ${short(reply.code)}", title) else it.note(title, resultOf(asked, reply as Outcome).take(MOST_LETTERS)) }
        } catch (_: Problem) {
            // What was done is done. The launcher must hear so, even when no note of it could be kept.
        }
    }

    private fun log(asked: Asked, reply: Reply) {
        val answer = (asked.consent as? Consent.Answered)?.let { ", ${short(it.code)}: ${it.said}" }.orEmpty()
        val what = "The launcher's ${asked.tool.name} with ${asked.values.filterValues { it.isNotEmpty() }.keys}$answer"
        when {
            reply is Question -> modules.note("$what waits for a yes, ${short(reply.code)}")
            reply is Outcome && reply.why != null -> modules.note("$what failed: ${reply.why}")
            answer.isNotEmpty() -> modules.note("$what is done")
            else -> modules.detail("$what is done")
        }
    }

    /** What came of it, as the person reads it. The sentences for the agent aren't always for them. */
    private fun resultOf(asked: Asked, outcome: Outcome): String {
        val code = (asked.consent as? Consent.Answered)?.let { short(it.code) }
        return when (outcome.why) {
            Why.DECLINED -> "You said no, $code. Nothing was done."
            Why.NO_ANSWER -> "You didn’t answer, $code. Nothing was done."
            Why.EXPIRED -> "The code $code isn’t valid any more. Nothing was done."
            Why.OFF -> "Refused: it is switched off."
            null -> before(asked, code) + if (asked.tool.looks) given(outcome) else outcome.sentence
            else -> (if (code == null) "" else "You said yes, $code. ") + "Refused: ${outcome.sentence}"
        }
    }

    private fun before(asked: Asked, code: String?) = when {
        code != null -> "You said yes, $code. "
        asked.consent == Consent.Given && !asked.tool.looks -> "After your yes: "
        else -> ""
    }

    /** Only how many messages the launcher was given. */
    private fun given(outcome: Outcome) = ((outcome.data["texts"] as? List<*>)?.size ?: 0).let { if (it == 1) "Given 1 text" else "Given $it texts" }

    private fun titleOf(tool: Tool, values: Map<String, String>) = when (tool.name) {
        "unread_texts" -> "Look for unread texts"
        "read_sms" -> "Read texts" + values["person"].orEmpty().let { if (it.isBlank()) "" else " with $it" }
        "search_texts" -> "Look for “${values["words"]}”"
        "draft_text" -> "Write a draft to ${values["person"]}"
        "send_sms" -> "Send a text to ${values["person"]}"
        "send_later" -> "Send a text to ${values["person"]} at ${values["time"]}"
        "send_group_text" -> "Send a text to ${values["people"]}"
        "mark_read" -> "Mark ${values["talk"]} as read"
        "delete_text" -> "Delete “${values["text"]}”"
        else -> tool.title
    }.take(MOST_LETTERS)

    /** As much of a code as is enough to find it again in the launcher's log. */
    private fun short(code: String) = code.take(8)

    private companion object {
        const val MOST_LETTERS = 300
    }
}
