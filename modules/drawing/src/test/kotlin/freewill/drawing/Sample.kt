package freewill.drawing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import freewill.contracts.*

/** The conversations of the mockups, to draw every page with. */
internal object Sample {
    private const val MINUTE = 60_000L
    private const val DAY = 24 * 60 * MINUTE
    private val now = System.currentTimeMillis()

    private fun person(id: Long, name: String, number: String, relation: String = "", photo: Boolean = true) = Person(id, "k$id", name, if (photo) "photo:$id" else "", relation, listOf(Number(number, "Mobile")))
    private val people = People(listOf(
        person(1, "Sam Okafor", "+46701111111", "Brother"), person(2, "Lena Hoff", "+46702222222", "Partner"), person(3, "Priya Nair", "+46703333333", photo = false), person(4, "Tomás Vega", "+46704444444"),
        person(5, "Dad", "+46705555555", "Father"), person(6, "Bea Lindqvist", "+46706666666", photo = false).copy(numbers = listOf(Number("+46706666666", "Mobile"), Number("+4686666666", "Work"))),
    ))
    val SIMS = listOf(Sim(1, "airtel"), Sim(2, "Telenor SE"))

    val sam = Talk(1, listOf("+46701111111"), "Are we still on for Thursday?", now - 2 * MINUTE, unread = 2)
    private val bank = Talk(6, listOf("MYBANK"), "482107 is your login code", now - MINUTE, unread = 1)
    private val group = Talk(3, listOf("+46704444444", "+46702222222", "+46703333333"), "I can bring the rope", now - 3 * 60 * MINUTE, unread = 5)
    private val talks = listOf(
        bank, sam, Talk(2, listOf("+46702222222"), "", now - 30 * MINUTE), group, Talk(4, listOf("+46703333333"), "Thanks, that helped a lot", now - 2 * DAY), Talk(5, listOf("+46705555555"), "Got the photos, lovely", now - 3 * DAY),
        Talk(7, listOf("+46706666666"), "The party is on Friday!", now - 12 * DAY, failed = true), Talk(8, listOf("+4687001234"), "Your table is booked", now - 40 * DAY),
    )

    private fun came(id: Long, text: String, ago: Long, from: String = "+46701111111", stage: Stage = Stage.ARRIVED, pieces: List<Piece> = emptyList()) = Message(MessageId(pieces.isNotEmpty(), id), 1, from, text, now - ago, stage, 1, pieces)
    private fun mine(id: Long, text: String, ago: Long, stage: Stage = Stage.DELIVERED, pieces: List<Piece> = emptyList()) = came(id, text, ago, "", stage, pieces)
    private val messages = listOf(
        came(1, "Dinner at the harbour on Thursday, half past six? The menu is on https://harbour.example/menu", DAY), mine(2, "Sounds good! In a meeting now", DAY - 5 * MINUTE),
        came(3, "", 90 * MINUTE, pieces = listOf(Piece("photo:9", "image/jpeg", "harbour.jpg"))), came(4, "Are we still on for Thursday?", 80 * MINUTE), mine(5, "Yes! I’ll be ten minutes late though.", 20 * MINUTE),
        mine(6, "Shall I bring anything?", 2 * MINUTE, Stage.FAILED), came(7, "", MINUTE, stage = Stage.OFFERED),
    )

    fun view(page: Page, choices: Choices = Choices(abilities = setOf(Ability.UNREAD, Ability.DRAFT), secret = setOf(talks[4].key), quiet = setOf(talks[4].key))) = View(
        trail = listOf(Page.MESSAGES, page), choices = choices, people = people, talks = talks,
        drafts = mapOf(talks[2].key to Draft("I’m on the 17:40 train", byLauncher = true), talks[5].key to Draft("They turned out")),
        code = Code("482107", came(20, "482107 is your login code", 0, "MYBANK"), bank), talk = sam.takeIf { page == Page.TALK || page == Page.ABOUT }, messages = messages,
        meetings = mapOf(MessageId(false, 1) to Meeting(now + DAY, "Thursday 18:30")), byLauncher = setOf(MessageId(false, 5)),
        start = if (page == Page.NEW) Start(listOf("+46701111111", "+46702222222"), "The table is booked for Thursday, 18:30, at the harbour.") else Start(), sims = SIMS, usualSim = SIMS[1],
        deeds = listOf(Deed(now - DAY, "Looked for unread texts", "Given 2 texts"), Deed(now, "Send a text to Sam Okafor", "After your yes: The text to Sam Okafor is on its way.")),
    )

    fun group() = view(Page.TALK).copy(talk = group, messages = listOf(came(1, "Who is in on Saturday?", 9 * MINUTE, "+46704444444"), came(2, "I can bring the rope", 8 * MINUTE, "+46704444444"), came(3, "Me!", 7 * MINUTE, "+46702222222"), mine(4, "Count me in", 1, Stage.SENDING)), waiting = listOf(Waiting(1, group.numbers, "Leaving at eight!", now + DAY, apart = false)), attached = listOf(Piece("photo:9", "image/jpeg", "a.jpg"), Piece("file:/x", "application/pdf", "route.pdf")))
    fun code() = view(Page.TALK).copy(talk = bank, messages = listOf(came(1, "482107 is your login code. Never share it.", MINUTE, "MYBANK")), codes = mapOf(MessageId(false, 1) to "482107"), meetings = emptyMap())
    fun found() = view(Page.MESSAGES).copy(query = "Thursday", foundTalks = listOf(sam), found = listOf(Found(messages[3], sam), Found(messages[0], sam)))

    /** A drawn face or place, as the tests have no photos. */
    fun photo(from: String, side: Int): Bitmap? = from.substringAfter("photo:", "").toIntOrNull()?.let { id ->
        Bitmap.createBitmap(side, side * 3 / 4, Bitmap.Config.ARGB_8888).also { picture ->
            Canvas(picture).run { drawColor(Color.HSVToColor(floatArrayOf(id * 47f % 360, .35f, .75f))); drawCircle(side / 2f, side * .35f, side * .2f, Paint().apply { color = Color.HSVToColor(floatArrayOf(id * 47f % 360, .5f, .4f)) }) }
        }
    }
}
