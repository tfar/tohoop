package io.github.tfar.tohoop.android

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import io.github.tfar.tohoop.core.model.PickedFile
import io.github.tfar.tohoop.core.ui.AttachmentPicker
import io.github.tfar.tohoop.core.ui.AttachmentSources
import io.github.tfar.tohoop.core.ui.FileOpener
import java.io.File

/**
 * Attachment sources on Android (ADR-0029): the system camera, the Photo Picker (no storage
 * permission) and the document picker. The app declares the camera permission for QR codes,
 * so Android requires it for the system camera too; the app asks in context.
 */
internal object AndroidAttachmentSources : AttachmentSources {
    @Composable
    override fun rememberPicker(onPicked: (PickedFile) -> Unit): AttachmentPicker {
        val context = LocalContext.current
        val deliver by rememberUpdatedState(onPicked)
        // Survives the activity being recreated while the camera app is open.
        var photoPath by rememberSaveable { mutableStateOf<String?>(null) }
        val takePicture =
            rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
                val file = photoPath?.let(::File)
                if (taken && file != null && file.length() > 0) {
                    deliver(
                        PickedFile(file.name, "image/jpeg", file.length()) { file.readBytes().also { file.delete() } },
                    )
                } else {
                    file?.delete()
                }
                photoPath = null
            }
        val startCamera = {
            val file = cameraFile(context)
            photoPath = file.absolutePath
            takePicture.launch(FileProvider.getUriForFile(context, authority(context), file))
        }
        val permission =
            rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission(),
            ) { granted -> if (granted) startCamera() }
        val picture =
            rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
                uri?.let { deliver(picked(context, it)) }
            }
        val document =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                uri?.let { deliver(picked(context, it)) }
            }
        return remember(context) {
            object : AttachmentPicker {
                override val canTakePhoto = context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)

                override fun takePhoto() {
                    val granted =
                        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                            PackageManager.PERMISSION_GRANTED
                    if (granted) startCamera() else permission.launch(Manifest.permission.CAMERA)
                }

                override fun pickPicture() {
                    picture.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }

                override fun pickFile() {
                    document.launch(arrayOf("*/*"))
                }
            }
        }
    }

    /** A new file for the camera app to write into; only this app and the camera see it. */
    private fun cameraFile(context: Context): File =
        context.cacheDir
            .resolve("camera")
            .apply { mkdirs() }
            .resolve("photo-${System.currentTimeMillis()}.jpg")

    /** Name, type and size from the provider; the content is read later, off the main thread. */
    private fun picked(
        context: Context,
        uri: Uri,
    ): PickedFile {
        val resolver = context.contentResolver
        var name = "file"
        var size: Long? = null
        val columns = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        resolver.query(uri, columns, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                cursor.getString(0)?.let { name = it }
                size = cursor.getLong(1).takeIf { !cursor.isNull(1) }
            }
        }
        val type = resolver.getType(uri) ?: "application/octet-stream"
        return PickedFile(name, type, size) {
            checkNotNull(resolver.openInputStream(uri)) { "No content for the picked file" }.use { it.readBytes() }
        }
    }
}

/** Opens a stored attachment with the system viewer. Read access only for this file (ADR-0029). */
internal class AndroidFileOpener(
    private val context: Context,
) : FileOpener {
    override fun open(
        path: String,
        mimeType: String,
    ): Boolean {
        val uri = FileProvider.getUriForFile(context, authority(context), File(path))
        val intent =
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, mimeType)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }
}

/** The authority of the app's FileProvider (AndroidManifest.xml). */
internal fun authority(context: Context): String = context.packageName + ".files"
