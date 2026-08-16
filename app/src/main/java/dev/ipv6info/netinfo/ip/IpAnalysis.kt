package dev.ipv6info.netinfo.ip

enum class Family { V4, V6 }

/** Coarse bucket that drives the colour of the badge in the UI. */
enum class AddressClass {
    GLOBAL,      // routable on the public Internet
    PRIVATE,     // ULA / RFC 1918 / CGNAT
    LINK_LOCAL,  // fe80::/10, 169.254/16
    LOOPBACK,
    MULTICAST,
    TRANSITION,  // 6to4, Teredo, NAT64, ISATAP, IPv4-mapped …
    SPECIAL,     // documentation, benchmarking, discard, unspecified, reserved
}

data class Allocation(
    val prefix: String,
    val name: String,
    val reference: String,
    val addressClass: AddressClass,
    /** True for prefixes IANA/RFCs have retired; shown as a warning. */
    val deprecated: Boolean = false,
)

/** How the interface identifier (lower 64 bits) appears to have been produced. */
enum class IidKind {
    EUI64_UNIVERSAL,   // derived from a real, globally unique MAC — tracks the device
    EUI64_LOCAL,       // derived from a locally administered / randomised MAC
    ISATAP,
    LOW_ORDER,         // ::1, ::2, ::dead:beef — hand configured
    EMBEDDED_IPV4,
    SUBNET_ROUTER_ANYCAST,
    RESERVED_ANYCAST,
    PSEUDO_RANDOM,
    NOT_APPLICABLE,
}

/** The question the app exists to answer: will this address still be here tomorrow? */
enum class Stability {
    /** RFC 7217 opaque, or otherwise pinned: same address for as long as the prefix lasts. */
    STABLE,
    /** RFC 8981 temporary/privacy address: rotates, typically once a day. */
    TEMPORARY,
    /** Derived from the hardware MAC — stable, and trackable across networks. */
    MAC_DERIVED,
    /** Manually configured / permanent, no lifetime. */
    STATIC,
    UNKNOWN,
    NOT_APPLICABLE,
}

enum class Confidence { AUTHORITATIVE, LIKELY, GUESS }

data class Note(val text: String, val severity: Severity = Severity.INFO)

enum class Severity { INFO, GOOD, WARN, BAD }

data class IidInfo(
    val kind: IidKind,
    val hex: String,
    val universalBit: Boolean,
    val derivedMac: String?,
    val embeddedIpv4: String?,
)

data class AddressAnalysis(
    val family: Family,
    val canonical: String,
    val expanded: String?,
    val prefixLength: Int,
    val networkPrefix: String,
    val allocation: Allocation,
    val stability: Stability,
    val stabilityConfidence: Confidence,
    val iid: IidInfo?,
    val multicast: MulticastInfo?,
    val embeddedIpv4: String?,
    val reversePointer: String,
    val notes: List<Note>,
) {
    val addressClass: AddressClass get() = allocation.addressClass
}

data class MulticastInfo(
    val scope: String,
    val transient: Boolean,
    val prefixBased: Boolean,
    val embeddedRp: Boolean,
    val wellKnownName: String?,
)

object IpAnalysis {

