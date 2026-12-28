package freewill.drawing

import android.util.Patterns
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import freewill.contracts.Event
import freewill.contracts.Message
import freewill.contracts.Page
import freewill.contracts.Piece
import freewill.contracts.Stage
import freewill.contracts.Talk
import freewill.contracts.View

/** One conversation, with the last message right above the box to write in. */
@Composable
internal fun TalkPage(view: View, written: Written, on: (Event) -> Unit) {
    val talk = view.talk ?: return
    Column(Modifier.fillMaxSize(), Arrangement.spacedBy(8.dp)) {
        Head(talk, view, on)
        if (view.blocked) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Text("Blocked. New messages from here are not shown.", Modifier.weight(1f), style = Type.small, color = LocalPalette.current.ink)
            WordButton("Unblock", weight = Weight.LINE, tall = 48.dp) { on(Event.Block(talk.numbers.single(), false)) }
        }
        key(talk.thread) { Messages(talk, view, Modifier.weight(1f), on) }
        if (talk.canAnswer) Composer(talk, view, written, on) else Box(Modifier.padding(vertical = 12.dp)) { Small("This sender can’t get an answer.") }
    }
}

@Composable
private fun Head(talk: Talk, view: View, on: (Event) -> Unit) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
    if (!LocalRoom.current.twoPanes) RoundButton(Icons.back, "Back") { on(Event.Back) }
    Row(Modifier.weight(1f).clip(ROUND).clickable(onClickLabel = "About this conversation") { on(Event.Go(Page.ABOUT)) }.heightIn(min = 48.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        if (LocalRoom.current != Room.LOW && !largeLetters) Portrait(talk.numbers, view.people, 44.dp)
        Column {
            Text(view.people.name(talk.numbers), style = Type.strong, color = LocalPalette.current.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val about = listOfNotNull(if (talk.isGroup) "${talk.numbers.size} people" else view.people.who(talk.numbers.first())?.relation?.ifEmpty { null }, view.simFor(talk.key)?.name?.takeIf { view.sims.size > 1 })
            if (about.isNotEmpty()) Text(about.joinToString(), style = Type.small, color = LocalPalette.current.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    talk.numbers.singleOrNull()?.takeIf { talk.canAnswer }?.let { number -> RoundButton(Icons.phone, "Call") { on(Event.Call(number)) } }
    RoundButton(Icons.about, "About this conversation") { on(Event.Go(Page.ABOUT)) }
}

@Composable
private fun Messages(talk: Talk, view: View, modifier: Modifier, on: (Event) -> Unit) {
    // The list grows upwards, so its first row is the last message.
    val all = remember(view.messages) { view.messages.reversed() }
    val waiting = view.waiting.filter { it.numbers == talk.numbers && (it.numbers.size == 1 || !it.apart) }.sortedByDescending { it.at }
    val state = remember { LazyListState((all.indexOfFirst { it.id == view.goal }).coerceAtLeast(0)) }
    LaunchedEffect(view.goal) { all.indexOfFirst { it.id == view.goal }.let { if (it >= 0) state.scrollToItem(it) } }
    LaunchedEffect(all.firstOrNull()?.id) { if (all.firstOrNull()?.mine == true || state.firstVisibleItemIndex <= 2 && view.goal == null) state.animateScrollToItem(0) }
    LazyColumn(modifier.fillMaxWidth(), state, reverseLayout = true, verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.Bottom)) {
        items(waiting, { "later ${it.id}" }) { one -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) { WaitingCard(one, view, Modifier.widthIn(max = 320.dp), on) } }
        itemsIndexed(all, { _, one -> "${one.id}" }) { index, one ->
            val (older, newer) = all.getOrNull(index + 1) to all.getOrNull(index - 1)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (older == null || dayOf(older.at) != dayOf(one.at)) Box(Modifier.fillMaxWidth().padding(top = 10.dp), contentAlignment = Alignment.Center) { Heading(dayOf(one.at)) }
                Bubble(one, talk, view, named = talk.isGroup && !one.mine && older?.from != one.from, timed = newer == null || newer.from != one.from || newer.at - one.at > CLOSE_MS, on)
            }
        }
        if (view.hasOlder) item("older") { WordButton("Show older messages", Modifier.fillMaxWidth(), Weight.LINE, tall = 48.dp) { on(Event.Older) } }
    }
}

/** One message, and under it when it was and how far it got. Holding it opens a menu. */
@Composable
private fun Bubble(one: Message, talk: Talk, view: View, named: Boolean, timed: Boolean, on: (Event) -> Unit) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), if (one.mine) Alignment.End else Alignment.Start) {
    val colours = LocalPalette.current
    var menu by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    if (named) Small(view.people.name(one.from))
    Box {
        val shape = RoundedCornerShape(22.dp, 22.dp, if (one.mine) 6.dp else 22.dp, if (one.mine) 22.dp else 6.dp)
        val (back, front) = if (one.mine) colours.accent to colours.onAccent else colours.card to colours.ink
        Column(
            Modifier.widthIn(max = 320.dp).clip(shape).background(back).then(if (back == colours.ground) Modifier.border(1.5.dp, colours.line, shape) else Modifier).combinedClickable(onLongClickLabel = "Show what can be done", onLongClick = { menu = true }) { if (one.stage == Stage.FAILED) on(Event.Again(one)) },
        ) {
            one.pieces.forEach { PieceView(it, front, { menu = true }, on) }
            if (one.text.isNotBlank()) Text(linked(one.text, on), Modifier.padding(horizontal = 16.dp, vertical = 11.dp), style = Type.body, color = front)
            else if (one.pieces.isEmpty()) Text(if (one.stage == Stage.FETCHING) "Being downloaded" else if (one.stage == Stage.OFFERED) "This message waits to be downloaded" else "Empty message", Modifier.padding(horizontal = 16.dp, vertical = 11.dp), style = Type.body, color = front)
        }
        Menu(menu, { menu = false }) { item ->
            if (one.text.isNotBlank()) item("Copy", Icons.copy) { on(Event.Copy(one.text)) }
            if (one.text.isNotBlank() || one.pieces.isNotEmpty()) item("Forward", Icons.forward) { on(Event.New(one.text, one.pieces)) }
            one.pieces.forEach { piece -> item("Save ${piece.word.lowercase()}", Icons.save) { on(Event.Keep(piece)) } }
            if (one.stage == Stage.FAILED) item("Try again", Icons.sync) { on(Event.Again(one)) }
            item("Delete", Icons.bin) { deleting = true }
        }
    }
    view.codes[one.id]?.let { code -> WordButton("Copy ${spaced(code)}", weight = Weight.SOFT, icon = Icons.copy, tall = 48.dp) { on(Event.Copy(code, secret = true)) } }
    view.meetings[one.id]?.let { meeting -> WordButton("Add ${meeting.words}", weight = Weight.SOFT, icon = Icons.calendar, tall = 48.dp) { on(Event.AddMeeting(meeting, view.people.name(talk.numbers))) } }
    if (one.stage == Stage.OFFERED) WordButton("Download", weight = Weight.SOFT, icon = Icons.save, tall = 48.dp) { on(Event.Fetch(one)) }
    Foot(one, one.id in view.byLauncher, timed)
    if (deleting) SureDialog("Delete this message?", "It is gone from this phone. The others keep theirs.", "Delete", { deleting = false }) { on(Event.Delete(one)) }
}

