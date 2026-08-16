package dev.ipv6info.netinfo.data

import dev.ipv6info.netinfo.ip.AddressClass
import dev.ipv6info.netinfo.ip.IidKind
import dev.ipv6info.netinfo.ip.Stability

/**
 * Turns a set of interfaces and networks into the plain-language verdict shown on the
 * Overview and Config tabs. Kept out of the repository so the SIM filter can recompute it
 * for the narrowed view instead of showing findings about addresses it just hid.
 */
object Autoconf {

    fun summarise(interfaces: List<InterfaceInfo>, networks: List<NetworkInfo>): AutoconfSummary {
        val v6 = interfaces.flatMap { it.addresses }.filter { it.isV6 }
        val routable = v6.filter {
            it.analysis.addressClass == AddressClass.GLOBAL || it.analysis.addressClass == AddressClass.PRIVATE
        }
        val prefixes = routable.map { it.analysis.networkPrefix }.distinct()
        val routers = networks.flatMap { it.routes }
            .filter { it.isDefault && it.gateway?.contains(':') == true }
            .mapNotNull { it.gateway }
            .distinct()
        val rdnss = networks.flatMap { it.dnsServers }.filter { it.contains(':') }.distinct()
        val nat64 = networks.mapNotNull { it.nat64Prefix }.distinct()

        val hasTemp = routable.any { it.analysis.stability == Stability.TEMPORARY }
        val hasStable = routable.any { it.analysis.stability == Stability.STABLE }
        val hasEui64 = v6.any { it.analysis.iid?.kind == IidKind.EUI64_UNIVERSAL }

        val findings = mutableListOf<Finding>()
        if (routable.isEmpty()) {
            findings += Finding(
                "No usable IPv6 address",
                "Only link-local addresses are present. Either no router is sending Router Advertisements " +
                    "with a prefix, or the RA carries no autonomous (A) flag.",
                Level.WARN,
            )
        } else {
            findings += Finding(
                "IPv6 prefixes configured",
                prefixes.joinToString(", "),
                Level.OK,
            )
        }
        if (routers.isEmpty() && routable.isNotEmpty()) {
            findings += Finding(
                "No IPv6 default route",
                "Addresses exist but there is no ::/0 route, so nothing off-link is reachable over IPv6.",
                Level.ERROR,
            )
        } else if (routers.isNotEmpty()) {
            findings += Finding(
                "Default router (from Router Advertisements)",
                routers.joinToString(", ") + " — a link-local next hop is normal and correct for IPv6.",
                Level.OK,
            )
        }
        findings += Finding(
            "DHCPv6",
            "Android has never shipped a DHCPv6 client (AOSP issue 32621): there is no IA_NA address " +
                "assignment and no DHCPv6 options. Every IPv6 address here came from SLAAC, and DNS " +
                "servers came from the RA's RDNSS option (RFC 8106)." +
                if (rdnss.isEmpty()) " No IPv6 DNS server was learned, which usually means the RA has no RDNSS option." else "",
            if (rdnss.isEmpty() && routable.isNotEmpty()) Level.WARN else Level.INFO,
        )
        if (hasTemp && hasStable) {
            findings += Finding(
                "Privacy addressing active",
                "Both a stable RFC 7217 address (used for inbound and for listening sockets) and a rotating " +
                    "RFC 8981 temporary address (used as the source for outbound connections) are present.",
                Level.OK,
            )
        } else if (routable.isNotEmpty() && !hasTemp) {
            findings += Finding(
                "No temporary address",
                "Outbound connections will use a long-lived source address, which lets remote servers " +
                    "correlate your traffic over time.",
                Level.WARN,
            )
        }
        if (hasEui64) {
            findings += Finding(
                "MAC-derived address present",
                "A modified EUI-64 identifier exposes the interface's hardware address in every packet.",
                Level.WARN,
            )
        }
        if (nat64.isNotEmpty()) {
            findings += Finding(
                "NAT64/464XLAT",
                "Android reports a NAT64 prefix: " + nat64.joinToString(", ") +
                    ". IPv4 traffic is translated over an IPv6-only link, and the CLAT interface below is the local translator.",
                Level.INFO,
            )
        }
        val ulaOnly = routable.isNotEmpty() && routable.all { it.analysis.addressClass == AddressClass.PRIVATE }
        if (ulaOnly) {
            findings += Finding(
                "ULA only",
                "Only fc00::/7 addresses are configured. ULA is not routed on the Internet, so this gives " +
                    "internal IPv6 connectivity only.",
                Level.WARN,
            )
        }
        return AutoconfSummary(prefixes, routers, hasTemp, hasStable, hasEui64, rdnss, nat64, findings)
    }
}
