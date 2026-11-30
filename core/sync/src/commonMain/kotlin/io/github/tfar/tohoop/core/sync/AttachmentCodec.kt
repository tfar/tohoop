package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.Attachment
import io.github.tfar.tohoop.core.model.AttachmentId
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The elements of the task set field `attachments` (ADR-0029): one small JSON object per
 * attachment. Elements from other devices are untrusted: malformed ones are ignored.
 */
public object AttachmentCodec {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    public fun encode(attachment: Attachment): String =
        json.encodeToString(
            Element.serializer(),
            Element(
                attachment.id.value,
                attachment.name,
                attachment.mimeType,
                attachment.size,
                attachment.hasThumbnail,
            ),
        )

    public fun decode(element: String): Attachment? {
        val dto = runCatching { json.decodeFromString(Element.serializer(), element) }.getOrNull() ?: return null
        val id = AttachmentId(dto.id)
        return Attachment(id, dto.name.take(MAX_NAME), dto.type.take(MAX_TYPE), dto.size, dto.thumb)
            .takeIf { id.isValid && dto.size >= 0 }
    }

    @Serializable
    private data class Element(
        val id: String,
        val name: String,
        val type: String,
        val size: Long,
        val thumb: Boolean = false,
    )

    private const val MAX_NAME = 255
    private const val MAX_TYPE = 127
}
