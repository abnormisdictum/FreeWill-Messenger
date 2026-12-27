package freewill.alerts

import android.Manifest.permission.POST_NOTIFICATIONS
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.graphics.drawable.IconCompat

/** One line of a conversation, as a notification shows it. */
class Line(val from: String, val text: String, val at: Long)

/** A conversation to tell of: [name] is whom it is with, and [lines] is what is new, the oldest first. */
class News(val thread: Long, val numbers: List<String>, val name: String, val lines: List<Line>, val photo: Bitmap?, val code: String?, val canAnswer: Boolean, val quiet: Boolean)

/** Android's notifications about new messages. Tapping one opens [screen]. */
class Alerts(private val context: Context, private val screen: Intent) {
    private val manager = NotificationManagerCompat.from(context)

    init {
        manager.createNotificationChannels(listOf(
            NotificationChannel(LOUD, "New messages", NotificationManager.IMPORTANCE_HIGH),
            NotificationChannel(QUIET, "Quiet conversations", NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(FAILED, "Messages that weren’t sent", NotificationManager.IMPORTANCE_DEFAULT),
        ))
    }

    fun show(news: News) = post(news.thread, notification(news))

    /** Says that a message to [name] didn't go. */
    fun failed(thread: Long, name: String) = post(-thread, builder(FAILED, thread).setContentTitle("Not sent to $name").setContentText("Tap to see it and try again.").build())

    /** Takes away what there is about [thread]. */
    fun clear(thread: Long) { manager.cancel(tag(thread), ID); manager.cancel(tag(-thread), ID) }

    @SuppressLint("MissingPermission") // It is looked at right here.
    private fun post(about: Long, what: Notification) {
        if (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(POST_NOTIFICATIONS) == PERMISSION_GRANTED) manager.notify(tag(about), ID, what)
    }

    private fun builder(channel: String, thread: Long) = NotificationCompat.Builder(context, channel).setSmallIcon(R.drawable.message).setAutoCancel(true)
        .setContentIntent(PendingIntent.getActivity(context, 0, Intent(screen).setData(Uri.parse("$TALK:$thread")), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))

    private fun notification(news: News): Notification = builder(if (news.quiet) QUIET else LOUD, news.thread).run {
        val group = news.numbers.size > 1
        val style = NotificationCompat.MessagingStyle(Person.Builder().setName("Me").build()).setGroupConversation(group)
        if (group) style.setConversationTitle(news.name)
        news.lines.forEach { line -> style.addMessage(line.text, line.at, Person.Builder().setName(line.from).setKey(line.from).setIcon(news.photo?.takeIf { !group }?.let(IconCompat::createWithBitmap)).build()) }
        setStyle(style)
        setCategory(NotificationCompat.CATEGORY_MESSAGE)
        // On a locked phone that hides what is private, it only says that something came.
        setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        setPublicVersion(builder(LOUD, news.thread).setContentTitle("New message").build())
        if (news.code != null) addAction(button("Copy ${news.code}", ButtonReceiver.COPY, news) { putExtra(ButtonReceiver.CODE, news.code) }.build())
        else if (news.canAnswer) addAction(button("Reply", ButtonReceiver.REPLY, news).addRemoteInput(RemoteInput.Builder(ButtonReceiver.ANSWER).setLabel("Text ${news.name}").build()).setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY).build())
        addAction(button("Mark as read", ButtonReceiver.READ, news).setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ).setShowsUserInterface(false).build())
        build()
    }

    /** Android writes the answer into it, so the one for that has to be open to change. */
    private fun button(name: String, what: String, news: News, more: Intent.() -> Unit = {}): NotificationCompat.Action.Builder {
        val intent = Intent(what, Uri.parse("$TALK:${news.thread}"), context, ButtonReceiver::class.java).putExtra(ButtonReceiver.NUMBERS, news.numbers.toTypedArray()).apply(more)
        val open = if (what == ButtonReceiver.REPLY && Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else if (what == ButtonReceiver.REPLY) 0 else PendingIntent.FLAG_IMMUTABLE
        return NotificationCompat.Action.Builder(null, name, PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or open)).setAuthenticationRequired(what != ButtonReceiver.READ)
    }

    companion object {
        /** The address of a conversation, as the screen gets it, is this and Android's number for it. */
        const val TALK = "talk"
        private const val LOUD = "messages"
        private const val QUIET = "quiet"
        private const val FAILED = "failed"
        private const val ID = 1
        private fun tag(about: Long) = "$about"
    }
}
