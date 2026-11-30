package io.github.tfar.tohoop.core.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Content of `tohoop.json`, the repository marker (ADR-0002, ADR-0008). */
@Serializable
public data class RepositoryMarker(
    val formatVersion: String,
    val repoId: String,
    /** Shared name of the folder, for example "Family Müller" (ADR-0018). Optional: 0.2.0 ignores it. */
    val name: String? = null,
    /** Shared description of the folder (ADR-0031). Optional: older apps ignore it. */
    val description: String? = null,
) {
    /** Major part of [formatVersion], or null if it is malformed. */
    public val majorVersion: Int? get() = formatVersion.substringBefore('.').toIntOrNull()

    public companion object {
        /** The format this app version writes. */
        public const val CURRENT_MAJOR_VERSION: Int = 1

        private val json = Json { ignoreUnknownKeys = true }

        /** Parses `tohoop.json`. A failure keeps the cause for diagnostics. */
        public fun parse(bytes: ByteArray): Result<RepositoryMarker> =
            try {
                Result.success(json.decodeFromString(serializer(), bytes.decodeToString()))
            } catch (e: IllegalArgumentException) {
                // includes SerializationException
                Result.failure(IllegalArgumentException("Malformed repository marker", e))
            }
    }
}
