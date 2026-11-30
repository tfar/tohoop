package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.model.FolderLook
import io.github.tfar.tohoop.core.sync.RemoteResult
import io.github.tfar.tohoop.core.sync.RepositoryLayout
import io.github.tfar.tohoop.core.sync.RepositoryMarker
import io.github.tfar.tohoop.core.sync.TaggedContent
import io.github.tfar.tohoop.core.webdav.NextcloudAccount
import io.github.tfar.tohoop.core.webdav.WebDavClient
import io.ktor.client.HttpClient
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.appendPathSegments
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlin.uuid.Uuid

/** What a folder holds, as seen by the onboarding. */
public sealed interface FolderState {
    /** No `tohoop.json`. A new repository can be created here. */
    public data object NotARepository : FolderState

    public data class Repository(
        val marker: RepositoryMarker,
    ) : FolderState

    /** The repository uses a newer format than this app version (ADR-0002). */
    public data class NewerFormat(
        val formatVersion: String,
    ) : FolderState

    public data class Unavailable(
        val message: String,
    ) : FolderState
}

/** Browses folders and creates or joins repositories (ADR-0008). */
public class RepositorySetup(
    private val http: HttpClient,
) {
    private val json = Json { explicitNulls = false }

    /** Names of the folders in [path] (relative to the files root), sorted. */
    public suspend fun listFolders(
        account: NextcloudAccount,
        path: String,
    ): RemoteResult<List<String>> =
        when (val result = filesClient(account).list(path)) {
            is RemoteResult.Ok -> {
                RemoteResult.Ok(
                    result.value
                        .filter {
                            it.isDirectory
                        }.map { it.name }
                        .sortedBy { it.lowercase() },
                )
            }

            else -> {
                result.mapFailure()
            }
        }

    public suspend fun createFolder(
        account: NextcloudAccount,
        path: String,
    ): RemoteResult<Unit> = filesClient(account).createFolder(path)

    public suspend fun inspect(
        account: NextcloudAccount,
        path: String,
    ): FolderState =
        when (val result = repositoryClient(account, path).read(RepositoryLayout.MARKER)) {
            RemoteResult.NotFound -> FolderState.NotARepository
            is RemoteResult.Ok -> markerState(result.value)
            is RemoteResult.Unavailable -> FolderState.Unavailable(result.message)
            RemoteResult.AlreadyExists, RemoteResult.PreconditionFailed -> FolderState.Unavailable("Unexpected result")
        }

    /** Writes `tohoop.json` and the `ops` folder. Never overwrites an existing marker. */
    public suspend fun createRepository(
        account: NextcloudAccount,
        path: String,
        name: String? = null,
    ): RemoteResult<RepositoryMarker> {
        val client = repositoryClient(account, path)
        val marker =
            RepositoryMarker(
                "${RepositoryMarker.CURRENT_MAJOR_VERSION}.0",
                Uuid.random().toString(),
                name?.trim()?.takeIf { it.isNotEmpty() },
            )
        val bytes = json.encodeToString(RepositoryMarker.serializer(), marker).encodeToByteArray()
        return when (val created = client.createNew(RepositoryLayout.MARKER, bytes)) {
            is RemoteResult.Ok -> {
                when (val folder = client.createFolder(RepositoryLayout.OPS)) {
                    is RemoteResult.Ok -> RemoteResult.Ok(marker)
                    else -> folder.mapFailure()
                }
            }

            else -> {
                created.mapFailure()
            }
        }
    }

    /**
     * Sets the shared name (ADR-0018) and description (ADR-0031) in `tohoop.json`. A blank
     * [description] removes it. Writes with `If-Match`; if another device changed the marker
     * in between, it reads again and retries once. Other keys stay as they are.
     */
    public suspend fun describe(
        account: NextcloudAccount,
        path: String,
        name: String,
        description: String?,
        look: FolderLook? = null,
    ): RemoteResult<Unit> {
        val client = repositoryClient(account, path)
        var result: RemoteResult<Unit> = RemoteResult.PreconditionFailed
        var attempts = 0
        while (result == RemoteResult.PreconditionFailed && attempts < RENAME_ATTEMPTS) {
            attempts++
            result =
                when (val read = client.readTagged(RepositoryLayout.MARKER)) {
                    is RemoteResult.Ok -> writeNaming(client, read.value, Naming(name, description, look))
                    else -> read.mapFailure()
                }
        }
        return result
    }

    private suspend fun writeNaming(
        client: WebDavClient,
        read: TaggedContent,
        naming: Naming,
    ): RemoteResult<Unit> {
        val content = read.content
        val tag = read.tag
        // Keeps unknown keys of newer apps: edit the JSON object, not the data class.
        val current = runCatching { json.parseToJsonElement(content.decodeToString()).jsonObject }.getOrNull()
        return if (current == null || tag == null) {
            RemoteResult.Unavailable("Malformed tohoop.json")
        } else {
            val updated = JsonObject(naming.applyTo(current))
            client.replace(RepositoryLayout.MARKER, updated.toString().encodeToByteArray(), ifMatch = tag)
        }
    }

    internal fun repositoryClient(
        account: NextcloudAccount,
        path: String,
    ): WebDavClient = WebDavClient(http, folderUrl(account.filesRoot, path), account.credentials)

    private fun filesClient(account: NextcloudAccount) = WebDavClient(http, account.filesRoot, account.credentials)

    private fun markerState(bytes: ByteArray): FolderState {
        val marker = RepositoryMarker.parse(bytes).getOrNull()
        val major = marker?.majorVersion
        return when {
            marker == null || major == null -> FolderState.Unavailable("Malformed tohoop.json")
            major > RepositoryMarker.CURRENT_MAJOR_VERSION -> FolderState.NewerFormat(marker.formatVersion)
            else -> FolderState.Repository(marker)
        }
    }

    internal companion object {
        const val RENAME_ATTEMPTS = 2

        fun folderUrl(
            filesRoot: Url,
            path: String,
        ): Url =
            URLBuilder(filesRoot)
                .apply {
                    path
                        .split(
                            '/',
                        ).filter { it.isNotEmpty() }
                        .takeIf { it.isNotEmpty() }
                        ?.let { appendPathSegments(it) }
                }.build()
    }
}

/** Converts a failed result to another value type. */
internal fun <T> RemoteResult<*>.mapFailure(): RemoteResult<T> =
    when (this) {
        RemoteResult.NotFound -> RemoteResult.NotFound
        RemoteResult.AlreadyExists -> RemoteResult.AlreadyExists
        RemoteResult.PreconditionFailed -> RemoteResult.PreconditionFailed
        is RemoteResult.Unavailable -> this
        is RemoteResult.Ok -> error("mapFailure() called on a success result")
    }

/** Name, description and look to write into `tohoop.json` (ADR-0018, ADR-0031, ADR-0032). */
private class Naming(
    val name: String,
    val description: String?,
    val look: FolderLook?,
) {
    /** [marker] with the new values. Other keys stay; a blank description is removed; no look keeps the old one. */
    fun applyTo(marker: Map<String, JsonElement>): Map<String, JsonElement> {
        val result = marker.toMutableMap()
        result["name"] = JsonPrimitive(name.trim())
        val text = description?.trim()?.takeIf { it.isNotEmpty() }
        if (text == null) result.remove("description") else result["description"] = JsonPrimitive(text)
        look?.let {
            result["color"] = JsonPrimitive(it.color.key)
            result["pattern"] = JsonPrimitive(it.pattern.wire)
        }
        return result
    }
}
