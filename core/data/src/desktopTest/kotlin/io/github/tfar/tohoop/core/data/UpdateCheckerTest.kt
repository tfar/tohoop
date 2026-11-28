package io.github.tfar.tohoop.core.data

import com.google.crypto.tink.subtle.Ed25519Sign
import io.github.tfar.tohoop.core.testing.FakeClock
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours

class UpdateCheckerTest {
    private val keys = Ed25519Sign.KeyPair.newKeyPair()
    private val apk = "new app".encodeToByteArray()
    private val clock = FakeClock()
    private val settings = DeviceSettings.InMemory()
    private val folder = MemoryFolder()
    private val requests = mutableListOf<String>()
    private val base = "https://github.com/tfar/tohoop-releases/releases/download/v1.2.0"

    private var tag = "v1.2.0"
    private var sums = sumsFor(apk)
    private var signature = sign(sums)
    private var servedApk = apk
    private var apkUrl = "$base/Tohoop-1.2.0.apk"

    private fun sumsFor(content: ByteArray) =
        "${sha256(content)}  Tohoop-1.2.0.apk\nffff  ignored\n".encodeToByteArray()

    private fun sign(data: ByteArray) = Ed25519Sign(keys.privateKey).sign(data)

    private fun sha256(content: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(content).joinToString("") {
            "%02x".format(it)
        }

    private fun checker(suffix: String? = ".apk") =
        UpdateChecker(
            HttpClient(
                MockEngine { request ->
                    val url = request.url.toString()
                    requests += url
                    when {
                        url.endsWith("/releases/latest") -> respond(release())
                        url.endsWith("/SHA256SUMS") -> respond(sums)
                        url.endsWith("/SHA256SUMS.sig") -> respond(signature)
                        url == apkUrl -> respond(servedApk)
                        else -> respondError(HttpStatusCode.NotFound)
                    }
                },
            ),
            JvmUpdateCrypto(),
            settings,
            clock,
            UpdateTarget(AppVersion(1, 1, 9), suffix),
            folder,
            keys.publicKey,
        )

    private fun release() =
        """
        {"tag_name":"$tag","assets":[
          {"name":"Tohoop-1.2.0.apk","browser_download_url":"$apkUrl","size":${servedApk.size}},
          {"name":"Tohoop-1.2.0.dmg","browser_download_url":"$base/Tohoop-1.2.0.dmg","size":5},
          {"name":"SHA256SUMS","browser_download_url":"$base/SHA256SUMS","size":10},
          {"name":"SHA256SUMS.sig","browser_download_url":"$base/SHA256SUMS.sig","size":64}
        ]}
        """.trimIndent()

    @Test
    fun aSignedNewerReleaseDownloadsAndVerifies() =
        runTest {
            val checker = checker()
            val check = assertIs<UpdateCheck.Available>(checker.check())
            assertEquals(AppVersion(1, 2, 0), check.update.version)
            assertEquals(check.update, checker.available.value)
            val result = assertIs<UpdateDownload.Verified>(checker.download(check.update))
            assertEquals("Tohoop-1.2.0.apk", result.path)
            assertContentEquals(apk, folder.files.getValue("Tohoop-1.2.0.apk"))
            assertTrue(
                requests.all {
                    it.startsWith("https://api.github.com/repos/tfar/tohoop-releases/") ||
                        it.startsWith(base)
                },
            )
        }

    @Test
    fun aChangedChecksumListIsRefused() =
        runTest {
            sums = sumsFor("evil".encodeToByteArray())
            assertEquals(UpdateCheck.Untrusted, checker().check())
        }

    @Test
    fun aMissingSignatureIsRefused() =
        runTest {
            signature = ByteArray(64)
            assertEquals(UpdateCheck.Untrusted, checker().check())
        }

    @Test
    fun aChangedFileIsDeletedAfterDownload() =
        runTest {
            val check = assertIs<UpdateCheck.Available>(checker().check())
            servedApk = "evil!!!".encodeToByteArray()
            assertEquals(
                UpdateDownload.Untrusted,
                checker().download(check.update.copy(size = servedApk.size.toLong())),
            )
            assertTrue(folder.files.isEmpty())
        }

    @Test
    fun linksOutsideTheReleasesRepositoryAreIgnored() =
        runTest {
            apkUrl = "https://evil.example/Tohoop-1.2.0.apk"
            assertEquals(UpdateCheck.NotSupported, checker().check())
        }

    @Test
    fun checksRespectTheSettingAndRunOncePerDay() =
        runTest {
            tag = "v1.1.9"
            assertEquals(UpdateCheck.UpToDate, checker().check())
            clock.advance(23.hours)
            assertEquals(UpdateCheck.NotDue, checker().check())
            assertEquals(UpdateCheck.UpToDate, checker().check(force = true))
            settings.setCheckForUpdates(false)
            clock.advance(2.hours)
            assertEquals(UpdateCheck.Disabled, checker().check())
            assertEquals(UpdateCheck.NotSupported, checker(suffix = null).check(force = true))
        }

    private class MemoryFolder : DownloadFolder {
        val files = mutableMapOf<String, ByteArray>()

        override fun create(name: String): DownloadSink {
            files[name] = ByteArray(0)
            return object : DownloadSink {
                override fun write(
                    bytes: ByteArray,
                    length: Int,
                ) {
                    files[name] = files.getValue(name) + bytes.copyOf(length)
                }

                override fun close() = Unit
            }
        }

        override fun rename(
            from: String,
            to: String,
        ): String {
            files[to] = files.remove(from) ?: error("missing $from")
            return to
        }

        override fun delete(name: String) {
            files.remove(name)
        }
    }
}

class UpdateFormatsTest {
    @Test
    fun parsesChecksumLines() {
        val hash = "a".repeat(64)
        assertEquals(
            mapOf("x.apk" to hash, "y.msi" to hash),
            Checksums.parse("$hash  x.apk\n${hash.uppercase()} *y.msi\nbad line\n$hash  ../z"),
        )
    }

    @Test
    fun parsesVersions() {
        assertEquals(AppVersion(1, 10, 0), AppVersion.parse("v1.10.0"))
        assertEquals(null, AppVersion.parse("1.2.0-beta"))
        assertTrue(AppVersion(1, 10, 0) > AppVersion(1, 9, 9))
    }
}
