package io.github.tfar.tohoop.core.data

import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.io.IOException
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlin.io.encoding.Base64
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes

/**
 * Looks for a newer release in the public releases repository and downloads it (ADR-0014).
 * Requests go only to GitHub and carry no personal data. Every file is checked against
 * `SHA256SUMS`, and that file must carry a valid Ed25519 signature.
 */
public class UpdateChecker(
    private val http: HttpClient,
    private val crypto: UpdateCrypto,
    private val settings: DeviceSettings,
    private val clock: Clock,
    private val target: UpdateTarget,
    private val folder: DownloadFolder,
    private val publicKey: ByteArray = Base64.decode(UpdateKeys.ED25519_PUBLIC_KEY_BASE64),
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val availableState = MutableStateFlow<AvailableUpdate?>(null)

    /** The newest verified update found by any check, or null. The header shows a dot for it. */
    public val available: StateFlow<AvailableUpdate?> = availableState.asStateFlow()

    /** The version of this app. */
    public val currentVersion: AppVersion get() = target.current

    /** Checks for an update. Without [force], it respects the setting and checks at most once a day. */
    public suspend fun check(force: Boolean = false): UpdateCheck {
        val last = settings.lastUpdateCheck.first()
        return when {
            !force && !settings.checkForUpdates.first() -> {
                UpdateCheck.Disabled
            }

            !force && last != null && clock.now() - last < CHECK_INTERVAL -> {
                UpdateCheck.NotDue
            }

            target.assetSuffix == null -> {
                UpdateCheck.NotSupported
            }

            else -> {
                latest().also { result ->
                    if (result !is UpdateCheck.Failed) settings.setLastUpdateCheck(clock.now())
                    if (result is UpdateCheck.Available) availableState.value = result.update
                    if (result == UpdateCheck.UpToDate) availableState.value = null
                }
            }
        }
    }

    private suspend fun latest(): UpdateCheck =
        safely {
            val response = http.get(LATEST_URL) { githubHeaders() }
            if (response.status != HttpStatusCode.OK) return@safely UpdateCheck.Failed("HTTP ${response.status.value}")
            val release =
                json.decodeFromString(
                    ReleaseDto.serializer(),
                    response.limitedBytes(MAX_RELEASE_BYTES).decodeToString(),
                )
            val version = AppVersion.parse(release.tagName)
            when {
                version == null -> UpdateCheck.Failed("Unknown release tag")
                version <= target.current -> UpdateCheck.UpToDate
                else -> verifiedRelease(version, release.assets)
            }
        }

    private suspend fun verifiedRelease(
        version: AppVersion,
        assets: List<AssetDto>,
    ): UpdateCheck {
        val suffix = checkNotNull(target.assetSuffix)
        val asset = assets.firstOrNull { it.name.endsWith(suffix) && trusted(it.url) }
        val sums = assets.firstOrNull { it.name == SUMS && trusted(it.url) }
        val signature = assets.firstOrNull { it.name == SIGNATURE && trusted(it.url) }
        return when {
            asset == null -> {
                UpdateCheck.NotSupported
            }

            sums == null || signature == null -> {
                UpdateCheck.Untrusted
            }

            else -> {
                signedHash(sums.url, signature.url, asset.name)?.let { hash ->
                    UpdateCheck.Available(AvailableUpdate(version, asset.name, asset.url, asset.size, hash))
                } ?: UpdateCheck.Untrusted
            }
        }
    }

    /** The hash of [assetName] from `SHA256SUMS`, or null if its signature is not valid. */
    private suspend fun signedHash(
        sumsUrl: String,
        signatureUrl: String,
        assetName: String,
    ): String? {
        val sums = smallFile(sumsUrl)
        val valid = crypto.verifyEd25519(publicKey, sums, smallFile(signatureUrl))
        return if (valid) Checksums.parse(sums.decodeToString())[assetName] else null
    }

    /** Downloads [update] into the download folder and checks its hash. */
    public suspend fun download(
        update: AvailableUpdate,
        onProgress: (Float) -> Unit = {},
    ): UpdateDownload =
        downloading {
            require(trusted(update.assetUrl) && update.size in 1..MAX_ASSET_BYTES) { "Unexpected asset" }
            val part = update.assetName + ".part"
            val hash = crypto.sha256()
            http
                .prepareGet(
                    update.assetUrl,
                ) { timeout { requestTimeoutMillis = DOWNLOAD_TIMEOUT.inWholeMilliseconds } }
                .execute { response ->
                    check(response.status == HttpStatusCode.OK) { "HTTP ${response.status.value}" }
                    copy(response, part, hash, update.size, onProgress)
                }
            if (hash.hex() == update.sha256.lowercase()) {
                UpdateDownload.Verified(folder.rename(part, update.assetName))
            } else {
                folder.delete(part)
                UpdateDownload.Untrusted
            }
        }

    private suspend fun copy(
        response: HttpResponse,
        file: String,
        hash: Sha256,
        expectedSize: Long,
        onProgress: (Float) -> Unit,
    ) {
        val channel = response.bodyAsChannel()
        val buffer = ByteArray(BUFFER_BYTES)
        var written = 0L
        folder.create(file).use { sink ->
            while (!channel.isClosedForRead) {
                val read = channel.readAvailable(buffer)
                if (read > 0) {
                    written += read
                    check(written <= expectedSize) { "File larger than announced" }
                    sink.write(buffer, read)
                    hash.update(buffer, read)
                    onProgress(written.toFloat() / expectedSize)
                }
            }
        }
    }

    private suspend fun smallFile(url: String): ByteArray {
        val response = http.get(url) { githubHeaders() }
        check(response.status == HttpStatusCode.OK) { "HTTP ${response.status.value}" }
        // Raw bytes: the signature is binary.
        return response.limitedBytes(MAX_SMALL_FILE_BYTES)
    }

    private inline fun safely(block: () -> UpdateCheck): UpdateCheck =
        try {
            block()
        } catch (expected: IOException) {
            UpdateCheck.Failed("Network error: ${expected::class.simpleName}")
        } catch (expected: SerializationException) {
            UpdateCheck.Failed("Malformed release data")
        } catch (expected: IllegalStateException) {
            UpdateCheck.Failed(expected.message.orEmpty())
        }

    private inline fun downloading(block: () -> UpdateDownload): UpdateDownload =
        try {
            block()
        } catch (expected: IOException) {
            UpdateDownload.Failed("Network error: ${expected::class.simpleName}")
        } catch (expected: IllegalStateException) {
            UpdateDownload.Failed(expected.message.orEmpty())
        } catch (expected: IllegalArgumentException) {
            UpdateDownload.Failed(expected.message.orEmpty())
        }

    @Serializable
    private data class ReleaseDto(
        @kotlinx.serialization.SerialName("tag_name") val tagName: String,
        val assets: List<AssetDto> = emptyList(),
    )

    @Serializable
    private data class AssetDto(
        val name: String,
        @kotlinx.serialization.SerialName("browser_download_url") val url: String,
        val size: Long = 0,
    )

    public companion object {
        public const val REPOSITORY: String = "tfar/tohoop-releases"
        private const val LATEST_URL = "https://api.github.com/repos/$REPOSITORY/releases/latest"
        public const val SUMS: String = "SHA256SUMS"
        public const val SIGNATURE: String = "SHA256SUMS.sig"
        private val CHECK_INTERVAL = 1.days
        private val DOWNLOAD_TIMEOUT = 30.minutes
        private const val MAX_RELEASE_BYTES = 1024 * 1024
        private const val MAX_SMALL_FILE_BYTES = 64 * 1024
        private const val MAX_ASSET_BYTES = 512L * 1024 * 1024
        private const val BUFFER_BYTES = 64 * 1024
    }
}

