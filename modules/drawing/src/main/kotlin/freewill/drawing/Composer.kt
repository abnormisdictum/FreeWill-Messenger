package freewill.drawing

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import freewill.contracts.Event
import freewill.contracts.Piece
import freewill.contracts.Source
import freewill.contracts.Start
import freewill.contracts.Talk
import freewill.contracts.View
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.delay

/** What is being written, and to whom. It lives above the layouts, so turning the phone loses none of it. */
internal class Written(start: Start) {
    var text by mutableStateOf(start.text)
    var numbers by mutableStateOf(start.numbers)
}

/** The box to write in, with what goes along above it. */
@Composable
internal fun Composer(talk: Talk, view: View, written: Written, on: (Event) -> Unit) {
    var later by remember { mutableStateOf(false) }
    val sim = view.simFor(talk.key)
    val send = { at: Long? -> val text = written.text.trim(); written.text = ""; on(Event.Send(talk.numbers, text, sim, at = at)) }
    // What is written is kept as a draft, soon after the last letter and when the conversation is left.
    LaunchedEffect(written, written.text) { delay(SOON_MS); on(Event.Write(talk, written.text)) }
    DisposableEffect(written) { onDispose { on(Event.Write(talk, written.text)) } }
    if (view.attached.isNotEmpty()) AttachedRow(view.attached, on)
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp).offset(x = (-6).dp), Arrangement.spacedBy(4.dp), Alignment.Bottom) {
        AttachButton(on, { later = true }.takeIf { written.text.isNotBlank() && view.attached.isEmpty() })
        WritingField(written.text, if (sim != null && view.sims.size > 1) "Text with ${sim.name}" else "Text", Modifier.weight(1f)) { written.text = it }
        SimButton(view, sim) { on(Event.Choose(view.choices.copy(sims = view.choices.sims + (talk.key to it.id)))) }
        if (written.text.isNotBlank() || view.attached.isNotEmpty()) RoundButton(Icons.send, "Send", LocalPalette.current.accent, LocalPalette.current.onAccent) { send(null) }
    }
    if (later) LaterDialog({ later = false }) { later = false; send(it) }
}

/** A line to write in that grows with what is written, up to some lines. */
@Suppress("DEPRECATION")
@Composable
internal fun WritingField(text: String, hint: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    val colours = LocalPalette.current
    BasicTextField(
        text, onChange, modifier.semantics { contentDescription = "Message" }, textStyle = Type.body.copy(color = colours.ink), maxLines = 6, cursorBrush = SolidColor(colours.accent), keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences),
        decorationBox = { inner ->
            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(colours.card).border(1.5.dp, colours.line, RoundedCornerShape(24.dp)).padding(horizontal = 18.dp, vertical = 11.dp), contentAlignment = Alignment.CenterStart) {
                if (text.isEmpty()) OneLine(hint, Type.body, colours.soft)
                inner()
            }
        },
    )
}

/** Adds something to the message, or has it sent later with [onLater]. */
@Composable
internal fun AttachButton(on: (Event) -> Unit, onLater: (() -> Unit)? = null) = Box {
    var open by remember { mutableStateOf(false) }
    RoundButton(Icons.clip, "Add a photo or file, or send later") { open = true }
    Menu(open, { open = false }) { item ->
        item("Photos", Icons.photo) { on(Event.Attach(Source.PHOTOS)) }
        item("Take a photo", Icons.camera) { on(Event.Attach(Source.CAMERA)) }
        item("File", Icons.file) { on(Event.Attach(Source.FILES)) }
        onLater?.let { item("Send later", Icons.clock, it) }
    }
}

/** What goes along with the message, each with a way to take it off. */
@Composable
internal fun AttachedRow(pieces: List<Piece>, on: (Event) -> Unit) = Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
    val colours = LocalPalette.current
    pieces.forEach { piece ->
        Box(Modifier.size(96.dp).clip(ROUND).background(colours.card)) {
            val picture = if (piece.isPicture) loaded(piece.where, 256) else null
            if (picture != null) Image(picture, "Photo", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Text(piece.name.ifBlank { piece.word }, Modifier.align(Alignment.BottomStart).padding(8.dp), style = Type.tiny, color = colours.ink, maxLines = 2)
            Box(Modifier.align(Alignment.TopEnd)) { RoundButton(Icons.close, "Take off ${piece.name.ifBlank { piece.word }}", colours.ground.copy(alpha = .8f)) { on(Event.Detach(piece)) } }
        }
    }
}

/** Asks when a text should go. */
@Composable
internal fun LaterDialog(onClose: () -> Unit, onPick: (Long) -> Unit) {
    var other by remember { mutableStateOf(false) }
    if (other) return MomentDialog(onClose, onPick)
    CardDialog("Send when?", onClose) {
        TellRow("Tomorrow at 08:00", "", { onPick(tomorrowAt(8)) })
        TellRow("Another time", "Choose a day and a time", { other = true })
        Small("Your phone has to be on then.")
    }
}

/** Asks for a day, then for a time. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MomentDialog(onClose: () -> Unit, onPick: (Long) -> Unit) {
    val today = LocalDate.now()
    var day by remember { mutableStateOf<LocalDate?>(null) }
    val chosen = day
    if (chosen == null) {
        val days = rememberDatePickerState(today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), yearRange = today.year..today.year + 1)
        DatePickerDialog(onClose, { WordButton("Next", tall = 48.dp) { days.selectedDateMillis?.let { day = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() } } }, colors = DatePickerDefaults.colors(containerColor = LocalPalette.current.ground)) { DatePicker(days, colors = DatePickerDefaults.colors(containerColor = LocalPalette.current.ground)) }
    } else {
        val time = rememberTimePickerState(8, 0, is24Hour = true)
        val at = momentAt(chosen, time.hour, time.minute)
        CardDialog(dayOf(at), onClose) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TimePicker(time) }
            if (at > System.currentTimeMillis()) WordButton("Send ${dayOf(at).lowercase()} at ${timeOf(at)}", Modifier.fillMaxWidth()) { onPick(at) } else Small("That time has passed.")
        }
    }
}

private const val SOON_MS = 400L
