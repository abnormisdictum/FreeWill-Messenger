package freewill.contracts

/** A value for a tool. All are texts, except [number]s. One that is [optional] is empty when it isn't given. */
data class Need(val name: String, val about: String, val oneOf: List<String> = emptyList(), val number: Boolean = false, val optional: Boolean = false)

/** Something the launcher can ask this app to do. */
data class Tool(
    val name: String,
    val title: String,
    val about: String,
    val needs: List<Need>,
    /** The switch that it is behind. */
    val ability: Ability,
    /** Whether it only looks. Everything else gets the launcher's yes first. */
    val looks: Boolean = false,
    /** Whether something is overwritten or deleted. */
    val destroys: Boolean = false,
    /** Whether it is for the launcher itself, and never named to the agent. */
    val launcherOnly: Boolean = false,
)

/** What came of a tool: a sentence that can be spoken, [data] made of maps, lists, texts, numbers and yes or no, and a and [why] if it failed. */
data class Outcome(val sentence: String, val data: Map<String, Any> = emptyMap(), val why: Why? = null)

/** Who answers the launcher's messages. */
fun interface Answerer {
    /** The answer to [message] from the app [caller] that runs as [uid]. */
    fun answer(caller: String?, uid: Int, message: String): String
}

/** A line in the list of what the launcher did here. */
data class Deed(val at: Long, val what: String, val result: String)
