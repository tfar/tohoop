package io.github.tfar.tohoop.core.model

import kotlin.jvm.JvmInline
import kotlin.time.Instant

/** Id of an attachment: the creation time in base-36 milliseconds, a dash, a random part (ADR-0029). */
@JvmInline
public value class AttachmentId(
    public val value: String,
) {
    /** When the attachment was made, or null for a malformed id. */
    public val createdAt: Instant?
        get() = value.substringBefore('-').toLongOrNull(BASE)?.let(Instant::fromEpochMilliseconds)

    /** Only letters, digits and dashes: safe as a file name. */
    public val isValid: Boolean get() =
        value.isNotEmpty() && value.length <= MAX_LENGTH &&
            value.all { it.isLetterOrDigit() || it == '-' }

    public companion object {
        internal const val BASE = 36
        private const val MAX_LENGTH = 64

        /** A new id for [now] with the random part [random] (letters and digits are kept). */
        public fun create(
            now: Instant,
            random: String,
        ): AttachmentId =
            AttachmentId(
                now.toEpochMilliseconds().toString(BASE) + "-" +
                    random
                        .filter {
                            it.isLetterOrDigit()
                        }.take(RANDOM_LENGTH),
            )

        private const val RANDOM_LENGTH = 24
    }
}

/** A file attached to a task (ADR-0029). [size] is in bytes. */
public data class Attachment(
    val id: AttachmentId,
    val name: String,
    val mimeType: String,
    val size: Long,
    /** A small JPEG preview exists next to the file. */
    val hasThumbnail: Boolean,
) {
    val isImage: Boolean get() = mimeType.startsWith("image/")

    public companion object {
        /**
         * Largest file after scaling: 25 MB (ADR-0029), base 1000 as the app shows sizes
         * (ADR-0034), so the limit and the shown size agree.
         */
        public const val MAX_SIZE: Long = 25_000_000L
    }
}
