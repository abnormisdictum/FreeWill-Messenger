package freewill.pictures

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.LruCache
import androidx.core.content.FileProvider
import freewill.contracts.Part
import freewill.contracts.Piece
import freewill.contracts.Problem
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

/** Loads pictures, keeps the files that wait to be sent, and makes them small enough for a message. */
class Pictures(private val context: Context) {
    private val loaded = object : LruCache<String, Bitmap>(MOST_KILOBYTES) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
    }

    /** The picture at [from], about [side] wide or high at most, the right way up; null when it can't be read. */
    fun load(from: String, side: Int): Bitmap? = "$side $from".let { key -> loaded[key] ?: decode(from, side)?.also { loaded.put(key, it) } }

    /** Contacts changed, and perhaps a photo with them. */
    fun forget() = loaded.evictAll()

    private fun decode(from: String, side: Int): Bitmap? = try {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, Uri.parse(from))) { decoder, about, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val times = side.toFloat() / maxOf(about.size.width, about.size.height)
            if (times < 1) decoder.setTargetSize((about.size.width * times).toInt().coerceAtLeast(1), (about.size.height * times).toInt().coerceAtLeast(1))
        }
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }

    /** Keeps a copy of what another app offers at [from], as that app lets it be seen only for a moment. */
    fun hold(from: Uri): Piece {
        val type = context.contentResolver.getType(from) ?: "application/octet-stream"
        val file = File(folder(), "${System.nanoTime()}")
        if (type.startsWith("image/") && type != GIF) {
            val picture = decode("$from", LARGE) ?: throw Problem("That picture can't be opened.")
            file.writeBytes(jpeg(picture, GOOD))
            return Piece("${Uri.fromFile(file)}", JPEG, "photo.jpg")
        }
        copy(from, file)
        return Piece("${Uri.fromFile(file)}", type, nameOf(from))
    }

    private fun copy(from: Uri, to: File) = try {
        val bytes = context.contentResolver.openInputStream(from)?.use { it.readNBytesUpTo(MOST_BYTES + 1) } ?: throw IOException("nothing there")
        if (bytes.size > MOST_BYTES) throw Problem("That file is too large for a message.")
        to.writeBytes(bytes)
    } catch (failure: IOException) {
        throw Problem("That file can't be opened.", cause = failure)
    } catch (refused: SecurityException) {
        throw Problem("The other app doesn't let that file be read.", cause = refused)
    }

    /** All bytes there are, but no more than [most]. */
    private fun java.io.InputStream.readNBytesUpTo(most: Int): ByteArray {
        val all = ByteArrayOutputStream()
        val some = ByteArray(16 * 1024)
        while (all.size() < most) { val count = read(some, 0, minOf(some.size, most - all.size())); if (count < 0) break; all.write(some, 0, count) }
        return all.toByteArray()
    }

    private fun nameOf(from: Uri): String = context.contentResolver.query(from, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }.orEmpty()

    /** [pieces] as parts of a message, with the pictures made smaller until all fit in [room] bytes. */
    fun parts(pieces: List<Piece>, room: Int): List<Part> {
        val (pictures, files) = pieces.partition { it.type == JPEG }
        val whole = files.associateWith { File(requireNotNull(Uri.parse(it.where).path)).readBytes() }
        val share = if (pictures.isEmpty()) 0 else (room - whole.values.sumOf { it.size }) / pictures.size
        if (whole.values.sumOf { it.size } > room || pictures.isNotEmpty() && share < LEAST_BYTES) throw Problem("That is too large. Your phone company takes ${room / 1024} KB in one message.")
        return pieces.map { piece -> Part(piece.type, whole[piece] ?: small(piece, share), piece.name) }
    }

    /** The picture in at most [most] bytes: first with less detail, then with fewer dots. */
    private fun small(piece: Piece, most: Int): ByteArray {
        SIDES.forEach { side ->
            val picture = decode(piece.where, side) ?: throw Problem("That picture can't be opened.")
            QUALITIES.forEach { quality -> jpeg(picture, quality).let { if (it.size <= most) return it } }
        }
        throw Problem("That picture can't be made small enough for a message.")
    }

    private fun jpeg(picture: Bitmap, quality: Int): ByteArray = ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()

    /** An empty place for the camera to put its picture in. */
    fun placeForCamera(): Uri = FileProvider.getUriForFile(context, "${context.packageName}.camera", File(File(context.cacheDir, "camera").apply { mkdirs() }, "${System.nanoTime()}.jpg"))

    /** Saves [piece] of a message to the phone, where the gallery and other apps find it. */
    fun save(piece: Piece) {
        val name = piece.name.substringAfterLast('/').ifBlank { "message-${System.currentTimeMillis()}" }
        val place = context.contentResolver.insert(if (piece.isPicture) MediaStore.Images.Media.EXTERNAL_CONTENT_URI else MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, name); put(MediaStore.MediaColumns.MIME_TYPE, piece.type) })
            ?: throw Problem("Android didn't let it be saved.")
        try {
            context.contentResolver.openInputStream(Uri.parse(piece.where))!!.use { from -> context.contentResolver.openOutputStream(place)!!.use { from.copyTo(it) } }
        } catch (failure: IOException) {
            context.contentResolver.delete(place, null, null)
            throw Problem("It couldn't be saved. Is the phone full?", cause = failure)
        }
    }

    /** Lets go of [pieces] that waited to be sent. */
    fun drop(pieces: List<Piece>) = pieces.mapNotNull { Uri.parse(it.where).takeIf { place -> place.scheme == "file" }?.path }.map(::File).filter { it.parentFile == folder() }.forEach(File::delete)

    /** Deletes what the camera left, and every file that isn't in [wanted]. */
    fun tidy(wanted: List<Piece>) {
        File(context.cacheDir, "camera").listFiles()?.forEach(File::delete)
        val names = wanted.map { it.where.substringAfterLast('/') }.toSet()
        folder().listFiles()?.filter { it.name !in names }?.forEach(File::delete)
    }

    private fun folder() = File(context.filesDir, "attached").apply { mkdirs() }

    private companion object {
        const val JPEG = "image/jpeg"
        const val GIF = "image/gif"
        const val GOOD = 90
        const val LARGE = 2048
        val SIDES = listOf(1600, 1200, 900, 640, 420, 240)
        val QUALITIES = listOf(85, 70, 55)
        const val LEAST_BYTES = 8 * 1024
        const val MOST_BYTES = 5 * 1024 * 1024
        const val MOST_KILOBYTES = 48 * 1024
    }
}

/** Has a name of its own, so that it can't clash with another library's. */
class CameraProvider : FileProvider()
