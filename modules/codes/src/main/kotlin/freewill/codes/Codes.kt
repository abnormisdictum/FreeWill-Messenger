package freewill.codes

/** Finds the codes with which people sign in somewhere, so that they can be copied, and are kept from the launcher. */
class Codes {

    /** The code in [text]; null when there is none. It has to speak of a code, and the digits nearest to that word are it. */
    fun find(text: String): String? {
        val words = SPEAKS_OF_CODE.findAll(text).map { it.range.first }.toList()
        if (words.isEmpty()) return null
        return (DIGITS.findAll(text) + MIXED.findAll(text).filter { it.value.any(Char::isDigit) && it.value.any(Char::isLetter) })
            .minByOrNull { found -> words.minOf { if (found.range.first > it) found.range.first - it else FARTHER * (it - found.range.first) } }
            ?.value?.let(::plain)
    }

    /** Whether the launcher mustn't see [text]: a code, a password or a link that signs someone in. */
    fun isSecret(text: String): Boolean = find(text) != null || SECRET.containsMatchIn(text)

    /** "482-107" is typed as 482107, but "G-482107" as it stands. */
    private fun plain(code: String) = if (code.any(Char::isLetter)) code else code.filter(Char::isDigit)

    private companion object {
        /** A code mostly stands behind the word for it. */
        const val FARTHER = 2

        /** In English, and in the languages of texts that come to phones in Europe and India. */
        val SPEAKS_OF_CODE = Regex("""(?i)\b(?:\w*code|codes|otp|one[- ]time|pass ?code|\w*pin|tan|\w*kod|\w*koden|kode\w*|c[oó]digo|codice|koodi)\b""")

        /** Four to eight digits, perhaps in two groups. Sums of money, times, and parts of longer numbers don't count. */
        val DIGITS = Regex("""(?<![\p{L}\d.,:/+*#€$£₹-])(?<!Rs\.? ?)(?<!INR ?)(?<!SEK ?)(?:[A-Z]{1,2}-)?(?:\d{3}[ -]\d{3}|\d{4} \d{4}|\d{4,8})(?![\p{L}\d:/€$£%]|[.,]\d| ?(?:kr|SEK|EUR|USD|INR)\b)""")

        /** Capitals and digits together, such as X7K2P9. */
        val MIXED = Regex("""(?<![\p{L}\d./-])[A-Z0-9]{5,8}(?![\p{L}\d/-]|\.\w)""")

        val SECRET = Regex("""(?i)\b(?:pass(?:word|phrase)|lösenord\w*|passwor[dt]|(?:sign|log)[- ]?in link|magic link|reset (?:your )?(?:link|password)|verify your (?:account|number|phone|email))\b""")
    }
}
