package freewill.drawing

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import freewill.contracts.Code
import freewill.contracts.Event
import freewill.contracts.Page
import freewill.contracts.Talk
import freewill.contracts.View
import freewill.contracts.Waiting

/** All conversations, the last one first, or what a search finds. */
@Composable
internal fun MessagesPage(view: View, search: MutableState<String?>, on: (Event) -> Unit) = Column(Modifier.fillMaxHeight(), Arrangement.spacedBy(12.dp)) {
    if (search.value == null) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        Title("Messages", Modifier.weight(1f), huge = LocalRoom.current != Room.LOW)
        LauncherRing { on(Event.Go(Page.LAUNCHER)) }
        RoundButton(Icons.search, "Search") { search.value = "" }
        RoundButton(Icons.gear, "Settings") { on(Event.Go(Page.SETTINGS)) }
    } else SearchRow(search, on)
    if (search.value.isNullOrBlank()) TalkList(view, Modifier.weight(1f), on) else FoundList(view, Modifier.weight(1f), on)
    if (search.value == null) WordButton("New message", Modifier.fillMaxWidth().padding(bottom = 14.dp), icon = Icons.plus, tall = 60.dp) { on(Event.Go(Page.NEW)) }
}

@Composable
private fun SearchRow(search: MutableState<String?>, on: (Event) -> Unit) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Field("", search.value.orEmpty(), Modifier.weight(1f).focusRequester(focus), hint = "Name, number or words") { search.value = it; on(Event.Search(it)) }
    RoundButton(Icons.close, "Close the search") { search.value = null; on(Event.Search("")) }
}

@Composable
private fun TalkList(view: View, modifier: Modifier, on: (Event) -> Unit) {
    val talks = view.talks ?: return Box(modifier)
    val later = view.waiting.filter { it.apart && it.numbers.size > 1 }
    // The newest conversation comes to the top, and one who looks at the top keeps seeing it.
    val state = rememberLazyListState()
    LaunchedEffect(talks.firstOrNull()?.thread, view.code) { if (state.firstVisibleItemIndex <= 2) state.animateScrollToItem(0) }
    LazyColumn(modifier.fillMaxWidth(), state) {
        view.code?.let { code -> item("code") { CodeCard(code, view, on) } }
        items(later, { "later ${it.id}" }) { WaitingCard(it, view, Modifier.padding(vertical = 6.dp).fillMaxWidth(), on) }
        if (talks.isEmpty()) item("none") { Small("No messages yet.") }
        items(talks, { "${it.thread} ${it.key}" }) { TalkRow(it, view, on) }
    }
}

/** A code to sign in somewhere, with a button that copies it. */
@Composable
private fun CodeCard(code: Code, view: View, on: (Event) -> Unit) {
    val colours = LocalPalette.current
    Row(Modifier.padding(bottom = 8.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(colours.ink).clickable { on(Event.Open(code.talk)) }.padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Code from ${view.people.name(code.talk.numbers)}", style = Type.small, color = colours.ground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            OneLine(spaced(code.digits), Type.title, colours.ground)
            OneLine("Never shown to the launcher", Type.small, colours.ground)
        }
        CopyButton { on(Event.Copy(code.digits, secret = true)) }
    }
}

/** A code of six in two halves is easier to read. */
internal fun spaced(digits: String) = if (digits.length == 6 && digits.all(Char::isDigit)) "${digits.take(3)} ${digits.drop(3)}" else digits

@Composable
private fun CopyButton(onClick: () -> Unit) {
    val colours = LocalPalette.current
    Row(Modifier.heightIn(min = 48.dp).clip(ROUND).background(colours.ground).clickable(onClick = onClick).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Icon(Icons.copy, null, Modifier.size(20.dp), tint = colours.ink)
        Text("Copy", style = Type.button, color = colours.ink)
    }
}

