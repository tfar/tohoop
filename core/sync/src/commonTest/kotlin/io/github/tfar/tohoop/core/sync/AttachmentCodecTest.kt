package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.Attachment
import io.github.tfar.tohoop.core.model.AttachmentId
import io.github.tfar.tohoop.core.model.TaskId
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

/** ADR-0029: attachment references are small JSON elements of the task set `attachments`. */
class AttachmentCodecTest {
    private val photo =
        Attachment(AttachmentId("mgx0abc-r4nd0m"), "tap.jpg", "image/jpeg", 412_000, hasThumbnail = true)

    @Test
    fun roundTripsAndReadsTheCreationTime() {
        assertEquals(photo, AttachmentCodec.decode(AttachmentCodec.encode(photo)))
        val id = AttachmentId.create(Instant.parse("2026-11-30T12:00:00Z"), "a-b_c")
        assertEquals(Instant.parse("2026-11-30T12:00:00Z"), id.createdAt)
        assertEquals(true, id.isValid)
    }

    @Test
    fun ignoresMalformedAndUnsafeElements() {
        assertNull(AttachmentCodec.decode("not json"))
        assertNull(
            AttachmentCodec.decode("""{"id":"../../etc","name":"x","type":"t","size":1}"""),
            "the id becomes a file name",
        )
        assertNull(AttachmentCodec.decode("""{"id":"ok-1","name":"x","type":"t","size":-5}"""))
    }

    @Test
    fun aTaskShowsItsAttachmentsAndSkipsBadOnes() {
        val task = taskRef("t")
        val state =
            CrdtState().apply {
                apply(Op.SetFields(hlc(1), user("u"), task, mapOf(Fields.LIST_ID to JsonPrimitive("l"))))
                apply(Op.SetFields(hlc(1), user("u"), listRef("l"), mapOf(Fields.NAME to JsonPrimitive("Home"))))
                apply(Op.AddToSet(hlc(2), user("u"), task, Fields.ATTACHMENTS, AttachmentCodec.encode(photo)))
                apply(Op.AddToSet(hlc(3), user("u"), task, Fields.ATTACHMENTS, "garbage"))
            }
        assertEquals(
            listOf(photo),
            state
                .materialize()
                .tasks
                .getValue(TaskId("t"))
                .attachments,
        )
    }
}
