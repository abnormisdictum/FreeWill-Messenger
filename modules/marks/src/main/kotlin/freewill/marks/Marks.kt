package freewill.marks

import freewill.contracts.MessageId
import java.io.File

/** Remembers in a [file] which messages the launcher sent, as Android has no place for that. */
class Marks(private val file: File) {
    @Synchronized fun all(): Set<MessageId> = if (!file.exists()) emptySet() else file.readLines().mapNotNull(MessageId::of).toSet()

    @Synchronized fun add(id: MessageId): Set<MessageId> = (all().toList().takeLast(MOST - 1).toSet() + id).also { file.writeText(it.joinToString("\n")) }

    private companion object {
        const val MOST = 2_000
    }
}
