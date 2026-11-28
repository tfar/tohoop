package io.github.tfar.tohoop.core.model

import kotlin.jvm.JvmInline

/** Identifies a person. Stable across all of the person's devices. */
@JvmInline
public value class UserId(
    public val value: String,
)

/**
 * Identifies one app installation. It is also the name of the device's folder in the
 * shared repository (ADR-0002), so it may contain only `A-Z`, `a-z`, `0-9`, `_` and `-`.
 */
@JvmInline
public value class DeviceId(
    public val value: String,
) {
    public val isValid: Boolean get() = value.isNotEmpty() && value.length <= MAX_LENGTH && value.all(::isAllowed)

    private companion object {
        const val MAX_LENGTH = 64

        fun isAllowed(c: Char): Boolean = c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '_' || c == '-'
    }
}

@JvmInline
public value class ListId(
    public val value: String,
)

@JvmInline
public value class TaskId(
    public val value: String,
)

@JvmInline
public value class TagId(
    public val value: String,
)

/** Identifies one completion fact. It is the HLC of the operation that recorded it. */
@JvmInline
public value class CompletionId(
    public val value: String,
)

/**
 * A palette key such as `teal`. The theme maps it to light, dark and dynamic colors
 * (AGENTS.md §8.2). Unknown keys from newer app versions are kept as they are.
 */
@JvmInline
public value class ColorToken(
    public val key: String,
)
