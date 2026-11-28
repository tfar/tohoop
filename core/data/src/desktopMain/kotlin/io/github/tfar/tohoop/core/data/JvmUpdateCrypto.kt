package io.github.tfar.tohoop.core.data

import com.google.crypto.tink.subtle.Ed25519Verify
import java.security.GeneralSecurityException
import java.security.MessageDigest

// Android and desktop both run on the JVM: Tink checks the signature, the JDK hashes (ADR-0014).
internal class JvmUpdateCrypto : UpdateCrypto {
    override fun verifyEd25519(
        publicKey: ByteArray,
        data: ByteArray,
        signature: ByteArray,
    ): Boolean =
        try {
            Ed25519Verify(publicKey).verify(signature, data)
            true
        } catch (expected: GeneralSecurityException) {
            false
        } catch (expected: IllegalArgumentException) {
            // A key or signature of the wrong length.
            false
        }

    override fun sha256(): Sha256 =
        object : Sha256 {
            private val digest = MessageDigest.getInstance("SHA-256")

            override fun update(
                bytes: ByteArray,
                length: Int,
            ) = digest.update(bytes, 0, length)

            override fun hex(): String = digest.digest().joinToString("") { "%02x".format(it) }
        }
}
