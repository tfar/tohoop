package io.github.tfar.tohoop.feature.tasks

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import io.github.tfar.tohoop.core.ui.IconAction
import io.github.tfar.tohoop.core.ui.LocalAttachmentSources
import io.github.tfar.tohoop.core.ui.resources.ic_attach_file
import io.github.tfar.tohoop.core.ui.resources.ic_close
import io.github.tfar.tohoop.core.ui.resources.ic_description
import io.github.tfar.tohoop.core.ui.resources.ic_image
import io.github.tfar.tohoop.core.ui.resources.ic_photo_camera
import io.github.tfar.tohoop.core.ui.resources.ic_photo_library
import io.github.tfar.tohoop.feature.tasks.resources.Res
import io.github.tfar.tohoop.feature.tasks.resources.attach_adding
import io.github.tfar.tohoop.feature.tasks.resources.attach_file
import io.github.tfar.tohoop.feature.tasks.resources.attach_no_app
import io.github.tfar.tohoop.feature.tasks.resources.attach_not_yet
import io.github.tfar.tohoop.feature.tasks.resources.attach_offline
import io.github.tfar.tohoop.feature.tasks.resources.attach_open
import io.github.tfar.tohoop.feature.tasks.resources.attach_picture
import io.github.tfar.tohoop.feature.tasks.resources.attach_remove
import io.github.tfar.tohoop.feature.tasks.resources.attach_take_photo
import io.github.tfar.tohoop.feature.tasks.resources.attach_too_large
import io.github.tfar.tohoop.feature.tasks.resources.attach_unreadable
import io.github.tfar.tohoop.feature.tasks.resources.attachments_title
import io.github.tfar.tohoop.feature.tasks.resources.size_kb
import io.github.tfar.tohoop.feature.tasks.resources.size_mb
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import io.github.tfar.tohoop.core.ui.resources.Res as UiRes

/**
 * Attachments of the task in the editor (ADR-0029): thumbnails or file icons, open and remove,
 * and buttons for the platform's sources. On desktop, files dropped on the editor come here too.
 */
@Composable
internal fun AttachmentSection(
    editor: TaskEditor,
    events: ListDetailViewModel.AttachmentEvents,
) {
    Text(stringResource(Res.string.attachments_title), style = MaterialTheme.typography.titleSmall)
    editor.attachments.forEach { AttachmentLine(it, events) }
    editor.attachmentNotice?.let { notice ->
        Text(
            stringResource(notice.text()),
            style = MaterialTheme.typography.bodySmall,
            color =
                if (notice ==
                    AttachmentNotice.ADDING
                ) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.error
                },
        )
    }
    SourceButtons(events)
}

@Composable
private fun SourceButtons(events: ListDetailViewModel.AttachmentEvents) {
    val sources = LocalAttachmentSources.current ?: return
    val picker = sources.rememberPicker(events::onAdd)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (picker.canTakePhoto) {
            SourceButton(
                UiRes.drawable.ic_photo_camera,
                Res.string.attach_take_photo,
                picker::takePhoto,
            )
        }
        SourceButton(UiRes.drawable.ic_photo_library, Res.string.attach_picture, picker::pickPicture)
        SourceButton(UiRes.drawable.ic_attach_file, Res.string.attach_file, picker::pickFile)
    }
}

@Composable
private fun SourceButton(
    icon: DrawableResource,
    label: StringResource,
    onClick: () -> Unit,
) {
    OutlinedButton(onClick = onClick) {
        Icon(painterResource(icon), contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(label))
    }
}

@Composable
private fun AttachmentLine(
    item: AttachmentUi,
    events: ListDetailViewModel.AttachmentEvents,
) {
    val attachment = item.attachment
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(
                onClickLabel = stringResource(Res.string.attach_open, attachment.name),
            ) { events.onOpen(attachment) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Preview(item)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(attachment.name, style = MaterialTheme.typography.bodyLarge)
            Text(
                sizeText(attachment.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconAction(UiRes.drawable.ic_close, stringResource(Res.string.attach_remove, attachment.name), {
            events.onRemove(attachment)
        })
    }
}

/** The thumbnail of a picture, or an icon for its kind. Decorative: the name is the label. */
@Composable
private fun Preview(item: AttachmentUi) {
    val bitmap =
        remember(item.thumbnail) { item.thumbnail?.let { runCatching { it.bytes.decodeToImageBitmap() }.getOrNull() } }
    if (bitmap != null) {
        Image(
            bitmap,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(PREVIEW).clip(RoundedCornerShape(8.dp)),
        )
    } else {
        val icon = if (item.attachment.isImage) UiRes.drawable.ic_image else UiRes.drawable.ic_description
        Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(PREVIEW))
    }
}

/** "412 KB" or "3 MB": whole numbers, so no locale decimal separator is needed. */
@Composable
private fun sizeText(bytes: Long): String =
    if (bytes >=
        MB
    ) {
        stringResource(Res.string.size_mb, ((bytes + MB / 2) / MB).toInt())
    } else {
        stringResource(
            Res.string.size_kb,
            (
                (
                    bytes +
                        KB -
                        1
                ) /
                    KB
            ).toInt(),
        )
    }

private fun AttachmentNotice.text(): StringResource =
    when (this) {
        AttachmentNotice.ADDING -> Res.string.attach_adding
        AttachmentNotice.TOO_LARGE -> Res.string.attach_too_large
        AttachmentNotice.UNREADABLE -> Res.string.attach_unreadable
        AttachmentNotice.NOT_YET_AVAILABLE -> Res.string.attach_not_yet
        AttachmentNotice.OFFLINE -> Res.string.attach_offline
        AttachmentNotice.NO_APP -> Res.string.attach_no_app
    }

private const val KB = 1024L
private const val MB = 1024L * 1024
private val PREVIEW = 48.dp
