package io.github.tfar.tohoop.core.data

import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

/** Platform parts of the updater (ADR-0014). Android and desktop implement them with Tink and the JDK. */
public interface UpdateCrypto {
    /** True if [signature] is a valid Ed25519 signature of [data] by [publicKey]. */
    public fun verifyEd25519(
        publicKey: ByteArray,
        data: ByteArray,
        signature: ByteArray,
    ): Boolean

    /** A new SHA-256 calculation. */
    public fun sha256(): Sha256
}

/** An incremental SHA-256 calculation. */
public interface Sha256 {
    public fun update(
        bytes: ByteArray,
        length: Int,
    )

    /** The hash as 64 lowercase hex digits. */
    public fun hex(): String
}

/** What this app installs. */
public data class UpdateTarget(
    val current: AppVersion,
    /** File name suffix of the installer, for example ".apk". Null: no self-update here. */
    val assetSuffix: String?,
)

/** Where downloads go. The app owns the folder. Tests keep files in memory. */
public interface DownloadFolder {
    /** Starts a new file [name], replacing an old one. */
    public fun create(name: String): DownloadSink

    /** Renames [from] to [to] and returns the full path of [to]. */
    public fun rename(
        from: String,
        to: String,
    ): String

    public fun delete(name: String)
}

public interface DownloadSink : AutoCloseable {
    public fun write(
        bytes: ByteArray,
        length: Int,
    )
}

/** A [DownloadFolder] on the file system. */
public class SystemDownloadFolder(
    private val dir: String,
) : DownloadFolder {
    override fun create(name: String): DownloadSink {
        SystemFileSystem.createDirectories(Path(dir))
        val sink = SystemFileSystem.sink(Path(dir, name)).buffered()
        return object : DownloadSink {
            override fun write(
                bytes: ByteArray,
                length: Int,
            ) = sink.write(bytes, 0, length)

            override fun close() = sink.close()
        }
    }

    override fun rename(
        from: String,
        to: String,
    ): String {
        SystemFileSystem.atomicMove(Path(dir, from), Path(dir, to))
        return Path(dir, to).toString()
    }

    override fun delete(name: String) {
        SystemFileSystem.delete(Path(dir, name), mustExist = false)
    }
}

/** A newer release whose checksum list has a valid signature. */
public data class AvailableUpdate(
    val version: AppVersion,
    val assetName: String,
    val assetUrl: String,
    val size: Long,
    /** Expected SHA-256 of the asset, from the signed `SHA256SUMS`. */
    val sha256: String,
)

public sealed interface UpdateCheck {
    public data object Disabled : UpdateCheck

    /** The last check was less than a day ago. */
    public data object NotDue : UpdateCheck

    public data object UpToDate : UpdateCheck

    /** This platform has no installer in the release, for example Linux. */
    public data object NotSupported : UpdateCheck

    public data class Available(
        val update: AvailableUpdate,
    ) : UpdateCheck

    /** The release files failed the signature or hash check. Never install them. */
    public data object Untrusted : UpdateCheck

    public data class Failed(
        val message: String,
    ) : UpdateCheck
}

public sealed interface UpdateDownload {
    /** The file at [path] has the signed hash. */
    public data class Verified(
        val path: String,
    ) : UpdateDownload

    /** The hash does not match. The file was deleted. */
    public data object Untrusted : UpdateDownload

    public data class Failed(
        val message: String,
    ) : UpdateDownload
}

/** Installs a verified file: Android starts the package installer, desktop opens the installer and quits. */
public fun interface UpdateInstaller {
    public suspend fun install(path: String)
}

/** The public key that signs `SHA256SUMS` (ADR-0014). The private key is a CI secret. */
public object UpdateKeys {
    public const val ED25519_PUBLIC_KEY_BASE64: String = "TOI/5cqqJ0/iZvhv8KAwWVrWs0515MuKE9zvIzHV+G4="
}
