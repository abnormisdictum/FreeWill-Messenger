package freewill.drawing

import android.app.Activity
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import freewill.contracts.Choices
import freewill.contracts.Event
import freewill.contracts.Notice
import freewill.contracts.Page
import freewill.contracts.View
import kotlinx.coroutines.delay

/** How much room the app has. It depends on the window, not on what kind of device it is. */
internal enum class Room {
    /** A phone upright: one thing at a time, and the parts of the app at the bottom. */
    NARROW,

    /** A phone sideways: two halves, and the parts at the side. */
    LOW,

    /** A tablet upright: the list beside the person, and the parts at the bottom. */
    MIDDLE,

    /** A tablet sideways: the list beside the person, and the parts at the side. */
    WIDE;

    val twoPanes get() = this == MIDDLE || this == WIDE
}

internal fun roomFor(width: Dp, height: Dp): Room = when {
    width < 560.dp -> Room.NARROW
    height < 480.dp -> Room.LOW
    width < 840.dp -> Room.MIDDLE
    else -> Room.WIDE
}

internal val LocalRoom = compositionLocalOf { Room.NARROW }

/** Draws [view], and nothing it isn't given; what the person does on it goes to [on]. */
@Composable
fun FreeWillScreen(view: View, photos: (String, Int) -> Bitmap?, on: (Event) -> Unit) = Themed(view, photos) {
    val written = remember(view.start) { Written(view.start) }
    val search = remember { mutableStateOf<String?>(null) }
    BackHandler(view.page == Page.MESSAGES && search.value != null) { search.value = null; on(Event.Search("")) }
    PageOnScreen(view, written, search) { event ->
        // What was being written to someone goes with their conversation.
        if (event is Event.DeleteTalk && event.talk.key == view.talk?.key) written.text = ""
        on(event)
    }
    view.notice?.let { NoticeBar(it, on) }
    view.update?.let { UpdateDialog(it, on) }
}

/** The theme, the photos and the room that everything on the screen uses. */
@Composable
internal fun Themed(view: View, photos: (String, Int) -> Bitmap?, content: @Composable () -> Unit) {
    val palette = paletteOf(view.choices)
    val source = remember(view.people) { PhotoSource(view.people, photos) }
    StatusBar(palette.dark)
    MaterialTheme(scheme(palette)) {
        BoxWithConstraints(Modifier.fillMaxSize().background(palette.ground).imePadding()) {
            CompositionLocalProvider(LocalPalette provides palette, LocalPhotos provides source, LocalRoom provides roomFor(maxWidth, maxHeight)) { content() }
        }
    }
}

@Composable
internal fun paletteOf(choices: Choices): Palette {
    val (dark, context) = isSystemInDarkTheme() to LocalContext.current
    return remember(choices.theme, choices.accent, dark) { palette(choices.theme, choices.accent, dark, context) }
}

@Composable
private fun PageOnScreen(view: View, written: Written, search: MutableState<String?>, on: (Event) -> Unit) = Box(Modifier.fillMaxSize().safeDrawingPadding()) {
    when (view.page) {
        Page.WELCOME -> WelcomePage(view, on)
        Page.MESSAGES, Page.TALK -> Framed(view, on) { Conversations(view, written, search, on) }
        Page.NEW -> NewPage(view, written, on)
        Page.ABOUT -> AboutPage(view, on)
        Page.SETTINGS -> SettingsPage(view, on)
        Page.LOOK -> LookPage(view, on)
        Page.LAUNCHER -> LauncherPage(view, on)
        Page.SECRET -> SecretPage(view, on)
        Page.DEEDS -> DeedsPage(view, on)
        Page.LOG -> LogPage(view, on)
    }
}

@Composable
private fun Framed(view: View, on: (Event) -> Unit, page: @Composable () -> Unit) = Column(Modifier.fillMaxSize().padding(start = if (LocalRoom.current == Room.NARROW) 20.dp else 24.dp, end = if (LocalRoom.current == Room.NARROW) 20.dp else 24.dp, top = 8.dp)) {
    Broken(view, on)
    Box(Modifier.weight(1f)) { page() }
}

/** The list and the conversation: one at a time, or beside each other where there is room. */
@Composable
private fun Conversations(view: View, written: Written, search: MutableState<String?>, on: (Event) -> Unit) {
    val room = LocalRoom.current
    if (room.twoPanes) Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
        Box(Modifier.width(if (room == Room.WIDE) 380.dp else 300.dp)) { MessagesPage(view, search, on) }
        Box(Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.Center) { if (view.page == Page.TALK) TalkPage(view, written, on) else Small("Choose a conversation.") }
    } else if (view.page == Page.MESSAGES) MessagesPage(view, search, on)
    else if (room == Room.LOW) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { FacesColumn(view, on); TalkPage(view, written, on) }
    else TalkPage(view, written, on)
}

/** The modules that stopped working, and a way to start them again. The rest of the app goes on. */
@Composable
private fun Broken(view: View, on: (Event) -> Unit) = view.broken.forEach { name ->
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Text("“$name” stopped working.", Modifier.weight(1f), style = Type.small, color = LocalPalette.current.ink)
        WordButton("Try again", weight = Weight.LINE, tall = 48.dp) { on(Event.TryAgain(name)) }
    }
}

/** Says what happened, for a while, over the bottom of the page. */
@Composable
private fun NoticeBar(notice: Notice, on: (Event) -> Unit) {
    val colours = LocalPalette.current
    LaunchedEffect(notice) { delay(6_000); on(Event.ReadNotice) }
    Box(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), contentAlignment = Alignment.BottomCenter) {
        Row(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(colours.ink).clickable(onClickLabel = "Close") { on(Event.ReadNotice) }.padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
            Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
        ) {
            Text(notice.text, Modifier.weight(1f).padding(vertical = 8.dp), style = Type.body, color = colours.ground)
        }
    }
}

/** Says what this app is, and how to make it the one for messages. */
@Composable
private fun WelcomePage(view: View, on: (Event) -> Unit) = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    Column(Modifier.widthIn(max = 480.dp).verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(20.dp), Alignment.CenterHorizontally) {
        Icon(Icons.text, null, Modifier.size(64.dp), tint = LocalPalette.current.accent)
        Title("FreeWill Messenger")
        if (!view.canBeMessenger) return@Column Say("This device can’t send texts, so there is nothing for this app to do here.")
        Say("Plain texts and messages with pictures (SMS and MMS). Android lets only one app send and keep them. Your messages stay where they are, in Android’s own list, and any other app for texts finds them there if you change back.")
        Say("They never leave the phone through this app, except to whom you send them. It has no way to the internet, but to look for a new version of itself if you turn that on.")
        WordButton("Use it for messages", Modifier.fillMaxWidth()) { on(Event.BecomeMessenger) }
        if (view.refused) {
            Say("Did Android not ask, or refuse? For an app that wasn’t installed from a store, it first wants a yes of yours: open the page about this app, tap the three dots at the top, then “Allow restricted settings”. Come back and try again.")
            WordButton("Open the page about this app", Modifier.fillMaxWidth(), Weight.LINE) { on(Event.ShowAppInfo) }
        }
    }
}

@Composable
private fun Say(text: String) = Text(text, style = Type.body, color = LocalPalette.current.soft, textAlign = TextAlign.Center)

/** Android's own icons at the top stay readable on every theme. */
@Composable
private fun StatusBar(dark: Boolean) {
    val root = LocalView.current
    SideEffect {
        val window = (root.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, root).run { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark }
    }
}
