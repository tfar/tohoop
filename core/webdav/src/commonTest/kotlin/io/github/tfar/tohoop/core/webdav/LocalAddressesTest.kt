package io.github.tfar.tohoop.core.webdav

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LocalAddressesTest {
    private fun v4(text: String) = text.split('.').map { it.toInt().toByte() }.toByteArray()

    private fun v6(vararg groups: Int) =
        groups.flatMap { listOf((it shr 8).toByte(), it.toByte()) }.toByteArray().also { check(it.size == 16) }

    @Test
    fun privateAndLinkLocalIpv4AreLocal() {
        listOf("10.0.2.2", "172.16.0.1", "172.31.255.254", "192.168.178.20", "169.254.1.1", "100.64.0.1", "100.127.1.1")
            .forEach { assertTrue(LocalAddresses.isLocal(v4(it)), it) }
    }

    @Test
    fun publicAndLoopbackIpv4AreNotLocal() {
        listOf("8.8.8.8", "172.15.0.1", "172.32.0.1", "192.169.0.1", "100.63.0.1", "100.128.0.1", "127.0.0.1")
            .forEach { assertFalse(LocalAddresses.isLocal(v4(it)), it) }
    }

    @Test
    fun ipv6UniqueLocalLinkLocalAndMappedPrivateAreLocal() {
        assertTrue(LocalAddresses.isLocal(v6(0xfd12, 0x3456, 0, 0, 0, 0, 0, 1)))
        assertTrue(LocalAddresses.isLocal(v6(0xfe80, 0, 0, 0, 0, 0, 0, 1)))
        assertTrue(LocalAddresses.isLocal(v6(0, 0, 0, 0, 0, 0xffff, 0xc0a8, 0x0001))) // ::ffff:192.168.0.1
    }

    @Test
    fun publicAndLoopbackIpv6AreNotLocal() {
        assertFalse(LocalAddresses.isLocal(v6(0x2001, 0x0db8, 0, 0, 0, 0, 0, 1)))
        assertFalse(LocalAddresses.isLocal(v6(0, 0, 0, 0, 0, 0, 0, 1)))
        assertFalse(LocalAddresses.isLocal(v6(0, 0, 0, 0, 0, 0xffff, 0x0808, 0x0808))) // ::ffff:8.8.8.8
        assertFalse(LocalAddresses.isLocal(ByteArray(3)))
    }

    @Test
    fun dotLocalNamesAreLocal() {
        assertTrue(LocalAddresses.isLocalName("nas.local"))
        assertTrue(LocalAddresses.isLocalName("NAS.Local."))
        assertFalse(LocalAddresses.isLocalName("cloud.example.org"))
        assertFalse(LocalAddresses.isLocalName("local.example.org"))
    }
}