/** "13:20, delivered". What didn't go says so in red, and what the launcher sent in orange. */
@Composable
private fun Foot(one: Message, byLauncher: Boolean, timed: Boolean) {
    val colours = LocalPalette.current
    when {
        one.stage == Stage.FAILED -> Text("Not sent. Tap it to try again.", style = Type.heading, color = colours.wrong)
        one.stage == Stage.SENDING -> Small("Being sent")
        byLauncher -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.wave, null, Modifier.size(18.dp), tint = colours.launcher)
            Text("Sent by the launcher after your yes, ${timeOf(one.at)}", style = Type.heading, color = colours.launcher)
        }
        timed -> Small(timeOf(one.at) + if (one.stage == Stage.DELIVERED) ", delivered" else "")
    }
}

/** A picture, or the name of a file. A tap opens it in the app that shows such files. */
@Composable
private fun PieceView(piece: Piece, front: Color, onHold: () -> Unit, on: (Event) -> Unit) {
    val picture = if (piece.isPicture) loaded(piece.where, 900) else null
    val open = Modifier.combinedClickable(onClickLabel = "Open", onLongClick = onHold) { on(Event.OpenPiece(piece)) }
    if (picture != null) Image(picture, "Photo", open.widthIn(max = 320.dp).heightIn(max = 380.dp), contentScale = ContentScale.Fit)
    else Row(open.heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 11.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Icon(if (piece.isPicture) Icons.photo else Icons.file, null, tint = front)
        Text(piece.name.ifBlank { piece.word }, style = Type.strong, color = front, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** [text] with its links to tap. They open in the browser, never in this app. */
private fun linked(text: String, on: (Event) -> Unit): AnnotatedString = buildAnnotatedString {
    append(text)
    val links = Patterns.WEB_URL.matcher(text)
    while (links.find()) {
        val link = links.group()
        // "tomorrow.See" looks like a link too, but nobody means it.
        if (link.startsWith("http", ignoreCase = true) || link.startsWith("www.", ignoreCase = true) || '/' in link) addLink(LinkAnnotation.Clickable(link, TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline))) { on(Event.OpenLink(link)) }, links.start(), links.end())
    }
}

/** Messages that come this soon after each other share one time. */
private const val CLOSE_MS = 5 * 60_000L