    // Longest-prefix-match table. Ordering does not matter; the longest match wins.
    private val V6 = listOf(
        alloc("", 128, "::/128", "Unspecified", "RFC 4291", AddressClass.SPECIAL),
        alloc("00000000000000000000000000000001", 128, "::1/128", "Loopback", "RFC 4291", AddressClass.LOOPBACK),
        alloc("00000000000000000000ffff", 96, "::ffff:0:0/96", "IPv4-mapped", "RFC 4291", AddressClass.TRANSITION),
        alloc("0064ff9b0000000000000000", 96, "64:ff9b::/96", "NAT64 well-known prefix", "RFC 6052", AddressClass.TRANSITION),
        alloc("0064ff9b0001", 48, "64:ff9b:1::/48", "NAT64 local-use prefix", "RFC 8215", AddressClass.TRANSITION),
        alloc("0100000000000000", 64, "100::/64", "Discard-only", "RFC 6666", AddressClass.SPECIAL),
        alloc("20010db8", 32, "2001:db8::/32", "Documentation", "RFC 3849", AddressClass.SPECIAL),
        alloc("20010000", 32, "2001::/32", "Teredo tunnelling", "RFC 4380", AddressClass.TRANSITION),
        alloc("20010001000000000000000000000001", 128, "2001:1::1/128", "Port Control Protocol anycast", "RFC 7723", AddressClass.SPECIAL),
        alloc("20010001000000000000000000000002", 128, "2001:1::2/128", "Traversal Using Relays anycast", "RFC 8155", AddressClass.SPECIAL),
        alloc("200100020000", 48, "2001:2::/48", "Benchmarking", "RFC 5180", AddressClass.SPECIAL),
        alloc("20010003", 32, "2001:3::/32", "AMT", "RFC 7450", AddressClass.SPECIAL),
        alloc("200100040112", 48, "2001:4:112::/48", "AS112-v6 redirection", "RFC 7535", AddressClass.SPECIAL),
        alloc("20010010", 28, "2001:10::/28", "ORCHID", "RFC 4843", AddressClass.SPECIAL, deprecated = true),
        alloc("20010020", 28, "2001:20::/28", "ORCHIDv2", "RFC 7343", AddressClass.SPECIAL),
        alloc("20010030", 28, "2001:30::/28", "Drone Remote ID", "RFC 9374", AddressClass.SPECIAL),
        alloc("2002", 16, "2002::/16", "6to4", "RFC 3056", AddressClass.TRANSITION, deprecated = true),
        alloc("2620004f8000", 48, "2620:4f:8000::/48", "Direct delegation AS112", "RFC 7534", AddressClass.SPECIAL),
        alloc("3fff", 20, "3fff::/20", "Documentation", "RFC 9637", AddressClass.SPECIAL),
        alloc("5f00", 16, "5f00::/16", "SRv6 SIDs", "RFC 9602", AddressClass.SPECIAL),
        alloc("fd", 8, "fd00::/8", "Unique Local Address, locally assigned", "RFC 4193", AddressClass.PRIVATE),
        alloc("fc", 8, "fc00::/8", "Unique Local Address, centrally assigned (unallocated)", "RFC 4193", AddressClass.PRIVATE),
        alloc("fe80", 10, "fe80::/10", "Link-local unicast", "RFC 4291", AddressClass.LINK_LOCAL),
        alloc("fec0", 10, "fec0::/10", "Site-local unicast", "RFC 3879", AddressClass.SPECIAL, deprecated = true),
        alloc("ff", 8, "ff00::/8", "Multicast", "RFC 4291", AddressClass.MULTICAST),
        alloc("20", 3, "2000::/3", "Global unicast", "RFC 4291", AddressClass.GLOBAL),
        alloc("", 96, "::/96", "IPv4-compatible", "RFC 4291", AddressClass.TRANSITION, deprecated = true),
    )

