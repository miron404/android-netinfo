package dev.ipv6info.netinfo.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.ipv6info.netinfo.data.NetworkInfo
import dev.ipv6info.netinfo.data.Snapshot
import dev.ipv6info.netinfo.data.StackType
import dev.ipv6info.netinfo.ui.components.Badge
import dev.ipv6info.netinfo.ui.components.InfoRow
import dev.ipv6info.netinfo.ui.components.SectionCard
import dev.ipv6info.netinfo.ui.theme.LocalStatusColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NetworksScreen(snapshot: Snapshot, contentPadding: PaddingValues) {
    val status = LocalStatusColors.current
    LazyColumn(
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(horizontal = 16.dp),
    ) {
        if (snapshot.networks.isEmpty()) {
            item {
                Text(
                    "No networks reported. ACCESS_NETWORK_STATE may be denied, or the device is offline.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
        }
        items(snapshot.networks.size, key = { snapshot.networks[it].key }) { index ->
            NetworkCard(snapshot.networks[index], status.good, status.warn, status.neutral)
        }

        snapshot.wifi?.let { wifi ->
            item {
                SectionCard("Wi-Fi", subtitle = wifi.ssid ?: "SSID hidden") {
                    Column {
                        InfoRow("SSID", wifi.ssid ?: "needs location permission")
                        InfoRow("BSSID", wifi.bssid ?: "needs location permission", mono = true)
                        InfoRow("Band", "${wifi.band} · ${wifi.frequencyMhz} MHz" + (wifi.channel?.let { " · ch $it" } ?: ""))
                        InfoRow("Standard", wifi.standard)
                        InfoRow("RSSI", "${wifi.rssiDbm} dBm")
                        InfoRow(
                            "Link speed",
                            listOfNotNull(
                                wifi.linkSpeedMbps.takeIf { it > 0 }?.let { "$it Mbps" },
                                wifi.txLinkSpeedMbps?.takeIf { it > 0 }?.let { "tx $it" },
                                wifi.rxLinkSpeedMbps?.takeIf { it > 0 }?.let { "rx $it" },
                            ).joinToString(" · ").ifEmpty { "—" },
                        )
                        InfoRow("Hidden network", if (wifi.hidden) "yes" else "no")
                        Text(
                            wifi.macRandomisationNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }
        }

        snapshot.telephony?.let { tel ->
            item {
                SectionCard("Cellular", subtitle = tel.operatorName ?: "no operator name") {
                    Column {
                        InfoRow("Operator", tel.operatorName)
                        InfoRow("SIM MCC/MNC", tel.simOperator, mono = true)
                        InfoRow("Data network", tel.dataNetworkType ?: "needs phone permission")
                        InfoRow("Roaming", tel.roaming?.let { if (it) "yes" else "no" })
                    }
                }
            }
        }

        item { Text("", modifier = Modifier.padding(bottom = 16.dp)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NetworkCard(
    net: NetworkInfo,
    good: androidx.compose.ui.graphics.Color,
    warn: androidx.compose.ui.graphics.Color,
    neutral: androidx.compose.ui.graphics.Color,
) {
    SectionCard(
        title = net.label,
        subtitle = "netId ${net.key}",
        trailing = {
            if (net.isDefault) Badge("DEFAULT", good)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Badge(
                    when (net.stackType) {
                        StackType.DUAL_STACK -> "DUAL-STACK"
                        StackType.V6_ONLY -> "IPv6-ONLY"
                        StackType.V4_ONLY -> "IPv4-ONLY"
                        StackType.NONE -> "NO ADDRESSES"
                    },
                    when (net.stackType) {
                        StackType.DUAL_STACK, StackType.V6_ONLY -> good
                        StackType.V4_ONLY -> warn
                        StackType.NONE -> neutral
                    },
                )
                if (net.isValidated) Badge("VALIDATED", good)
                if (net.isCaptivePortal) Badge("CAPTIVE PORTAL", warn)
                if (net.isMetered) Badge("METERED", warn)
                if (net.isVpn) Badge("VPN", neutral)
            }
            InfoRow("Interface", net.interfaceName, mono = true)
            InfoRow("MTU", net.mtu.takeIf { it > 0 }?.toString())
            InfoRow("Transports", net.transports.joinToString(", ").ifEmpty { "—" })
            InfoRow(
                "Bandwidth",
                if (net.downstreamKbps > 0 || net.upstreamKbps > 0) {
                    "${net.downstreamKbps} kbps down · ${net.upstreamKbps} kbps up (estimate)"
                } else {
                    null
                },
            )
            InfoRow("Signal", net.signalStrength?.let { "$it dBm" })
            InfoRow("DNS servers", net.dnsServers.joinToString("\n").ifEmpty { "—" }, mono = true)
            InfoRow(
                "Private DNS",
                if (net.privateDnsActive) (net.privateDnsServer ?: "opportunistic") else "off",
            )
            InfoRow("Search domains", net.domains)
            InfoRow("NAT64", net.nat64Prefix, mono = true)
            InfoRow("Proxy", net.httpProxy, mono = true)

            if (net.routes.isNotEmpty()) {
                Text("Routes", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
                for (r in net.routes) {
                    Text(
                        buildString {
                            append(r.destination)
                            append(" via ")
                            append(r.gateway ?: "on-link")
                            r.interfaceName?.let { append(" dev $it") }
                            r.type?.takeIf { it != "unicast" }?.let { append(" [$it]") }
                            r.mtu?.let { append(" mtu $it") }
                            if (r.isDefault) append("  ← default")
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    )
                }
            }

            if (net.capabilities.isNotEmpty()) {
                Text("Capabilities", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (c in net.capabilities) Badge(c, neutral)
                }
            }
        }
    }
}
