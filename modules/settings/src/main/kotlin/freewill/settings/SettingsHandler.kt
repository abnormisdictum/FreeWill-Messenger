package freewill.settings

import android.content.Context
import android.content.SharedPreferences
import freewill.contracts.Ability
import freewill.contracts.Choices

/** Keeps the person's choices on the phone. */
class SettingsHandler(context: Context) {
    private val store: SharedPreferences = context.getSharedPreferences("choices", Context.MODE_PRIVATE)

    fun read(): Choices = Choices(
        theme = one("theme", USUAL.theme),
        accent = one("accent", USUAL.accent),
        reports = store.getBoolean("reports", USUAL.reports),
        fetch = store.getBoolean("fetch", USUAL.fetch),
        ownNumber = store.getString("ownNumber", null).orEmpty(),
        sims = lines("sims").mapNotNull { line -> line.substringAfter(' ').toIntOrNull()?.let { line.substringBefore(' ') to it } }.toMap(),
        quiet = lines("quiet"),
        forLauncher = store.getBoolean("forLauncher", USUAL.forLauncher),
        askToRead = one("askToRead", USUAL.askToRead),
        abilities = lines("abilities").mapNotNull { name -> Ability.entries.find { it.name == name } }.toSet(),
        launcherDays = store.getInt("launcherDays", USUAL.launcherDays),
        secret = lines("secret"),
        lookEvery = store.getInt("lookEvery", 0),
        nextLook = store.getLong("nextLook", 0),
        verbose = store.getBoolean("verbose", USUAL.verbose),
    )

    fun write(choices: Choices) = store.edit().run {
        putString("theme", choices.theme.name)
        putString("accent", choices.accent.name)
        putBoolean("reports", choices.reports)
        putBoolean("fetch", choices.fetch)
        putString("ownNumber", choices.ownNumber)
        putStringSet("sims", choices.sims.map { (key, sim) -> "$key $sim" }.toSet())
        putStringSet("quiet", choices.quiet)
        putBoolean("forLauncher", choices.forLauncher)
        putString("askToRead", choices.askToRead.name)
        putStringSet("abilities", choices.abilities.map { it.name }.toSet())
        putInt("launcherDays", choices.launcherDays)
        putStringSet("secret", choices.secret)
        putInt("lookEvery", choices.lookEvery)
        putLong("nextLook", choices.nextLook)
        putBoolean("verbose", choices.verbose)
        apply()
    }

    private fun lines(name: String): Set<String> = store.getStringSet(name, null).orEmpty().toSet()

    private inline fun <reified T : Enum<T>> one(name: String, usual: T): T = enumValues<T>().find { it.name == store.getString(name, null) } ?: usual

    private companion object {
        val USUAL = Choices()
    }
}
