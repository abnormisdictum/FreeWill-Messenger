package freewill.contracts

enum class Theme { PHONE, LIGHT, DARK, BLACK, CONTRAST, WALLPAPER }

/** No orange: that marks the launcher. */
enum class Accent { GREEN, TEAL, BLUE, VIOLET, BERRY, RED, GOLD, SLATE }

/** What the launcher may do here, each with a switch of its own. */
enum class Ability { UNREAD, READ, DRAFT, SEND, SEND_MANY, MARK, DELETE, THEME }

/** Everything the person chose in settings. Conversations are named by [Talk.key]. */
data class Choices(
    val theme: Theme = Theme.PHONE,
    val accent: Accent = Accent.BLUE,
    /** Whether to ask the phone company if a text arrived. */
    val reports: Boolean = true,
    /** Whether messages with pictures are downloaded without asking. */
    val fetch: Boolean = true,
    /** The person’s own numbers, with commas, where the SIMs don’t know them. */
    val ownNumber: String = "",
    /** The SIM that was chosen for a conversation. All others use the one set in Android. */
    val sims: Map<String, Int> = emptyMap(),
    /** The conversations that come without a sound. */
    val quiet: Set<String> = emptySet(),
    /** What the launcher may do. Nothing until the person says so. */
    val abilities: Set<Ability> = emptySet(),
    /** How many days back the launcher may look. */
    val launcherDays: Int = 7,
    /** The conversations that the launcher never hears of. */
    val secret: Set<String> = emptySet(),
    /** After how many minutes it looks on GitHub for a newer version of itself again; 0 is never. And when it does so next. */
    val lookEvery: Int = 0,
    val nextLook: Long = 0,
    /** Whether the debug log also has every small step. */
    val verbose: Boolean = false,
)
