package nl.lrvdlinden.weekdot.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CalendarContract
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File

/**
 * Weekdot's own attachments: files kept with an event (ticket, PDF, photo), stored in the app's private files
 * under attachments/<event key>/. Android's calendar has no attachments, so these are only visible in Weekdot
 * on this device. The event key is EventItem.key (the series id for repeating events).
 */
object AttachmentStore {
    const val MAX_BYTES = 25L * 1024 * 1024

    enum class Result { OK, TOO_LARGE, FAILED }

    private fun root(ctx: Context) = File(ctx.filesDir, "attachments")
    private fun safe(s: String) = s.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "_" }
    private fun dir(ctx: Context, key: String) = File(root(ctx), safe(key))

    fun list(ctx: Context, key: String): List<File> =
        dir(ctx, key).listFiles()?.filter { it.isFile }?.sortedBy { it.lastModified() } ?: emptyList()

    /** Every attachment, with its event key (folder name). */
    fun all(ctx: Context): List<Pair<String, File>> =
        root(ctx).listFiles()?.filter { it.isDirectory }?.flatMap { d ->
            (d.listFiles()?.filter { it.isFile } ?: emptyList()).map { d.name to it }
        } ?: emptyList()

    /** Copies a picked document or photo into the event's folder. */
    fun add(ctx: Context, key: String, uri: Uri, fallbackName: String): Result = runCatching {
        val cr = ctx.contentResolver
        var name: String? = null
        var size = -1L
        cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { name = c.getString(it) }
                c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { size = c.getLong(it) }
            }
        }
        if (size > MAX_BYTES) return Result.TOO_LARGE
        var fileName = name?.takeIf { it.isNotBlank() } ?: fallbackName
        if (!fileName.contains('.')) {
            MimeTypeMap.getSingleton().getExtensionFromMimeType(cr.getType(uri))?.let { fileName += ".$it" }
        }
        val target = unique(dir(ctx, key).apply { mkdirs() }, fileName)
        var copied = 0L
        var tooLarge = false
        cr.openInputStream(uri)?.use { input ->
            target.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    copied += n
                    if (copied > MAX_BYTES) { tooLarge = true; break }
                    out.write(buf, 0, n)
                }
            }
        } ?: return Result.FAILED
        when {
            tooLarge -> { target.delete(); Result.TOO_LARGE }
            copied == 0L -> { target.delete(); Result.FAILED }
            else -> Result.OK
        }
    }.getOrDefault(Result.FAILED)

    /** Moves a file (e.g. a camera photo in the cache) into the event's folder. */
    fun addFile(ctx: Context, key: String, src: File, name: String): Result = runCatching {
        if (!src.exists() || src.length() == 0L) return Result.FAILED
        if (src.length() > MAX_BYTES) { src.delete(); return Result.TOO_LARGE }
        val target = unique(dir(ctx, key).apply { mkdirs() }, name)
        src.copyTo(target)
        src.delete()
        Result.OK
    }.getOrDefault(Result.FAILED)

    fun delete(file: File) {
        file.delete()
        file.parentFile?.takeIf { it.listFiles().isNullOrEmpty() }?.delete()
    }

    fun uri(ctx: Context, file: File): Uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)

    fun mime(file: File): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "application/octet-stream"

    /** A new, empty file for the camera to write to (shared through the FileProvider). */
    fun cameraFile(ctx: Context): File =
        File(ctx.cacheDir, "camera").apply { mkdirs() }.let { File(it, "photo-${System.currentTimeMillis()}.jpg") }

    /** Attachments whose event no longer exists in the device calendar (only checked with calendar access). */
    fun orphans(ctx: Context): List<File> {
        if (ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) return emptyList()
        val alive = HashMap<String, Boolean>()
        return all(ctx).filter { (key, _) ->
            !alive.getOrPut(key) {
                val id = key.toLongOrNull() ?: return@getOrPut true
                runCatching {
                    ctx.contentResolver.query(
                        ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id),
                        arrayOf(CalendarContract.Events._ID, CalendarContract.Events.DELETED), null, null, null,
                    )?.use { c -> c.moveToFirst() && c.getInt(1) == 0 } ?: true
                }.getOrDefault(true)
            }
        }.map { it.second }
    }

    private fun unique(dir: File, name: String): File {
        val clean = name.replace('/', '-').replace(':', '-').trim().ifBlank { "Attachment" }
        var f = File(dir, clean)
        if (!f.exists()) return f
        val base = clean.substringBeforeLast('.', clean)
        val ext = clean.substringAfterLast('.', "").let { if (it.isEmpty() || it == clean) "" else ".$it" }
        var i = 2
        while (f.exists()) { f = File(dir, "$base $i$ext"); i++ }
        return f
    }
}
