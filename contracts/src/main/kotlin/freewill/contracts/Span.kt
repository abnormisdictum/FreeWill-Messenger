package freewill.contracts

/** The time from [since] up to [until], but not [until] itself. */
data class Span(val since: Long, val until: Long) {
    operator fun contains(at: Long) = at in since..<until
}
