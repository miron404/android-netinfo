package dev.ipv6info.netinfo.ip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Nat64Test {

    private fun v6(text: String) = requireNotNull(IpText.parseIpv6(text))

    @Test
    fun `well-known prefix synthesis is recognised`() {
        assertEquals("64:ff9b::/96", Nat64.prefixOf(v6("64:ff9b::192.0.0.170")))
    }

    @Test
    fun `network-specific prefixes of every legal length are recognised`() {
        // RFC 6052 §2.4 worked examples, re-derived for 192.0.0.170.
        assertEquals("2001:db8::/32", Nat64.prefixOf(v6("2001:db8:c000:00aa::")))
        assertEquals("2001:db8:100::/40", Nat64.prefixOf(v6("2001:db8:1c0:0:aa::")))
        assertEquals("2001:db8:122::/48", Nat64.prefixOf(v6("2001:db8:122:c000:0:aa00::")))
        assertEquals("2001:db8:122:300::/56", Nat64.prefixOf(v6("2001:db8:122:3c0:0:00aa::")))
        assertEquals("2001:db8:122:344::/64", Nat64.prefixOf(v6("2001:db8:122:344:c0:0:aa00:0")))
        assertEquals("2001:db8:122:344::/96", Nat64.prefixOf(v6("2001:db8:122:344::192.0.0.170")))
    }

    @Test
    fun `unrelated addresses are not mistaken for NAT64`() {
        assertNull(Nat64.prefixOf(v6("2001:db8::1")))
        assertNull(Nat64.prefixOf(v6("2a02:1234:5678::1")))
    }

    @Test
    fun `extraction rejects impossible prefix lengths`() {
        assertNull(Nat64.extractIpv4(v6("64:ff9b::1"), 80))
        assertNull(Nat64.extractIpv4(ByteArray(4), 96))
    }
}
