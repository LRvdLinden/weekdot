package nl.lrvdlinden.weekdot.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.lrvdlinden.weekdot.core.EventItem
import nl.lrvdlinden.weekdot.core.t
import nl.lrvdlinden.weekdot.data.AttachmentStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** "Attachments" card in the event screen: files kept with this event in Weekdot. */
@Composable
fun AttachmentsCard(e: EventItem) {
    val c = LocalWeekdot.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var rev by remember { mutableIntStateOf(0) }
    val files by produceState(emptyList<File>(), e.key, rev) {
        value = withContext(Dispatchers.IO) { AttachmentStore.list(context, e.key) }
    }
    var menu by remember { mutableStateOf(false) }
    var askDelete by remember { mutableStateOf<File?>(null) }
    var cameraPath by rememberSaveable { mutableStateOf<String?>(null) }

    fun report(r: AttachmentStore.Result) {
        when (r) {
            AttachmentStore.Result.TOO_LARGE ->
                Nav.show(t("This file is too large (max. %@).", Formatter.formatShortFileSize(context, AttachmentStore.MAX_BYTES)))
            AttachmentStore.Result.FAILED -> Nav.show(t("Could not add the attachment."))
            AttachmentStore.Result.OK -> {}
        }
        rev++
    }

    fun addUris(uris: List<Uri>, fallback: String) {
        if (uris.isEmpty()) return
        scope.launch {
            for (u in uris) report(withContext(Dispatchers.IO) { AttachmentStore.add(context, e.key, u, stamped(fallback)) })
        }
    }

    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { addUris(it, t("Attachments")) }
    val pickPhotos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { addUris(it, t("Photo")) }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val path = cameraPath ?: return@rememberLauncherForActivityResult
        cameraPath = null
        val f = File(path)
        if (!ok) { f.delete(); return@rememberLauncherForActivityResult }
        scope.launch { report(withContext(Dispatchers.IO) { AttachmentStore.addFile(context, e.key, f, stamped(t("Photo")) + ".jpg") }) }
    }
    val hasCamera = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }

    SectionHeader(t("Attachments"))
    Card {
        files.forEach { f ->
            Row(
                f.name,
                subtitle = Formatter.formatShortFileSize(context, f.length()),
                leading = { Icon(iconFor(f), null, tint = c.accent) },
                onClick = { openAttachment(context, f) },
                trailing = {
                    IconButton({ askDelete = f }) { Icon(Icons.Outlined.Delete, t("Delete Attachment"), tint = c.secondary) }
                },
            )
            Divider()
        }
        Box {
            Row(t("Add Attachment"), titleColor = c.accent, leading = { Icon(Icons.Outlined.AttachFile, null, tint = c.accent) }, onClick = { menu = true })
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text(t("Choose File")) }, onClick = { menu = false; pickFiles.launch(arrayOf("*/*")) })
                DropdownMenuItem(text = { Text(t("Choose Photo")) }, onClick = {
                    menu = false
                    pickPhotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                })
                if (hasCamera) DropdownMenuItem(text = { Text(t("Take Photo")) }, onClick = {
                    menu = false
                    runCatching {
                        val f = AttachmentStore.cameraFile(context)
                        cameraPath = f.absolutePath
                        takePhoto.launch(AttachmentStore.uri(context, f))
                    }.onFailure { cameraPath = null; Nav.show(t("Something went wrong")) }
                })
            }
        }
    }
    SectionFooter(t("Attachments stay in Weekdot on this device. They do not appear in other calendar apps."))

    askDelete?.let { f ->
        AlertDialog(
            onDismissRequest = { askDelete = null },
            title = { Text(t("Delete Attachment")) },
            text = { Text(f.name) },
            confirmButton = {
                TextButton({
                    askDelete = null
                    scope.launch { withContext(Dispatchers.IO) { AttachmentStore.delete(f) }; rev++ }
                }) { Text(t("Delete"), color = Color(0xFFFF3B30)) }
            },
            dismissButton = { TextButton({ askDelete = null }) { Text(t("Cancel"), color = c.accent) } },
        )
    }
}

/** Settings > Attachments: storage used and removing files of deleted events. */
@Composable
fun AttachmentsStorageScreen() {
    val c = LocalWeekdot.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var rev by remember { mutableIntStateOf(0) }
    var askClean by remember { mutableStateOf(false) }
    val info by produceState<Triple<Int, Long, List<File>>?>(null, rev) {
        value = withContext(Dispatchers.IO) {
            val all = AttachmentStore.all(context).map { it.second }
            Triple(all.size, all.sumOf { it.length() }, AttachmentStore.orphans(context))
        }
    }
    Page(t("Attachments"), onBack = { Nav.pop() }) {
        item {
            Card {
                Row(t("Files"), value = (info?.first ?: 0).toString())
                Divider()
                Row(t("Storage"), value = Formatter.formatShortFileSize(context, info?.second ?: 0))
            }
            SectionFooter(t("Attachments stay in Weekdot on this device. They do not appear in other calendar apps."))
        }
        item {
            Spacer(Modifier.height(20.dp))
            val orphans = info?.third.orEmpty()
            Card {
                Row(
                    t("Remove Attachments of Deleted Events"),
                    titleColor = if (orphans.isEmpty()) c.secondary else Color(0xFFFF3B30),
                    value = if (orphans.isEmpty()) null else Formatter.formatShortFileSize(context, orphans.sumOf { it.length() }),
                    onClick = if (orphans.isEmpty()) null else ({ askClean = true }),
                )
            }
            SectionFooter(t("Files of events that were deleted stay until you remove them here."))
        }
    }
    if (askClean) AlertDialog(
        onDismissRequest = { askClean = false },
        title = { Text(t("Remove Attachments of Deleted Events")) },
        confirmButton = {
            TextButton({
                askClean = false
                val list = info?.third.orEmpty()
                scope.launch {
                    withContext(Dispatchers.IO) { list.forEach { AttachmentStore.delete(it) } }
                    rev++
                    Nav.show(t("Attachments removed"))
                }
            }) { Text(t("Remove"), color = Color(0xFFFF3B30)) }
        },
        dismissButton = { TextButton({ askClean = false }) { Text(t("Cancel"), color = c.accent) } },
    )
}

private fun iconFor(f: File) = when {
    f.extension.equals("pdf", true) -> Icons.Outlined.PictureAsPdf
    AttachmentStore.mime(f).startsWith("image/") -> Icons.Outlined.Image
    else -> Icons.Outlined.Description
}

private fun stamped(base: String): String =
    base + " " + SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.US).format(Date())

private fun openAttachment(context: Context, f: File) {
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(AttachmentStore.uri(context, f), AttachmentStore.mime(f))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(Intent.createChooser(intent, f.name))
    } catch (_: ActivityNotFoundException) {
        Nav.show(t("Something went wrong"))
    } catch (_: IllegalArgumentException) {
        Nav.show(t("Something went wrong"))
    }
}