/** Parses `SHA256SUMS`: lines of `<64 hex digits>  <file name>`. */
internal object Checksums {
    private val line = Regex("([0-9a-fA-F]{64}) [ *]([^/\\\\]+)")

    fun parse(text: String): Map<String, String> =
        text
            .lineSequence()
            .mapNotNull { line.matchEntire(it.trim())?.destructured }
            .associate { (hash, name) -> name to hash.lowercase() }
}

private suspend fun HttpResponse.limitedBytes(limit: Int): ByteArray {
    val bytes = ByteArray(limit + 1)
    var size = 0
    val channel = bodyAsChannel()
    while (!channel.isClosedForRead && size <= limit) {
        val read = channel.readAvailable(bytes, size, bytes.size - size)
        if (read > 0) size += read
    }
    check(size <= limit) { "Response too large" }
    return bytes.copyOf(size)
}

private fun io.ktor.client.request.HttpRequestBuilder.githubHeaders() {
    header(HttpHeaders.Accept, "application/vnd.github+json")
    // A generic name: no device or user data (AGENTS.md §11.4).
    header(HttpHeaders.UserAgent, "Tohoop-Updater")
}

/** Only HTTPS links into the public releases repository (ADR-0014). */
private fun trusted(url: String): Boolean {
    val parsed = runCatching { Url(url) }.getOrNull() ?: return false
    return parsed.protocol.name == "https" &&
        parsed.host == "github.com" &&
        parsed.encodedPath.startsWith("/${UpdateChecker.REPOSITORY}/releases/download/")
}
