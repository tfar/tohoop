package io.github.tfar.tohoop.core.data

import io.github.tfar.tohoop.core.sync.RemoteResult
import io.github.tfar.tohoop.core.sync.RepositoryLayout
import io.github.tfar.tohoop.core.sync.RepositoryMarker
import io.github.tfar.tohoop.core.webdav.NextcloudAccount
import io.github.tfar.tohoop.core.webdav.WebDavClient
import io.ktor.client.HttpClient
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.appendPathSegments
import kotlinx.serialization.json.Json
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
    private val json = Json

    /** Names of the folders in [path] (relative to the files root), sorted. */
    public suspend fun listFolders(
        account: NextcloudAccount,
        path: String,
    ): RemoteResult<List<String>> =
        when (val result = filesClient(account).list(path)) {
            is RemoteResult.Ok ->
                RemoteResult.Ok(
                    result.value
                        .filter {
                            it.isDirectory
                        }.map { it.name }
                        .sortedBy { it.lowercase() },
                )
            else -> result.mapFailure()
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
    ): RemoteResult<RepositoryMarker> {
        val client = repositoryClient(account, path)
        val marker = RepositoryMarker("${RepositoryMarker.CURRENT_MAJOR_VERSION}.0", Uuid.random().toString())
        val bytes = json.encodeToString(RepositoryMarker.serializer(), marker).encodeToByteArray()
        return when (val created = client.createNew(RepositoryLayout.MARKER, bytes)) {
            is RemoteResult.Ok ->
                when (val folder = client.createFolder(RepositoryLayout.OPS)) {
                    is RemoteResult.Ok -> RemoteResult.Ok(marker)
                    else -> folder.mapFailure()
                }
            else -> created.mapFailure()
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
