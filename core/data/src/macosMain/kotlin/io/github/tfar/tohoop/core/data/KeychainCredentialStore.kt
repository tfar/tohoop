package io.github.tfar.tohoop.core.data

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.CFDataGetBytePtr
import platform.CoreFoundation.CFDataGetLength
import platform.CoreFoundation.CFDataRef
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringCreateWithCString
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFStringEncodingUTF8
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData

/**
 * Stores secrets in the macOS Keychain (AGENTS.md §7.4) as generic passwords. Service and
 * account match the JVM desktop app (java-keyring), so the native app finds its secrets
 * (ADR-0033). macOS asks the user once before it hands over an item another app wrote.
 *
 * The Security framework is a C API. Kotlin/Native marks all C interop as experimental;
 * there is no other way to call it from Kotlin.
 */
@OptIn(ExperimentalForeignApi::class)
internal class KeychainCredentialStore(
    private val ioDispatcher: CoroutineDispatcher,
) : CredentialStore {
    override suspend fun save(
        key: String,
        secret: String,
    ): Unit =
        withContext(ioDispatcher) {
            // Delete and add: one code path for a new and a changed secret.
            remove(key)
            withQuery(key) { query ->
                val bytes = secret.encodeToByteArray()
                val data =
                    bytes.usePinned { pinned ->
                        CFDataCreate(null, pinned.addressOf(0).reinterpret(), bytes.size.toLong())
                    }
                CFDictionaryAddValue(query, kSecValueData, data)
                val status = SecItemAdd(query, null)
                CFRelease(data)
                check(status == errSecSuccess) { "Keychain refused to store a secret: OSStatus $status" }
            }
        }

    override suspend fun load(key: String): String? =
        withContext(ioDispatcher) {
            withQuery(key) { query ->
                CFDictionaryAddValue(query, kSecReturnData, kCFBooleanTrue)
                CFDictionaryAddValue(query, kSecMatchLimit, kSecMatchLimitOne)
                memScoped {
                    val result = alloc<CFTypeRefVar>()
                    if (SecItemCopyMatching(query, result.ptr) != errSecSuccess) return@memScoped null
                    val data: CFDataRef = result.value?.reinterpret() ?: return@memScoped null
                    val text = CFDataGetBytePtr(data)?.readBytes(CFDataGetLength(data).toInt())?.decodeToString()
                    CFRelease(data)
                    text
                }
            }
        }

    override suspend fun delete(key: String): Unit = withContext(ioDispatcher) { remove(key) }

    private fun remove(key: String) {
        // A missing item is no error: the result is the same.
        withQuery(key) { query -> SecItemDelete(query) }
    }

    /** Runs [block] with a query for the item of [key], then frees the query. */
    private fun <T> withQuery(
        key: String,
        block: (CFMutableDictionaryRef?) -> T,
    ): T {
        val query =
            CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
        val service = cfString(SERVICE)
        val account = cfString(key)
        try {
            CFDictionaryAddValue(query, kSecClass, kSecClassGenericPassword)
            CFDictionaryAddValue(query, kSecAttrService, service)
            CFDictionaryAddValue(query, kSecAttrAccount, account)
            return block(query)
        } finally {
            CFRelease(account)
            CFRelease(service)
            CFRelease(query)
        }
    }

    private fun cfString(text: String): CFTypeRef? = CFStringCreateWithCString(null, text, kCFStringEncodingUTF8)

    private companion object {
        /** Same service name as the JVM desktop app. */
        const val SERVICE = "Tohoop"
    }
}
