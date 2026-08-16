package dev.ipv6info.netinfo.ip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IpAnalysisTest {

    private fun analyze(text: String, prefix: Int = 64, flags: Int? = null) =
        IpAnalysis.analyze(requireNotNull(IpText.parse(text)), prefix, flags)

    @Test
    fun `classifies the common prefixes`() {
        assertEquals(AddressClass.GLOBAL, analyze("2a02:1234:5678::1").addressClass)
        assertEquals(AddressClass.PRIVATE, analyze("fd00:1234::1").addressClass)
        assertEquals(AddressClass.LINK_LOCAL, analyze("fe80::1").addressClass)
        assertEquals(AddressClass.LOOPBACK, analyze("::1", 128).addressClass)
        assertEquals(AddressClass.MULTICAST, analyze("ff02::1", 128).addressClass)
        assertEquals(AddressClass.SPECIAL, analyze("2001:db8::1").addressClass)
        assertEquals(AddressClass.SPECIAL, analyze("3fff::1").addressClass)
        assertEquals(AddressClass.TRANSITION, analyze("2002:c000:204::1").addressClass)
        assertEquals(AddressClass.TRANSITION, analyze("64:ff9b::c000:201", 96).addressClass)
    }

    @Test
    fun `longest prefix wins over the enclosing block`() {
        // 2001:db8::/32 sits inside 2000::/3 and must not be reported as global unicast.
        assertEquals("2001:db8::/32", analyze("2001:db8:1::1").allocation.prefix)
        // ::1/128 sits inside ::/96.
        assertEquals("::1/128", analyze("::1", 128).allocation.prefix)
        assertEquals("::/128", analyze("::", 128).allocation.prefix)
    }

    @Test
    fun `deprecated allocations are flagged`() {
        assertTrue(analyze("2002:c000:204::1").allocation.deprecated)
        assertTrue(analyze("fec0::1").allocation.deprecated)
    }

    @Test
    fun `recovers the MAC from a modified EUI-64 identifier`() {
        // 00:1a:2b:3c:4d:5e -> flip the u/l bit -> 02:1a:2b, then ff:fe, then 3c:4d:5e
        val a = analyze("2001:db8::21a:2bff:fe3c:4d5e")
        assertEquals(IidKind.EUI64_UNIVERSAL, a.iid?.kind)
        assertEquals("00:1a:2b:3c:4d:5e", a.iid?.derivedMac)
        assertEquals(Stability.MAC_DERIVED, a.stability)
    }

    @Test
    fun `locally administered MAC is not treated as a tracking identifier`() {
        // u/l bit clear in the IID means the source MAC was locally administered.
        val a = analyze("2001:db8::1a:2bff:fe3c:4d5e")
        assertEquals(IidKind.EUI64_LOCAL, a.iid?.kind)
    }

    @Test
    fun `kernel flags beat any heuristic`() {
        val random = "2001:db8::b1c2:d3e4:f506:1728"
        assertEquals(Stability.STABLE, analyze(random).stability)
        assertEquals(
            Stability.TEMPORARY,
            analyze(random, flags = AddressFlags.SECONDARY_OR_TEMPORARY).stability,
        )
        assertEquals(
            Confidence.AUTHORITATIVE,
            analyze(random, flags = AddressFlags.STABLE_PRIVACY).stabilityConfidence,
        )
        // A MAC-derived address stays MAC-derived even with PERMANENT set.
        assertEquals(
            Stability.MAC_DERIVED,
            analyze("2001:db8::21a:2bff:fe3c:4d5e", flags = AddressFlags.PERMANENT).stability,
        )
    }

    @Test
    fun `recognises special interface identifiers`() {
        assertEquals(IidKind.SUBNET_ROUTER_ANYCAST, analyze("2001:db8:1:2::").iid?.kind)
        assertEquals(IidKind.LOW_ORDER, analyze("2001:db8:1:2::53").iid?.kind)
        assertEquals(IidKind.ISATAP, analyze("2001:db8:1:2:0:5efe:c000:201").iid?.kind)
        assertEquals("192.0.2.1", analyze("2001:db8:1:2:0:5efe:c000:201").iid?.embeddedIpv4)
    }

    @Test
    fun `multicast flags and scope are decoded`() {
        val allNodes = analyze("ff02::1", 128).multicast
        assertEquals("link-local", allNodes?.scope)
        assertEquals("All Nodes (link-local)", allNodes?.wellKnownName)
        assertEquals(false, allNodes?.transient)

        val solicited = analyze("ff02::1:ff3c:4d5e", 128).multicast
        assertTrue(solicited?.wellKnownName?.startsWith("Solicited-node") == true)

        val dynamic = analyze("ff3e::8000:1", 128).multicast
        assertEquals("global", dynamic?.scope)
        assertEquals(true, dynamic?.transient)
        assertEquals(true, dynamic?.prefixBased)
    }

    @Test
    fun `extracts embedded ipv4 for transition prefixes`() {
        assertEquals("192.0.2.4", analyze("2002:c000:204::1", 16).embeddedIpv4)
        assertEquals("192.0.2.1", analyze("64:ff9b::c000:201", 96).embeddedIpv4)
        assertEquals("192.0.2.1", analyze("::ffff:192.0.2.1", 96).embeddedIpv4)
        assertNull(analyze("2a02:1234::1").embeddedIpv4)
    }

    @Test
    fun `ipv4 addresses get their own classification`() {
        assertEquals(AddressClass.PRIVATE, analyze("192.168.1.10", 24).addressClass)
        assertEquals(AddressClass.PRIVATE, analyze("100.100.1.1", 10).addressClass)
        assertEquals(AddressClass.LINK_LOCAL, analyze("169.254.5.5", 16).addressClass)
        assertEquals(AddressClass.GLOBAL, analyze("8.8.8.8", 32).addressClass)
        assertEquals(Family.V4, analyze("8.8.8.8", 32).family)
    }

    @Test
    fun `a slash 128 global address is called out`() {
        val notes = analyze("2a02:1234::1", 128).notes
        assertTrue(notes.any { it.text.contains("/128") })
    }
}