    private val V4 = listOf(
        v4("0.0.0.0", 8, "\"This network\"", "RFC 1122", AddressClass.SPECIAL),
        v4("10.0.0.0", 8, "Private-Use", "RFC 1918", AddressClass.PRIVATE),
        v4("100.64.0.0", 10, "Carrier-grade NAT shared space", "RFC 6598", AddressClass.PRIVATE),
        v4("127.0.0.0", 8, "Loopback", "RFC 1122", AddressClass.LOOPBACK),
        v4("169.254.0.0", 16, "Link-local", "RFC 3927", AddressClass.LINK_LOCAL),
        v4("172.16.0.0", 12, "Private-Use", "RFC 1918", AddressClass.PRIVATE),
        v4("192.0.0.0", 24, "IETF protocol assignments", "RFC 6890", AddressClass.SPECIAL),
        v4("192.0.2.0", 24, "Documentation (TEST-NET-1)", "RFC 5737", AddressClass.SPECIAL),
        v4("192.88.99.0", 24, "6to4 relay anycast", "RFC 7526", AddressClass.TRANSITION, deprecated = true),
        v4("192.168.0.0", 16, "Private-Use", "RFC 1918", AddressClass.PRIVATE),
        v4("198.18.0.0", 15, "Benchmarking", "RFC 2544", AddressClass.SPECIAL),
        v4("198.51.100.0", 24, "Documentation (TEST-NET-2)", "RFC 5737", AddressClass.SPECIAL),
        v4("203.0.113.0", 24, "Documentation (TEST-NET-3)", "RFC 5737", AddressClass.SPECIAL),
        v4("224.0.0.0", 4, "Multicast", "RFC 5771", AddressClass.MULTICAST),
        v4("240.0.0.0", 4, "Reserved", "RFC 1112", AddressClass.SPECIAL),
        v4("255.255.255.255", 32, "Limited broadcast", "RFC 8190", AddressClass.SPECIAL),
    )

    private val V6_FALLBACK = Allocation("::/0", "Reserved by IETF", "RFC 4291", AddressClass.SPECIAL)
    private val V4_FALLBACK = Allocation("0.0.0.0/0", "Global unicast", "RFC 1122", AddressClass.GLOBAL)

    private val WELL_KNOWN_MULTICAST = mapOf(
        "ff01::1" to "All Nodes (interface-local)",
        "ff02::1" to "All Nodes (link-local)",
        "ff01::2" to "All Routers (interface-local)",
        "ff02::2" to "All Routers (link-local)",
        "ff05::2" to "All Routers (site-local)",
        "ff02::5" to "OSPFv3 all SPF routers",
        "ff02::6" to "OSPFv3 all DR routers",
        "ff02::9" to "RIPng routers",
        "ff02::a" to "EIGRP routers",
        "ff02::c" to "SSDP",
        "ff02::d" to "PIM routers",
        "ff02::16" to "MLDv2 reports",
        "ff02::1a" to "All RPL nodes",
        "ff02::fb" to "mDNSv6",
        "ff02::1:2" to "All DHCPv6 relay agents and servers",
        "ff05::1:3" to "All DHCPv6 servers (site-local)",
        "ff02::1:3" to "Link-local Multicast Name Resolution",
    )

    fun analyze(
        bytes: ByteArray,
        prefixLength: Int,
        flags: Int? = null,
        deprecatedByFlag: Boolean = false,
    ): AddressAnalysis =
        if (bytes.size == 4) analyzeV4(bytes, prefixLength) else analyzeV6(bytes, prefixLength, flags, deprecatedByFlag)

    private fun analyzeV4(bytes: ByteArray, prefixLength: Int): AddressAnalysis {
        val allocation = V4.filter { IpText.matchesPrefix(bytes, IpText.parseIpv4(it.prefix.substringBefore('/'))!!, it.bits) }
            .maxByOrNull { it.bits }?.allocation ?: V4_FALLBACK
        val len = if (prefixLength in 0..32) prefixLength else 32
        val notes = mutableListOf<Note>()
        if (allocation.name.startsWith("Carrier-grade")) {
            notes += Note(
                "CGNAT: the operator shares one public IPv4 between many subscribers. " +
                    "Inbound connections and port forwarding do not work; this is the usual reason to want IPv6.",
                Severity.WARN,
            )
        } else if (allocation.addressClass == AddressClass.PRIVATE) {
            notes += Note("Behind NAT — not reachable from the Internet.", Severity.INFO)
        }
        if (allocation.addressClass == AddressClass.LINK_LOCAL) {
            notes += Note("APIPA self-assigned address — DHCPv4 did not answer.", Severity.WARN)
        }
        return AddressAnalysis(
            family = Family.V4,
            canonical = IpText.formatIpv4(bytes),
            expanded = null,
            prefixLength = len,
            networkPrefix = IpText.prefixText(bytes, len),
            allocation = allocation,
            stability = Stability.NOT_APPLICABLE,
            stabilityConfidence = Confidence.AUTHORITATIVE,
            iid = null,
            multicast = null,
            embeddedIpv4 = null,
            reversePointer = IpText.reversePointer(bytes),
            notes = notes,
        )
    }

