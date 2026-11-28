package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.CompletionId
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.core.model.UserId
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.time.Instant

/** Result of decoding one segment. A segment is applied only if it is [Valid] as a whole. */
public sealed interface SegmentDecodeResult {
    public data class Valid(
        val ops: List<Op>,
    ) : SegmentDecodeResult

    /** A line is malformed. The file may be incomplete or damaged. [line] counts from 1. */
    public data class Invalid(
        val line: Int,
        val reason: String,
    ) : SegmentDecodeResult

    /** A line uses an operation or entity type that this app version does not know. */
    public data class Unsupported(
        val line: Int,
        val name: String,
    ) : SegmentDecodeResult
}

/** Encodes and decodes segments: UTF-8 JSON Lines, one operation per line (ADR-0002). */
public object OpCodec {
    private val json =
        Json {
            // Newer app versions may add optional keys. Ignore them instead of failing.
            ignoreUnknownKeys = true
            explicitNulls = false
        }

    public fun encode(ops: List<Op>): ByteArray =
        buildString {
            for (op in ops) append(json.encodeToString(OpDto.serializer(), op.toDto())).append('\n')
        }.encodeToByteArray()

    public fun decode(bytes: ByteArray): SegmentDecodeResult {
        val text =
            try {
                bytes.decodeToString(throwOnInvalidSequence = true)
            } catch (e: CharacterCodingException) {
                return SegmentDecodeResult.Invalid(line = 0, reason = "Not UTF-8: ${e.message}")
            }
        return when {
            text.isEmpty() -> SegmentDecodeResult.Valid(emptyList())

            // A complete segment ends with a newline. A missing one means a partial upload.
            !text.endsWith('\n') -> SegmentDecodeResult.Invalid(text.count { it == '\n' } + 1, "Missing final newline")

            else -> decodeLines(text.removeSuffix("\n").split('\n'))
        }
    }

    private fun decodeLines(lines: List<String>): SegmentDecodeResult {
        val results = lines.map(::decodeLine)
        val firstProblem = results.withIndex().firstOrNull { it.value !is LineResult.Ok }
        return when (val problem = firstProblem?.value) {
            null -> SegmentDecodeResult.Valid(results.filterIsInstance<LineResult.Ok>().map { it.op })
            is LineResult.Bad -> SegmentDecodeResult.Invalid(firstProblem.index + 1, problem.reason)
            is LineResult.Unknown -> SegmentDecodeResult.Unsupported(firstProblem.index + 1, problem.name)
            is LineResult.Ok -> error("Unreachable: an Ok line is not a problem")
        }
    }

    private sealed interface LineResult {
        data class Ok(
            val op: Op,
        ) : LineResult

        data class Bad(
            val reason: String,
        ) : LineResult

        data class Unknown(
            val name: String,
        ) : LineResult
    }

    private fun decodeLine(line: String): LineResult =
        try {
            json.decodeFromString(OpDto.serializer(), line).toOp()
        } catch (e: IllegalArgumentException) {
            // includes SerializationException
            LineResult.Bad(e.message ?: "Invalid operation")
        }

    private fun DtoReader.entity(): EntityRef {
        val typeName = required(dto.type, "type")
        val type = EntityType.fromWireName(typeName) ?: throw UnknownName(typeName)
        return EntityRef(type, required(dto.id, "id"))
    }

    private fun OpDto.toOp(): LineResult =
        try {
            val reader = DtoReader(this)
            val hlc = requireNotNull(Hlc.parse(hlc)) { "Invalid hlc '$hlc'" }
            val author = UserId(reader.required(user, "user"))
            val parsed =
                when (op) {
                    OP_SET -> Op.SetFields(hlc, author, reader.entity(), reader.fields())

                    OP_DELETE -> Op.Delete(hlc, author, reader.entity())

                    OP_ADD ->
                        Op.AddToSet(
                            hlc,
                            author,
                            reader.entity(),
                            reader.required(field, "field"),
                            reader.required(element, "element"),
                        )

                    OP_REMOVE ->
                        Op.RemoveFromSet(
                            hlc,
                            author,
                            reader.entity(),
                            reader.required(field, "field"),
                            reader.required(element, "element"),
                            reader.observed(),
                        )

                    OP_COMPLETE ->
                        Op.Complete(
                            hlc,
                            author,
                            TaskId(reader.required(task, "task")),
                            parseInstant(reader.required(at, "at")),
                        )

                    OP_REVOKE -> Op.Revoke(hlc, author, CompletionId(reader.required(completion, "completion")))

                    else -> throw UnknownName(op)
                }
            LineResult.Ok(parsed)
        } catch (e: UnknownName) {
            LineResult.Unknown(e.name)
        }

    private fun DtoReader.fields(): JsonObject =
        required(dto.fields, "fields").also {
            require(it.isNotEmpty() && Fields.DELETED !in it) { "Invalid fields" }
        }

    private fun DtoReader.observed(): Set<Hlc> =
        required(dto.observed, "observed")
            .map { requireNotNull(Hlc.parse(it)) { "Invalid observed hlc '$it'" } }
            .toSet()

    private fun parseInstant(text: String): Instant =
        try {
            Instant.parse(text)
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("Invalid time '$text'", e)
        }

    private fun Op.toDto(): OpDto =
        when (this) {
            is Op.SetFields ->
                OpDto(
                    hlc.encode(),
                    OP_SET,
                    author.value,
                    entity.type.wireName,
                    entity.id,
                    fields = JsonObject(fields),
                )
            is Op.Delete -> OpDto(hlc.encode(), OP_DELETE, author.value, entity.type.wireName, entity.id)
            is Op.AddToSet ->
                OpDto(
                    hlc.encode(),
                    OP_ADD,
                    author.value,
                    entity.type.wireName,
                    entity.id,
                    field = field,
                    element = element,
                )
            is Op.RemoveFromSet ->
                OpDto(
                    hlc.encode(),
                    OP_REMOVE,
                    author.value,
                    entity.type.wireName,
                    entity.id,
                    field = field,
                    element = element,
                    observed = observed.sorted().map { it.encode() },
                )
            is Op.Complete -> OpDto(hlc.encode(), OP_COMPLETE, author.value, task = task.value, at = at.toString())
            is Op.Revoke -> OpDto(hlc.encode(), OP_REVOKE, author.value, completion = completion.value)
        }

    private class DtoReader(
        val dto: OpDto,
    ) {
        fun <T : Any> required(
            value: T?,
            name: String,
        ): T = requireNotNull(value) { "Missing '$name'" }
    }

    private class UnknownName(
        val name: String,
    ) : IllegalArgumentException("Unknown name '$name'")

    private const val OP_SET = "set"
    private const val OP_DELETE = "delete"
    private const val OP_ADD = "add"
    private const val OP_REMOVE = "remove"
    private const val OP_COMPLETE = "complete"
    private const val OP_REVOKE = "revoke"
}

/** Wire form of one operation. Key names are part of the file format. */
@Serializable
private data class OpDto(
    val hlc: String,
    val op: String,
    val user: String? = null,
    val type: String? = null,
    val id: String? = null,
    val fields: JsonObject? = null,
    val field: String? = null,
    val element: String? = null,
    val observed: List<String>? = null,
    val task: String? = null,
    val at: String? = null,
    val completion: String? = null,
)
