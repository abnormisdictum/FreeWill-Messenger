package freewill.tools

import freewill.contracts.Ability
import freewill.contracts.Need
import freewill.contracts.Theme
import freewill.contracts.Tool

/** What the launcher can ask this app to do. Which of it, the person decides with one switch for each [Ability]. */
class Toolbox {

    /** The tools that are switched on, always in the same order. */
    fun on(abilities: Set<Ability>): List<Tool> = ALL.filter { it.ability in abilities }

    /** The tool called [name], also when it is off. */
    fun find(name: String): Tool? = ALL.find { it.name == name }

    private companion object {
        val PERSON = Need("person", "name, relation or number")
        val PEOPLE = Need("people", "names or numbers, with commas")
        val MESSAGE = Need("message", "the words to send")
        val COUNT = Need("count", "how many, the latest ones; ask for no more than you need", number = true, optional = true)
        val SINCE = Need("since", "like 5 hours, 2 days, today, yesterday or 2026-12-31 18:00", optional = true)
        val UNTIL = Need("until", "the same way; leave out for now", optional = true)
        /** How 0.1.0 asked for the time. Chats that go on since then know only this. */
        val DAYS = Need("days", "or instead of since: how many days back", number = true, optional = true)
        val SIM = Need("sim", "name of the SIM, empty for the usual one")

        val ALL = listOf(
            Tool("unread_texts", "See unread texts", "List the SMS not read yet.", emptyList(), Ability.UNREAD, looks = true),
            Tool("read_sms", "Read texts", "Read the latest SMS, or those of a time frame, with one person or with everyone.", listOf(Need("person", "name, part of a name, or number; leave out for everyone", optional = true), COUNT, SINCE, UNTIL, DAYS), Ability.READ, looks = true),
            Tool("search_texts", "Search texts", "Find SMS that have these words, or are with someone of that name.", listOf(Need("words", "words or part of a name"), COUNT, SINCE, UNTIL), Ability.READ, looks = true),
            Tool("draft_text", "Write a draft", "Write an SMS that the user sends later.", listOf(PERSON, MESSAGE), Ability.DRAFT),
            Tool("send_sms", "Send a text", "Send an SMS to one person.", listOf(PERSON, MESSAGE, SIM), Ability.SEND),
            Tool("send_later", "Send a text later", "Send an SMS at a later time.", listOf(PERSON, MESSAGE, Need("time", "like 2026-12-31 18:00")), Ability.SEND),
            Tool("send_group_text", "Send to several people", "Send one message to several people.", listOf(PEOPLE, MESSAGE, Need("how", "alone: each gets their own; group: one conversation", listOf("alone", "group"))), Ability.SEND_MANY),
            Tool("mark_read", "Mark as read", "Mark a conversation as read.", listOf(Need("talk_id", "talk_id from unread_texts"), Need("talk", "whom it is with")), Ability.MARK),
            Tool("delete_text", "Delete a text", "Delete one SMS.", listOf(Need("text_id", "id of the message"), Need("text", "how it begins")), Ability.DELETE, destroys = true),
            Tool("set_theme", "Change the theme", "Set the theme of this app.", listOf(Need("theme", "the theme", Theme.entries.map { it.name.lowercase() })), Ability.THEME, launcherOnly = true),
        )
    }
}
