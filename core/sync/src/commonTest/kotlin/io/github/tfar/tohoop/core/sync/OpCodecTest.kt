package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.CompletionId
import io.github.tfar.tohoop.core.model.TaskId
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Instant

class OpCodecTest {
    private companion object {
        const val H3 = "0000000000000003-0000-dev_a"
    }

    private val author = user("usr_1")
    private val allKinds =
        listOf(
            Op.SetFields(
                hlc(1),
                author,
                listRef("l1"),
                mapOf(Fields.NAME to JsonPrimitive("Küche 🍳"), Fields.SHOW_FLAT to JsonPrimitive(true)),
            ),
            Op.Delete(hlc(2), author, listRef("l1")),
            Op.AddToSet(hlc(3), author, taskRef("t1"), Fields.TAGS, "tag1"),
            Op.RemoveFromSet(hlc(4), author, taskRef("t1"), Fields.TAGS, "tag1", setOf(hlc(3), hlc(2, node = "dev_b"))),
            Op.Complete(hlc(5), author, TaskId("t1"), Instant.parse("2026-11-28T09:30:00Z")),
            Op.Revoke(hlc(6), author, CompletionId(hlc(5).encode())),
        )

    @Test
    fun allOperationKindsRoundTrip() {
        val decoded = OpCodec.decode(OpCodec.encode(allKinds))
        assertEquals(SegmentDecodeResult.Valid(allKinds), decoded)
    }

    @Test
    fun formatIsStable() {
        // The file format is a contract between app versions (ADR-0002). Change it only with a new format version.
        val line = OpCodec.encode(listOf(allKinds[2])).decodeToString()
        assertEquals(
            """{"hlc":"$H3","op":"add","user":"usr_1","type":"task","id":"t1","field":"tags","element":"tag1"}""" +
                "\n",
            line,
        )
    }

    @Test
    fun unknownKeysAreIgnored() {
        val line =
            """{"hlc":"$H3","op":"delete","user":"u","type":"list","id":"l1","futureKey":42}""" +
                "\n"
        assertIs<SegmentDecodeResult.Valid>(OpCodec.decode(line.encodeToByteArray()))
    }

    @Test
    fun unknownOperationIsUnsupported() {
        val line = """{"hlc":"$H3","op":"teleport","user":"u"}""" + "\n"
        assertEquals(SegmentDecodeResult.Unsupported(1, "teleport"), OpCodec.decode(line.encodeToByteArray()))
    }

    @Test
    fun unknownEntityTypeIsUnsupported() {
        val line = """{"hlc":"$H3","op":"delete","user":"u","type":"recipe","id":"r1"}""" + "\n"
        assertEquals(SegmentDecodeResult.Unsupported(1, "recipe"), OpCodec.decode(line.encodeToByteArray()))
    }

    @Test
    fun malformedInputIsInvalid() {
        val good = OpCodec.encode(allKinds.take(1)).decodeToString()
        val cases =
            listOf(
                good.removeSuffix("\n"), // partial upload without final newline
                good + "{not json}\n",
                good + """{"hlc":"bad","op":"delete","user":"u","type":"list","id":"l1"}""" + "\n",
                good + """{"hlc":"$H3","op":"delete","user":"u","type":"list"}""" + "\n",
                good +
                    """{"hlc":"$H3","op":"set","user":"u","type":"list","id":"l","fields":{}}""" +
                    "\n",
                good +
                    """{"hlc":"$H3","op":"set","user":"u","type":"list","id":"l","fields":{"deleted":false}}""" +
                    "\n",
                good +
                    """{"hlc":"$H3","op":"complete","user":"u","task":"t","at":"yesterday"}""" +
                    "\n",
            )
        cases.forEach { assertIs<SegmentDecodeResult.Invalid>(OpCodec.decode(it.encodeToByteArray()), "case: $it") }
    }

    @Test
    fun invalidUtf8IsInvalid() {
        assertIs<SegmentDecodeResult.Invalid>(OpCodec.decode(byteArrayOf(0xC3.toByte(), 0x28, '\n'.code.toByte())))
    }

    @Test
    fun emptySegmentIsValid() {
        assertEquals(SegmentDecodeResult.Valid(emptyList()), OpCodec.decode(ByteArray(0)))
    }
}