    private fun analyzeV6(
        bytes: ByteArray,
        prefixLength: Int,
        flags: Int?,
        deprecatedByFlag: Boolean,
    ): AddressAnalysis {
        val allocation = V6.filter { IpText.matchesPrefix(bytes, it.network, it.bits) }
            .maxByOrNull { it.bits }?.allocation ?: V6_FALLBACK
        val len = if (prefixLength in 0..128) prefixLength else 128
        val notes = mutableListOf<Note>()

        val multicast = if (allocation.addressClass == AddressClass.MULTICAST) multicastInfo(bytes) else null
        val embedded = embeddedIpv4(bytes, allocation)
        val iid = if (multicast == null && len <= 64) iidInfo(bytes) else null

        val (stability, confidence) = stabilityOf(allocation, iid, flags)

        if (allocation.deprecated) {
            notes += Note("${allocation.name} (${allocation.prefix}) has been deprecated by ${allocation.reference}.", Severity.WARN)
        }
        when (allocation.addressClass) {
            AddressClass.GLOBAL -> notes += Note("Globally routable — reachable end-to-end if no firewall blocks it.", Severity.GOOD)
            AddressClass.PRIVATE -> notes += Note(
                "ULA is routable inside your own site only; it is not a NAT address and will not reach the Internet.",
                Severity.INFO,
            )
            AddressClass.LINK_LOCAL -> notes += Note(
                "Valid only on this link. Every IPv6 interface has one; it is what neighbour discovery and the default " +
                    "route's next hop use, so a device with only fe80:: has no working IPv6 connectivity.",
                Severity.INFO,
            )
            else -> Unit
        }
        if (len == 128 && allocation.addressClass == AddressClass.GLOBAL) {
            notes += Note(
                "Assigned as a /128 — a single address rather than a /64. Common on mobile networks; " +
                    "SLAAC and tethering to other devices will not work off this prefix.",
                Severity.WARN,
            )
        }
        if (len in 1..63 && allocation.addressClass != AddressClass.MULTICAST) {
            notes += Note("Prefix is shorter than /64; SLAAC assumes a /64 interface identifier.", Severity.INFO)
        }
        when (iid?.kind) {
            IidKind.EUI64_UNIVERSAL -> notes += Note(
                "Interface identifier embeds the hardware MAC (modified EUI-64, RFC 4291 Appendix A). " +
                    "The lower 64 bits stay the same on every network you join, which makes the device trackable.",
                Severity.BAD,
            )
            IidKind.EUI64_LOCAL -> notes += Note(
                "Modified EUI-64 built from a locally administered (randomised) MAC — no global hardware identifier leaks.",
                Severity.INFO,
            )
            IidKind.SUBNET_ROUTER_ANYCAST -> notes += Note("All-zero IID: the subnet-router anycast address (RFC 4291 §2.6.1).", Severity.INFO)
            IidKind.RESERVED_ANYCAST -> notes += Note("Falls in the reserved subnet anycast range (RFC 2526).", Severity.INFO)
            IidKind.ISATAP -> notes += Note("ISATAP interface identifier (RFC 5214).", Severity.INFO)
            IidKind.LOW_ORDER -> notes += Note("Low-order interface identifier — typically configured by hand or handed out statically.", Severity.INFO)
            else -> Unit
        }
        if (flags != null) {
            if (flags and AddressFlags.DADFAILED != 0) {
                notes += Note("Duplicate Address Detection failed: another node on this link uses the same address.", Severity.BAD)
            }
            if (flags and AddressFlags.TENTATIVE != 0) {
                notes += Note("Still tentative — DAD has not finished, the address cannot be used yet.", Severity.WARN)
            }
            if (deprecatedByFlag || flags and AddressFlags.DEPRECATED != 0) {
                notes += Note("Deprecated: existing sockets keep working, new connections will pick another source address.", Severity.WARN)
            }
        }
        if (embedded != null) {
            notes += Note("Embedded IPv4 address: $embedded.", Severity.INFO)
        }

        return AddressAnalysis(
            family = Family.V6,
            canonical = IpText.compressIpv6(bytes),
            expanded = IpText.expandIpv6(bytes),
            prefixLength = len,
            networkPrefix = IpText.prefixText(bytes, len),
            allocation = allocation,
            stability = stability,
            stabilityConfidence = confidence,
            iid = iid,
            multicast = multicast,
            embeddedIpv4 = embedded,
            reversePointer = IpText.reversePointer(bytes),
            notes = notes,
        )
    }

