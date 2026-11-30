package io.github.tfar.tohoop.core.sync

import io.github.tfar.tohoop.core.model.ColorToken
import io.github.tfar.tohoop.core.model.FolderLook
import io.github.tfar.tohoop.core.model.FolderPattern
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
    /** Color key of the folder's mark in the merged overview (ADR-0032). Optional. */
    val color: String? = null,
    /** Pattern of the folder's mark (ADR-0032), see [FolderPattern]. Optional. */
    val pattern: String? = null,
) {
    /** The shared look, or null if it is missing or from a newer app. */
    public val look: FolderLook?
        get() {
            val shape = FolderPattern.fromWire(pattern)
            return if (color.isNullOrBlank() || shape == null) null else FolderLook(ColorToken(color), shape)
        }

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
