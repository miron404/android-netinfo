package dev.ipv6info.netinfo.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.ipv6info.netinfo.data.Snapshot
import dev.ipv6info.netinfo.ui.components.Badge
import dev.ipv6info.netinfo.ui.components.InfoRow
import dev.ipv6info.netinfo.ui.components.SectionCard
import dev.ipv6info.netinfo.ui.components.colorFor

/**
 * Where the addresses came from. IPv4 has a real DHCP lease to show; IPv6 on Android
 * never does, and explaining that clearly is half the point of this screen.
 */
@Composable
fun DhcpScreen(snapshot: Snapshot, contentPadding: PaddingValues) {
    val autoconf = snapshot.autoconf
    LazyColumn(
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(horizontal = 16.dp),
    ) {
        item {
            SectionCard("IPv6: SLAAC only", subtitle = "no DHCPv6 client exists on Android") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Android has never implemented a DHCPv6 client. There is no IA_NA address assignment " +
                            "and no DHCPv6 option processing at all, on any version. Every IPv6 address on this " +
                            "device was formed locally from a prefix advertised in a Router Advertisement " +
                            "(SLAAC, RFC 4862), and IPv6 DNS servers came from the RA's RDNSS option (RFC 8106).",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        "Practical consequence: on a network that only hands out addresses via DHCPv6 " +
                            "(the M flag set, no autonomous prefix), an Android device gets no IPv6 address at all.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            SectionCard("Evidence from this device", subtitle = "what the RA produced") {
                Column {
                    InfoRow(
                        "SLAAC prefixes",
                        autoconf.slaacPrefixes.joinToString("\n").ifEmpty { "none" },
                        mono = true,
                    )
                    InfoRow(
                        "Default router",
                        autoconf.routerLinkLocal.joinToString("\n").ifEmpty { "none" },
                        mono = true,
                    )
                    InfoRow(
                        "RDNSS (IPv6 DNS)",
                        autoconf.rdnssServers.joinToString("\n").ifEmpty { "none advertised" },
                        mono = true,
                    )
                    InfoRow(
                        "NAT64 prefix",
                        autoconf.nat64Prefixes.joinToString("\n").ifEmpty { "none" },
                        mono = true,
                    )
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (autoconf.hasStableAddresses) {
                            Badge("STABLE (RFC 7217)", colorFor(dev.ipv6info.netinfo.ip.Stability.STABLE))
                        }
                        if (autoconf.hasTemporaryAddresses) {
                            Badge("TEMPORARY (RFC 8981)", colorFor(dev.ipv6info.netinfo.ip.Stability.TEMPORARY))
                        }
                        if (autoconf.hasEui64Addresses) {
                            Badge("EUI-64", colorFor(dev.ipv6info.netinfo.ip.Stability.MAC_DERIVED))
                        }
                    }
                }
            }
        }

        val dhcp = snapshot.dhcpV4
        item {
            SectionCard(
                "IPv4: DHCP lease",
                subtitle = if (dhcp == null) "no lease reported" else "via WifiManager.getDhcpInfo()",
            ) {
                if (dhcp == null) {
                    Text(
                        "Android only exposes a DHCPv4 lease for Wi-Fi, through a long-deprecated API. " +
                            "On cellular there is no DHCP at all — the address arrives in the PDP context " +
                            "setup, so there is nothing to show.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    Column {
                        InfoRow("Address", "${dhcp.ipAddress}/${dhcp.prefixLength}", mono = true)
                        InfoRow("Netmask", dhcp.netmask, mono = true)
                        InfoRow("Gateway", dhcp.gateway, mono = true)
                        InfoRow("DHCP server", dhcp.serverAddress, mono = true)
                        InfoRow("DNS", "${dhcp.dns1}, ${dhcp.dns2}", mono = true)
                        InfoRow(
                            "Lease time",
                            "${dhcp.leaseDurationSeconds} s (${dhcp.leaseDurationSeconds / 3600} h)",
                        )
                        Text(
                            "getDhcpInfo() reports the values the last lease was negotiated with; it does not " +
                                "track how much of the lease is left, and it has no equivalent for other transports.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }
        }

        item {
            SectionCard("Address lifetimes", subtitle = "Android 12+ reports these per address") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val withLifetimes = snapshot.allAddresses.filter {
                        it.isV6 && it.expirationTime != null && it.expirationTime > 0
                    }
                    if (withLifetimes.isEmpty()) {
                        Text(
                            "No lifetimes available. LinkAddress.getExpirationTime() needs Android 12 (API 31); " +
                                "below that the kernel's valid/preferred timers are not exposed to apps.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    } else {
                        for (a in withLifetimes) {
                            Text(
                                "${a.text}/${a.prefixLength}",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            )
                            InfoRow("  preferred", remaining(a.deprecationTime))
                            InfoRow("  valid", remaining(a.expirationTime))
                        }
                    }
                }
            }
        }

        item { Text("", modifier = Modifier.padding(bottom = 16.dp)) }
    }
}

private fun remaining(time: Long?): String {
    if (time == null || time <= 0) return "—"
    val s = (time - System.currentTimeMillis()) / 1000
    if (s < 0) return "expired"
    return when {
        s < 3600 -> "${s / 60} min left"
        s < 86400 -> "${s / 3600} h ${(s % 3600) / 60} min left"
        else -> "${s / 86400} d ${(s % 86400) / 3600} h left"
    }
}