/** One conversation. Holding it opens a menu. */
@Composable
private fun TalkRow(talk: Talk, view: View, on: (Event) -> Unit) = Box {
    var menu by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val here = LocalRoom.current.twoPanes && view.talk?.key == talk.key
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(if (here) LocalPalette.current.tint else Color.Transparent).combinedClickable(onLongClickLabel = "Show what can be done", onLongClick = { menu = true }) { on(Event.Open(talk)) }.heightIn(min = 76.dp).padding(horizontal = if (LocalRoom.current.twoPanes) 10.dp else 0.dp, vertical = 8.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Portrait(talk.numbers, view.people, 52.dp)
        Column(Modifier.weight(1f)) {
            Text(view.people.name(talk.numbers), style = Type.strong, color = LocalPalette.current.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            LastLine(talk, view)
        }
        Column(horizontalAlignment = Alignment.End) {
            if (talk.at > 0) Small(shortly(talk.at))
            if (talk.unread > 0) Unread(talk.unread) else if (talk.key in view.choices.quiet) Icon(Icons.quiet, "Without a sound", Modifier.size(18.dp), tint = LocalPalette.current.soft)
        }
    }
    Menu(menu, { menu = false }) { item ->
        val (quiet, key) = view.choices.quiet to talk.key
        item(if (key in quiet) "With a sound again" else "Without a sound", Icons.quiet) { on(Event.Choose(view.choices.copy(quiet = if (key in quiet) quiet - key else quiet + key))) }
        item("Delete", Icons.bin) { deleting = true }
    }
    if (deleting) DeleteTalkDialog(talk, view, { deleting = false }, on)
}

@Composable
internal fun DeleteTalkDialog(talk: Talk, view: View, onClose: () -> Unit, on: (Event) -> Unit) = SureDialog("Delete this conversation?", "All messages with ${view.people.name(talk.numbers)} go, also what waits to be sent. This can’t be undone.", "Delete all of it", onClose) { on(Event.DeleteTalk(talk)) }

/** What was written last: a draft before a message. Orange is only for what the launcher wrote. */
@Composable
private fun LastLine(talk: Talk, view: View) {
    val colours = LocalPalette.current
    val draft = view.drafts[talk.key]
    val style = if (draft != null || talk.unread > 0 || talk.failed) Type.heading else Type.small
    val (text, colour) = when {
        draft != null -> "Draft: ${draft.text.ifBlank { draft.pieces.firstOrNull()?.word.orEmpty() }}" to if (draft.byLauncher) colours.launcher else colours.accent
        talk.failed -> "Not sent: ${talk.line}" to colours.wrong
        view.waiting.any { it.numbers == talk.numbers } && talk.line.isEmpty() -> "Waits to be sent" to colours.soft
        else -> talk.line to if (talk.unread > 0) colours.ink else colours.soft
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (draft?.byLauncher == true) Icon(Icons.wave, "By the launcher", Modifier.size(18.dp), tint = colours.launcher)
        Text(text.replace('\n', ' '), style = style, color = colour, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Unread(count: Int) = Box(Modifier.heightIn(min = 24.dp).widthIn(min = 24.dp).clip(CircleShape).background(LocalPalette.current.accent).semantics { contentDescription = "$count unread" }.padding(horizontal = 7.dp), contentAlignment = Alignment.Center) { Text("$count", style = Type.heading, color = LocalPalette.current.onAccent) }

/** The conversations with whom the search names, and the messages that say it. */
@Composable
private fun FoundList(view: View, modifier: Modifier, on: (Event) -> Unit) = key(view.query) { // another search begins at the top
    LazyColumn(modifier.fillMaxWidth()) {
        if (view.foundTalks.isEmpty() && view.found.isEmpty()) item { Small("Nothing says “${view.query}”.") }
        items(view.foundTalks, { "talk ${it.key}" }) { TalkRow(it, view, on) }
        if (view.found.isNotEmpty()) item { Box(Modifier.padding(top = 12.dp)) { Heading("In messages") } }
        items(view.found, { "${it.message.id}" }) { (message, talk) ->
            Row(Modifier.fillMaxWidth().clickable { on(Event.Open(talk, message)) }.heightIn(min = 68.dp).padding(vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Portrait(talk.numbers, view.people, 44.dp)
                Column(Modifier.weight(1f)) {
                    Text(view.people.name(talk.numbers), style = Type.strong, color = LocalPalette.current.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(around(message.line, view.query), style = Type.small, color = LocalPalette.current.soft, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Small(shortly(message.at))
            }
        }
    }
}

/** The part of [text] that has the first word of [query] in it, so that it can be seen in two lines. */
internal fun around(text: String, query: String): String {
    val at = text.indexOf(query.trim().substringBefore(' '), ignoreCase = true)
    return if (at < 40) text else "…" + text.substring(text.indexOf(' ', at - 30).takeIf { it in 0..at } ?: (at - 30)).trim()
}

/** The last conversations as faces only, beside one that is open on a phone held sideways. */
@Composable
internal fun FacesColumn(view: View, on: (Event) -> Unit) = LazyColumn(Modifier.width(68.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    items(view.talks.orEmpty(), { "${it.thread} ${it.key}" }) { talk ->
        val here = view.talk?.key == talk.key
        Box(Modifier.clip(CircleShape).background(if (here) LocalPalette.current.accent else Color.Transparent).clickable { on(Event.Open(talk)) }.semantics { contentDescription = view.people.name(talk.numbers) }.padding(4.dp)) {
            Portrait(talk.numbers, view.people, 50.dp)
            if (talk.unread > 0) Box(Modifier.align(Alignment.TopEnd)) { Unread(talk.unread) }
        }
    }
}

/** A text that waits for its time, with the ways to have it otherwise. */
@Composable
internal fun WaitingCard(waiting: Waiting, view: View, modifier: Modifier, on: (Event) -> Unit) = Column(modifier.clip(RoundedCornerShape(22.dp)).background(LocalPalette.current.tint).padding(16.dp), Arrangement.spacedBy(8.dp)) {
    val colours = LocalPalette.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (waiting.byLauncher) Icons.wave else Icons.clock, null, Modifier.size(20.dp), tint = if (waiting.byLauncher) colours.launcher else colours.ink)
        Text("${dayOf(waiting.at)} ${timeOf(waiting.at)}" + if (waiting.apart && waiting.numbers.size > 1) ", to ${view.people.name(waiting.numbers)}" else "", style = Type.heading, color = colours.ink)
    }
    Text(waiting.text, style = Type.body, color = colours.ink)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        WordButton("Send now", Modifier.weight(1f), Weight.LINE, tall = 48.dp) { on(Event.SendWaiting(waiting)) }
        WordButton("Don’t send", Modifier.weight(1f), Weight.LINE, tall = 48.dp) { on(Event.DropWaiting(waiting)) }
    }
}
