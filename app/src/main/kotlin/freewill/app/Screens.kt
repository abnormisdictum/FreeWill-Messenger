package freewill.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts.GetContent
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.activity.result.contract.ActivityResultContracts.TakePicture
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** What only an open screen can ask Android for. */
class Screens(private val context: Context) {
    /** The screen that is open now, if any, and whether the person sees it. */
    @Volatile var open: ComponentActivity? = null
    @Volatile var isInFront = false

    /** Android's own page about this app. */
    fun appInfo() = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

    /** Has Android ask whether this should be the app for messages, and then for what goes with it. */
    suspend fun becomeMessenger(question: Intent) {
        ask(StartActivityForResult(), question)
    }

    /** Asks for what is still missing. Android gives most of it to the app for messages without asking. */
    suspend fun allow() {
        val missing = NEEDED.filter { context.checkSelfPermission(it) != PERMISSION_GRANTED }
        if (missing.isNotEmpty()) ask(RequestMultiplePermissions(), missing.toTypedArray())
    }

    /** The pictures that the person picks. */
    suspend fun photos(): List<Uri> = ask(PickMultipleVisualMedia(MOST_PHOTOS), PickVisualMediaRequest(PickVisualMedia.ImageOnly)).orEmpty()

    /** The picture that the person takes into [place]; null when they don't. */
    suspend fun camera(place: Uri): Uri? = place.takeIf { ask(TakePicture(), place) == true }

    suspend fun file(): Uri? = ask(GetContent(), "*/*")

    /** Opens one of Android's own questions and waits until it is closed. Without a screen there is nobody to ask. */
    private suspend fun <I, O> ask(contract: ActivityResultContract<I, O>, input: I): O? = withContext(Dispatchers.Main) {
        val registry = open?.activityResultRegistry ?: return@withContext null
        suspendCancellableCoroutine<O?> { waiting ->
            var close = {}
            val question = registry.register(UUID.randomUUID().toString(), contract) { answer -> close(); waiting.resume(answer) { _, _, _ -> } }
            close = question::unregister
            waiting.invokeOnCancellation { question.unregister() }
            question.launch(input)
        }
    }

    private companion object {
        const val MOST_PHOTOS = 10
        val NEEDED = listOfNotNull(
            Manifest.permission.READ_SMS, Manifest.permission.SEND_SMS, Manifest.permission.RECEIVE_SMS, Manifest.permission.RECEIVE_MMS, Manifest.permission.RECEIVE_WAP_PUSH,
            Manifest.permission.READ_CONTACTS, Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_PHONE_NUMBERS, Manifest.permission.POST_NOTIFICATIONS.takeIf { Build.VERSION.SDK_INT >= 33 },
        )
    }
}
