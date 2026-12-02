package io.github.tfar.tohoop.core.data

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSFilePosixPermissions
import platform.Foundation.NSNumber
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.writeToFile

/**
 * [TestCredentialStore] on a file that only the user can read (mode 600), for development
 * runs of the native app. [keychain] is read once per missing key.
 */
public fun testCredentialStore(
    path: String,
    keychain: CredentialStore,
): CredentialStore = TestCredentialStore({ readText(path) }, { writeText(path, it) }, keychain)

// Foundation is C interop, which Kotlin/Native marks as experimental; NSString.create is beta.
@OptIn(ExperimentalForeignApi::class)
private fun readText(path: String): String? = NSString.stringWithContentsOfFile(path, NSUTF8StringEncoding, null)

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private fun writeText(
    path: String,
    text: String,
) {
    NSString.create(string = text).writeToFile(path, atomically = true, encoding = NSUTF8StringEncoding, error = null)
    NSFileManager.defaultManager.setAttributes(
        mapOf(NSFilePosixPermissions to NSNumber(int = OWNER_READ_WRITE)),
        ofItemAtPath = path,
        error = null,
    )
}

private const val OWNER_READ_WRITE = 0x180 // 0600
