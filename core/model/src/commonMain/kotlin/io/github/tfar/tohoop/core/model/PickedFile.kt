package io.github.tfar.tohoop.core.model

/** A file the user picked or took, before it becomes an attachment. */
public class PickedFile(
    public val name: String,
    public val mimeType: String,
    /** The size if the platform knows it before reading, to refuse large files early. */
    public val size: Long?,
    public val read: suspend () -> ByteArray,
)
