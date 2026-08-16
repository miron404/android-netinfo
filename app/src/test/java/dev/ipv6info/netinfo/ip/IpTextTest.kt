package dev.ipv6info.netinfo.ip

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IpTextTest {

    private fun v6(text: String) = requireNotNull(IpText.parseIpv6(text)) { "failed to parse $text" }

    @Test
    fun `parses and re-emits canonical form`() {
        val cases = mapOf(
            "2001:0db8:0000:0000:0000:0000:0000:0001" to "2001:db8::1",
            "2001:db8:0:0:1:0:0:1" to "2001:db8::1:0:0:1",
            "fe80::1" to "fe80::1",
            "::" to "::",
            "::1" to "::1",
            "1:0:0:2:0:0:0:3" to "1:0:0:2::3",
            "2001:db8::" to "2001:db8::",
            "FF02::1" to "ff02::1",
            "0:0:0:0:0:ffff:192.0.2.128" to "::ffff:192.0.2.128",
        )
        for ((input, expected) in cases) {
            assertEquals(input, expected, IpText.compressIpv6(v6(input)))
        }
    }

    @Test
    fun `rejects malformed literals`() {
        val bad = listOf("", ":::", "2001:db8::1::2", "gggg::1", "1:2:3:4:5:6:7", "1:2:3:4:5:6:7:8:9")
        for (text in bad) assertNull(text, IpText.parseIpv6(text))
    }

    @Test
    fun `parses embedded ipv4 tail`() {
        assertArrayEquals(v6("::ffff:192.0.2.1"), v6("::ffff:c000:201"))
        assertArrayEquals(v6("64:ff9b::203.0.113.9"), v6("64:ff9b::cb00:7109"))
    }

    @Test
    fun `strips zone identifier`() {
        assertArrayEquals(v6("fe80::1"), v6("fe80::1%wlan0"))
    }

    @Test
    fun `ipv4 parsing is strict`() {
        assertArrayEquals(byteArrayOf(192.toByte(), 0, 2, 1), IpText.parseIpv4("192.0.2.1"))
        assertNull(IpText.parseIpv4("192.0.2.256"))
        assertNull(IpText.parseIpv4("192.0.02.1"))
        assertNull(IpText.parseIpv4("192.0.2"))
    }

    @Test
    fun `expands to eight groups`() {
        assertEquals("2001:0db8:0000:0000:0000:0000:0000:0001", IpText.expandIpv6(v6("2001:db8::1")))
    }

    @Test
    fun `masks to a network prefix`() {
        assertEquals("2001:db8:1:2::/64", IpText.prefixText(v6("2001:db8:1:2:3:4:5:6"), 64))
        assertEquals("2001:db8::/32", IpText.prefixText(v6("2001:db8:1:2:3:4:5:6"), 32))
        assertEquals("2001:db8:1:2:3:4:5:6/128", IpText.prefixText(v6("2001:db8:1:2:3:4:5:6"), 128))
    }

    @Test
    fun `reverse pointer follows RFC 3596`() {
        assertEquals(
            "1.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.8.b.d.0.1.0.0.2.ip6.arpa",
            IpText.reversePointer(v6("2001:db8::1")),
        )
        assertEquals("1.2.0.192.in-addr.arpa", IpText.reversePointer(requireNotNull(IpText.parseIpv4("192.0.2.1"))))
    }

    @Test
    fun `prefix matching respects bit boundaries`() {
        assertTrue(IpText.matchesPrefix(v6("fd12::1"), IpText.fromHexPrefix("fc"), 7))
        assertTrue(IpText.matchesPrefix(v6("fe80::1"), IpText.fromHexPrefix("fe80"), 10))
        assertTrue(!IpText.matchesPrefix(v6("febf::1"), IpText.fromHexPrefix("fec0"), 10))
        // 2001:0db8:0000:… vs 2001:0db8:0001:… first differ in the last bit of byte 5.
        assertEquals(47, IpText.commonPrefixLength(v6("2001:db8::1"), v6("2001:db8:1::1")))
    }
}