    private fun stabilityOf(
        allocation: Allocation,
        iid: IidInfo?,
        flags: Int?,
    ): Pair<Stability, Confidence> {
        if (allocation.addressClass == AddressClass.MULTICAST ||
            allocation.addressClass == AddressClass.LOOPBACK
        ) {
            return Stability.NOT_APPLICABLE to Confidence.AUTHORITATIVE
        }
        if (flags != null) {
            if (flags and AddressFlags.SECONDARY_OR_TEMPORARY != 0) {
                return Stability.TEMPORARY to Confidence.AUTHORITATIVE
            }
            if (flags and AddressFlags.STABLE_PRIVACY != 0) {
                return Stability.STABLE to Confidence.AUTHORITATIVE
            }
        }
        return when (iid?.kind) {
            IidKind.EUI64_UNIVERSAL -> Stability.MAC_DERIVED to Confidence.AUTHORITATIVE
            IidKind.EUI64_LOCAL -> Stability.MAC_DERIVED to Confidence.LIKELY
            IidKind.LOW_ORDER, IidKind.EMBEDDED_IPV4,
            IidKind.SUBNET_ROUTER_ANYCAST, IidKind.RESERVED_ANYCAST,
            -> Stability.STATIC to Confidence.LIKELY
            IidKind.PSEUDO_RANDOM -> if (flags != null && flags and AddressFlags.PERMANENT != 0) {
                // A random-looking IID with no lifetime: statically pinned rather than SLAAC.
                Stability.STATIC to Confidence.GUESS
            } else {
                // Android's default since 8.0 is RFC 7217 opaque IIDs for the public address.
                Stability.STABLE to Confidence.LIKELY
            }
            else -> Stability.UNKNOWN to Confidence.GUESS
        }
    }

    private fun iidInfo(bytes: ByteArray): IidInfo {
        val iid = bytes.copyOfRange(8, 16)
        val hex = iid.joinToString("") { String.format("%02x", it.toInt() and 0xFF) }
        val universal = (iid[0].toInt() and 0x02) != 0

        if (iid.all { it.toInt() == 0 }) {
            return IidInfo(IidKind.SUBNET_ROUTER_ANYCAST, hex, universal, null, null)
        }
        // RFC 2526: the top 57 bits of the IID all ones marks the reserved anycast range.
        val topAllOnes = (iid[0].toInt() and 0xFF) == 0xFF && (1..5).all { (iid[it].toInt() and 0xFF) == 0xFF } &&
            (iid[6].toInt() and 0xFF) == 0xFF && (iid[7].toInt() and 0x80) != 0
        if (topAllOnes) {
            return IidInfo(IidKind.RESERVED_ANYCAST, hex, universal, null, null)
        }
        // ISATAP: ??00:5efe:a.b.c.d
        if ((iid[1].toInt() and 0xFF) == 0x00 && (iid[2].toInt() and 0xFF) == 0x5E &&
            (iid[3].toInt() and 0xFF) == 0xFE
        ) {
            return IidInfo(IidKind.ISATAP, hex, universal, null, IpText.formatIpv4(iid, 4))
        }
        // Modified EUI-64: MAC with ff:fe stuffed in the middle.
        if ((iid[3].toInt() and 0xFF) == 0xFF && (iid[4].toInt() and 0xFF) == 0xFE) {
            val mac = byteArrayOf(
                (iid[0].toInt() xor 0x02).toByte(), iid[1], iid[2], iid[5], iid[6], iid[7],
            )
            val kind = if (universal) IidKind.EUI64_UNIVERSAL else IidKind.EUI64_LOCAL
            return IidInfo(kind, hex, universal, IpText.macText(mac), null)
        }
        // Small hand-picked value: ::1, ::2, ::53, ::dead:beef …
        val highSixZero = (0..5).all { iid[it].toInt() == 0 }
        if (highSixZero) {
            return IidInfo(IidKind.LOW_ORDER, hex, universal, null, null)
        }
        val highFourZero = (0..3).all { iid[it].toInt() == 0 }
        if (highFourZero) {
            return IidInfo(IidKind.EMBEDDED_IPV4, hex, universal, null, IpText.formatIpv4(iid, 4))
        }
        return IidInfo(IidKind.PSEUDO_RANDOM, hex, universal, null, null)
    }

