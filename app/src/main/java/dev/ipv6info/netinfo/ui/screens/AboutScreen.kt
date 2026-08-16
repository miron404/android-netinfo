package dev.ipv6info.netinfo.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ipv6info.netinfo.BuildConfig
import dev.ipv6info.netinfo.ui.components.InfoRow
import dev.ipv6info.netinfo.ui.components.SectionCard

private val GLOSSARY = listOf(
    "SLAAC (RFC 4862)" to "Stateless address autoconfiguration: the router advertises a /64 prefix, the host " +
        "invents its own interface identifier and forms an address locally.",
    "Router Advertisement" to "The ICMPv6 message that carries prefixes, the default router, MTU, and often " +
        "DNS servers (RDNSS). Everything IPv6 on Android comes from it.",
    "Stable address (RFC 7217)" to "An interface identifier that looks random but is a hash of prefix + " +
        "interface + a device secret. Same network, same address; different network, unrelated address. " +
        "Android's default since 8.0.",
    "Temporary address (RFC 8981)" to "A short-lived random address, rotated about daily, preferred as the " +
        "source for outbound connections so servers cannot follow you across sessions.",
    "Modified EUI-64" to "The old way to build an identifier: take the 48-bit MAC, flip the universal/local " +
        "bit, insert ff:fe in the middle. Stable, and it leaks the hardware address everywhere you go.",
    "Deprecated address" to "Past its preferred lifetime. Existing connections keep using it; new ones do not.",
    "ULA (RFC 4193)" to "fc00::/7 — private IPv6, routable inside a site but never on the Internet. It is not NAT.",
    "Link-local (fe80::/10)" to "Valid on one link only. Always present, used by neighbour discovery, and the " +
        "next hop of the IPv6 default route.",
    "NAT64 / 464XLAT" to "An IPv6-only network with a translator for IPv4 traffic. Android runs a local CLAT " +
        "(interface v4-…) so apps still see an IPv4 address.",
    "DNS64 (RFC 6147)" to "The resolver synthesises AAAA records for IPv4-only names, pointing at the NAT64 prefix.",
    "Happy Eyeballs (RFC 8305)" to "The client starts both an IPv6 and an IPv4 connection and keeps whichever " +
        "answers first, so broken IPv6 costs a delay instead of an outage.",
)

@Composable
fun AboutScreen(contentPadding: PaddingValues) {
    LazyColumn(
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(horizontal = 16.dp),
    ) {
        item {
            SectionCard("ipv6-info", subtitle = "network and IPv6 inspector") {
                Column {
                    InfoRow("Version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                    InfoRow("Package", BuildConfig.APPLICATION_ID, mono = true)
                    Text(
                        "Everything on the first four tabs is read-only and local: no packets are sent and " +
                            "nothing leaves the device. The Tools tab sends traffic only when you press a button, " +
                            "and the external-address probe is off until you switch it on.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }

        item {
            SectionCard("What Android will not tell an app") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (line in LIMITATIONS) {
                        Text("• $line", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        item {
            SectionCard("Glossary") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    for ((term, meaning) in GLOSSARY) {
                        Column {
                            Text(term, style = MaterialTheme.typography.titleSmall)
                            Text(
                                meaning,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        item { Text("", modifier = Modifier.padding(bottom = 16.dp)) }
    }
}

private val LIMITATIONS = listOf(
    "Hardware MAC addresses: hidden since Android 6. NetworkInterface.getHardwareAddress() returns null.",
    "/proc/net/* : unreadable by normal apps since Android 10, so no raw route, neighbour or socket tables.",
    "Raw sockets: not permitted, so there is no ping, no traceroute and no DHCP packet capture.",
    "Address flags and scopes: available from Android 10 (API 29). Exact preferred/valid lifetimes are not — " +
        "LinkAddress.getExpirationTime() is a system API, so only the DEPRECATED/PERMANENT flags survive.",
    "SSID and BSSID: hidden unless location permission is granted and location services are on.",
    "Neighbour cache, RA contents and the DHCPv4 packet exchange are not exposed in any public API.",
)
