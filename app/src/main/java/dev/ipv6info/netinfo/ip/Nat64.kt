package dev.ipv6info.netinfo.ip

/** RFC 6052 / RFC 7050 helpers for reading a NAT64 prefix out of a synthesised address. */
object Nat64 {

    /** The two well-known IPv4 addresses `ipv4only.arpa` resolves to (RFC 7050 §8.1). */
    val WELL_KNOWN_IPV4 = setOf("192.0.0.170", "192.0.0.171")

    val VALID_PREFIX_LENGTHS = intArrayOf(32, 40, 48, 56, 64, 96)

    /**
     * RFC 6052 §2.2 embedded-IPv4 extraction. Byte 8 of the address is always the reserved
     * `u` octet and never carries address bits, which is why the shorter prefixes skip it.
     */
    fun extractIpv4(a: ByteArray, prefixLength: Int): ByteArray? {
        if (a.size != 16) return null
        return when (prefixLength) {
            32 -> byteArrayOf(a[4], a[5], a[6], a[7])
            40 -> byteArrayOf(a[5], a[6], a[7], a[9])
            48 -> byteArrayOf(a[6], a[7], a[9], a[10])
            56 -> byteArrayOf(a[7], a[9], a[10], a[11])
            64 -> byteArrayOf(a[9], a[10], a[11], a[12])
            96 -> byteArrayOf(a[12], a[13], a[14], a[15])
            else -> null
        }
    }

    /**
     * Given an AAAA record synthesised for `ipv4only.arpa`, returns the NAT64 prefix that
     * produced it, or null when the address does not embed a well-known address.
     */
    fun prefixOf(addr: ByteArray): String? {
        if (addr.size != 16) return null
        for (pl in VALID_PREFIX_LENGTHS) {
            val v4 = extractIpv4(addr, pl) ?: continue
            if (IpText.formatIpv4(v4) in WELL_KNOWN_IPV4) return IpText.prefixText(addr, pl)
        }
        return null
    }
}
