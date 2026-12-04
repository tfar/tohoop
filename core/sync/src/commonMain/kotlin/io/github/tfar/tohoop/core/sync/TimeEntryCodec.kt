package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.TimeEntry
import io.github.tfar.tohoop.core.model.UserId
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Instant

/**
 * The elements of the task set field `timeLog` (ADR-0053 rule 2): one small JSON object per
 * timed stretch. Elements from other devices are untrusted: malformed ones are ignored.
 */
public object TimeEntryCodec {
    private val json = Json { ignoreUnknownKeys = true }

    public fun encode(entry: TimeEntry): String =
        json.encodeToString(
            Element.serializer(),
            Element(entry.id, entry.user.value, entry.start.toString(), entry.end?.toString()),
        )

    public fun decode(element: String): TimeEntry? {
        val dto = runCatching { json.decodeFromString(Element.serializer(), element) }.getOrNull()
        val start = dto?.let { instant(it.start) }
        val end = dto?.end?.let(::instant)
        // A stopped stretch needs a readable end after its start.
        val valid =
            dto != null && start != null && validId(dto.id) && (dto.end == null || (end != null && end >= start))
        return if (valid) TimeEntry(checkNotNull(dto).id, UserId(dto.user), checkNotNull(start), end, element) else null
    }

    private fun instant(text: String): Instant? = runCatching { Instant.parse(text) }.getOrNull()

    private fun validId(id: String): Boolean = id.isNotBlank() && id.length <= MAX_ID

    @Serializable
    private data class Element(
        val id: String,
        val user: String,
        val start: String,
        val end: String? = null,
    )

    private const val MAX_ID = 64
}
