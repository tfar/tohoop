package io.github.tfar.tohoop.core.webdav

/**
 * Addresses on the local network. Android 17 blocks them for apps without the local network
 * permission, so home servers (ADR-0012) need the permission. User input is untrusted.
 */
public object LocalAddresses {
    private const val BITS_PER_BYTE = 8
    private const val BYTE_MASK = 0xFF
    private const val IPV4_BYTES = 4
    private const val IPV6_BYTES = 16

    /** Private (RFC 1918), link-local and shared (RFC 6598, used by some VPNs) IPv4 ranges. */
    private val IPV4_RANGES =
        listOf("10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16", "169.254.0.0/16", "100.64.0.0/10").map(::ipv4Range)

    /** Unique local (fc00::/7) and link-local (fe80::/10) IPv6 ranges, as hex prefix and length. */
    private val IPV6_RANGES = listOf(hexRange("fc", 7), hexRange("fe80", 10))

    /** ::ffff:0:0/96 carries an IPv4 address in its last 4 bytes. */
    private val IPV4_MAPPED = hexRange("00000000000000000000ffff", 96)

    /** True for a host name that only resolves on the local network, such as `nas.local`. */
    public fun isLocalName(host: String): Boolean = host.trimEnd('.').lowercase().endsWith(".local")

    /**
     * True for an address in a private, link-local or shared range. Loopback is not local
     * network traffic. [address] is 4 bytes (IPv4) or 16 bytes (IPv6).
     */
    public fun isLocal(address: ByteArray): Boolean =
        when (address.size) {
            IPV4_BYTES -> {
                IPV4_RANGES.any { it.contains(address) }
            }

            IPV6_BYTES -> {
                IPV6_RANGES.any { it.contains(address) } ||
                    (IPV4_MAPPED.contains(address) && isLocal(address.copyOfRange(IPV6_BYTES - IPV4_BYTES, IPV6_BYTES)))
            }

            else -> {
                false
            }
        }

    private class Range(
        val prefix: ByteArray,
        val bits: Int,
    ) {
        fun contains(address: ByteArray): Boolean =
            (0 until bits).all { bit ->
                val index = bit / BITS_PER_BYTE
                val mask = 1 shl (BITS_PER_BYTE - 1 - bit % BITS_PER_BYTE)
                (address[index].toInt() and mask) == (prefix[index].toInt() and mask)
            }
    }

    private fun ipv4Range(cidr: String): Range {
        val (address, bits) = cidr.split('/')
        return Range(address.split('.').map { it.toInt().toByte() }.toByteArray(), bits.toInt())
    }

    private fun hexRange(
        hex: String,
        bits: Int,
    ): Range = Range(hex.chunked(2).map { (it.toInt(radix = 16) and BYTE_MASK).toByte() }.toByteArray(), bits)
}