    private fun embeddedIpv4(bytes: ByteArray, allocation: Allocation): String? = when (allocation.prefix) {
        "::ffff:0:0/96", "::/96", "64:ff9b::/96" -> IpText.formatIpv4(bytes, 12)
        "2002::/16" -> IpText.formatIpv4(bytes, 2)
        "2001::/32" -> {
            // Teredo obfuscates the client IPv4 in the last 32 bits (RFC 4380 §4).
            val v4 = ByteArray(4) { (bytes[12 + it].toInt().inv() and 0xFF).toByte() }
            "${IpText.formatIpv4(v4)} (client, de-obfuscated); server ${IpText.formatIpv4(bytes, 4)}"
        }
        else -> null
    }

    private fun multicastInfo(bytes: ByteArray): MulticastInfo {
        val flagsNibble = (bytes[1].toInt() ushr 4) and 0x0F
        val scopeNibble = bytes[1].toInt() and 0x0F
        val scope = when (scopeNibble) {
            0x0 -> "reserved"
            0x1 -> "interface-local"
            0x2 -> "link-local"
            0x3 -> "realm-local"
            0x4 -> "admin-local"
            0x5 -> "site-local"
            0x8 -> "organization-local"
            0xE -> "global"
            0xF -> "reserved"
            else -> "unassigned (0x${Integer.toHexString(scopeNibble)})"
        }
        val canonical = IpText.compressIpv6(bytes)
        val solicited = IpText.matchesPrefix(bytes, IpText.fromHexPrefix("ff0200000000000000000001ff"), 104)
        return MulticastInfo(
            scope = scope,
            transient = flagsNibble and 0x1 != 0,
            prefixBased = flagsNibble and 0x2 != 0,
            embeddedRp = flagsNibble and 0x4 != 0,
            wellKnownName = WELL_KNOWN_MULTICAST[canonical]
                ?: if (solicited) "Solicited-node multicast (RFC 4291 §2.7.1)" else null,
        )
    }

    // ---- table helpers -------------------------------------------------------------------

    private class V6Entry(val network: ByteArray, val bits: Int, val allocation: Allocation)
    private class V4Entry(val prefix: String, val bits: Int, val allocation: Allocation)

    private fun alloc(
        hex: String,
        bits: Int,
        prefix: String,
        name: String,
        reference: String,
        addressClass: AddressClass,
        deprecated: Boolean = false,
    ) = V6Entry(IpText.fromHexPrefix(hex), bits, Allocation(prefix, name, reference, addressClass, deprecated))

    private fun v4(
        base: String,
        bits: Int,
        name: String,
        reference: String,
        addressClass: AddressClass,
        deprecated: Boolean = false,
    ) = V4Entry("$base/$bits", bits, Allocation("$base/$bits", name, reference, addressClass, deprecated))
}
