package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.DeviceId
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/**
 * A snapshot file (ADR-0003): the merged state with the HLC of every field, so that merging it
 * is the same join as applying the operations. Format version 1. Field names are part of the
 * format.
 */
@Serializable
internal data class SnapshotDto(
    val formatVersion: Int,
    /** HLC of the snapshot. It also names the file. */
    val id: String,
    val createdBy: String,
    /** Last included segment per device. */
    val frontier: Map<String, Long>,
    /** Wall time in ms. Operations older than this are ignored; their tombstones are gone. */
    val gcHorizon: Long? = null,
    /** Completions before this ISO instant are folded into [folded], except [kept]. */
    val foldHorizon: String? = null,
    val entities: List<EntityDto> = emptyList(),
    val completions: List<CompletionDto> = emptyList(),
    val revoked: List<String> = emptyList(),
    /** Completion ids older than [foldHorizon] that stay facts: the last one of each task. */
    val kept: List<String> = emptyList(),
    val folded: List<FoldedDto> = emptyList(),
    /** Recent changes per task id, newest first (ADR-0020). Optional: 0.2.0 does not write it. */
    val history: Map<String, List<ChangeDto>> = emptyMap(),
)

/** One entry of the task history: HLC, author and the changed values (ADR-0020). */
@Serializable
internal data class ChangeDto(
    val h: String,
    val a: String,
    val c: Map<String, JsonElement>,
)

@Serializable
internal data class EntityDto(
    val type: String,
    val id: String,
    val firstSeen: String,
    val fields: Map<String, RegisterDto> = emptyMap(),
    val sets: Map<String, SetDto> = emptyMap(),
)

@Serializable
internal data class RegisterDto(
    val v: JsonElement,
    val h: String,
)

@Serializable
internal data class SetDto(
    val adds: Map<String, List<String>> = emptyMap(),
    val removed: List<String> = emptyList(),
)

@Serializable
internal data class CompletionDto(
    val h: String,
    val author: String,
    val task: String,
    val at: String,
)

/** Occurrence credits of one user for one task in one month ("YYYY-MM", UTC). */
@Serializable
internal data class FoldedDto(
    val task: String,
    val user: String,
    val month: String,
    val count: Int,
)

/** `HEAD.json`: points to the current snapshot (ADR-0003 rule 2). */
@Serializable
internal data class HeadDto(
    val formatVersion: Int,
    /** File name below `snapshots/`. */
    val snapshot: String,
    /** HLC of the snapshot. */
    val id: String,
    /** Frontier of the snapshot, so cleanup never needs to read old snapshot files. */
    val frontier: Map<String, Long>,
    /**
     * Earlier snapshots with their frontiers, newest first. Segment cleanup needs the frontier
     * of a snapshot that is at least 30 days old (ADR-0003 rule 4), even after rule 5 deleted
     * that snapshot file.
     */
    val history: List<HeadEntry> = emptyList(),
)

@Serializable
internal data class HeadEntry(
    val id: String,
    val frontier: Map<String, Long>,
)

/** Reads and writes snapshot and head files. Remote data is untrusted: anything odd gives null. */
internal object SnapshotCodec {
    const val FORMAT_VERSION = 1

    /** Limit of a decompressed snapshot. The compressed file stays below the segment limit. */
    const val MAX_BYTES = 32 * 1024 * 1024

    /** Entries in [HeadDto.history]. One compaction per day keeps about two months. */
    const val MAX_HISTORY = 64

    private val json =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

    private val fileName = Regex("[0-9]{16}-[0-9]{4}-[A-Za-z0-9_-]{1,200}\\.json\\.zst")

    fun encode(snapshot: SnapshotDto): ByteArray =
        json.encodeToString(SnapshotDto.serializer(), snapshot).encodeToByteArray()

    fun encodeText(snapshot: SnapshotDto): String = json.encodeToString(SnapshotDto.serializer(), snapshot)

    fun decode(bytes: ByteArray): SnapshotDto? = decodeText(bytes.decodeToString())

    /** Null if the text is not a valid snapshot of a known format version. */
    fun decodeText(text: String): SnapshotDto? {
        val dto = parse { json.decodeFromString(SnapshotDto.serializer(), text) } ?: return null
        return dto.takeIf { it.formatVersion == FORMAT_VERSION && SnapshotValidator.isValid(it) }
    }

    fun encodeHead(head: HeadDto): ByteArray = json.encodeToString(HeadDto.serializer(), head).encodeToByteArray()

    fun decodeHead(bytes: ByteArray): HeadDto? {
        val head = parse { json.decodeFromString(HeadDto.serializer(), bytes.decodeToString()) } ?: return null
        val valid =
            head.formatVersion == FORMAT_VERSION &&
                fileName.matches(head.snapshot) &&
                Hlc.parse(head.id) != null &&
                head.frontier.keys.all { DeviceId(it).isValid } &&
                head.history.size <= MAX_HISTORY &&
                head.history.all { entry ->
                    Hlc.parse(entry.id) != null &&
                        entry.frontier.keys.all { DeviceId(it).isValid }
                }
        return head.takeIf { valid }
    }

    private inline fun <T> parse(block: () -> T): T? =
        try {
            block()
        } catch (expected: SerializationException) {
            null
        } catch (expected: IllegalArgumentException) {
            null
        }
}

/** Checks every id and clock in a snapshot, so that merging it cannot throw. */
private object SnapshotValidator {
    private val month = Regex("[0-9]{4}-(0[1-9]|1[0-2])")

    fun isValid(dto: SnapshotDto): Boolean = isValidHeader(dto) && isValidContent(dto)

    private fun isValidHeader(dto: SnapshotDto): Boolean =
        Hlc.parse(dto.id) != null &&
            DeviceId(dto.createdBy).isValid &&
            dto.frontier.all { (device, seq) -> DeviceId(device).isValid && seq >= 0 } &&
            (dto.gcHorizon ?: 0) >= 0 &&
            (dto.foldHorizon == null || instantOrNull(dto.foldHorizon) != null)

    private fun isValidContent(dto: SnapshotDto): Boolean =
        dto.entities.all(::isValidEntity) &&
            dto.completions.all { Hlc.parse(it.h) != null && instantOrNull(it.at) != null } &&
            (dto.revoked + dto.kept).all { Hlc.parse(it) != null } &&
            dto.folded.all { month.matches(it.month) && it.count > 0 } &&
            dto.history.all(::isValidHistory)

    private fun isValidHistory(entry: Map.Entry<String, List<ChangeDto>>): Boolean =
        entry.key.isNotEmpty() &&
            entry.value.size <= TaskHistory.MAX_PER_TASK &&
            entry.value.all { Hlc.parse(it.h) != null && it.a.isNotEmpty() && it.c.isNotEmpty() }

    private fun isValidEntity(entity: EntityDto): Boolean =
        EntityType.fromWireName(entity.type) != null &&
            Hlc.parse(entity.firstSeen) != null &&
            entity.fields.values.all { Hlc.parse(it.h) != null } &&
            entity.sets.values.all { set ->
                set.removed.all { Hlc.parse(it) != null } &&
                    set.adds.values.all { tags -> tags.all { Hlc.parse(it) != null } }
            }

    private fun instantOrNull(text: String): kotlin.time.Instant? =
        try {
            kotlin.time.Instant.parse(text)
        } catch (expected: IllegalArgumentException) {
            null
        }
}

/** Parses a frontier from a valid snapshot. */
internal fun SnapshotDto.frontierByDevice(): Map<DeviceId, Long> = frontier.mapKeys { DeviceId(it.key) }
