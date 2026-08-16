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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.ipv6info.netinfo.data.NetworkInfo
import dev.ipv6info.netinfo.data.RouteEntry
import dev.ipv6info.netinfo.data.SimInfo
import dev.ipv6info.netinfo.data.Snapshot
import dev.ipv6info.netinfo.data.StackType
import dev.ipv6info.netinfo.ui.components.Badge
import dev.ipv6info.netinfo.ui.components.InfoRow
import dev.ipv6info.netinfo.ui.components.SectionCard
import dev.ipv6info.netinfo.ui.theme.LocalStatusColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NetworksScreen(snapshot: Snapshot, contentPadding: PaddingValues, simBar: @Composable () -> Unit) {
    val status = LocalStatusColors.current
    LazyColumn(
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(horizontal = 16.dp),
    ) {
        item { simBar() }

        val sims = snapshot.sims
        if (sims.isNotEmpty()) {
            items(sims.size, key = { "sim-${sims[it].subscriptionId}" }) { index ->
                SimCard(sims[index], status.good, status.warn, status.neutral)
            }
            if (sims.size > 1) {
                item {
                    Text(
                        "Each SIM keeps its own set of bearers. The SIM that is not carrying data " +
                            "normally still holds an IMS bearer up for VoLTE, and that bearer has its own " +
                            "IPv6 address — which is why an address appears to belong to the \"wrong\" SIM. " +
                            "Switching the data SIM tears down the internet bearer on the old one, so that " +
                            "address disappears while the IMS one stays.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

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

        if (snapshot.telephony?.permissionGranted == false) {
            item {
                Text(
                    "Grant the phone permission to see per-SIM details; without it Android reports only " +
                        "the default subscription, which on a dual-SIM device is usually the voice SIM " +
                        "rather than the data one.",
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalStatusColors.current.warn,
                )
            }
        }

        item { Text("", modifier = Modifier.padding(bottom = 16.dp)) }
    }
}

/**
 * A VPN publishes its whole split-tunnel table — a few hundred routes. Rendering them all
 * inside one lazy item is what makes this screen stutter, so only a handful are composed
 * until asked.
 */
@Composable
private fun RouteList(routes: List<RouteEntry>) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val shown = remember(routes, expanded) {
        if (expanded) routes else routes.sortedByDescending { it.isDefault }.take(COLLAPSED_ROUTES)
    }
    val lines = remember(shown) { shown.map(::routeLine) }

    Text("Routes (${routes.size})", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
    for (line in lines) {
        Text(line, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
    }
    if (routes.size > COLLAPSED_ROUTES) {
        TextButton(onClick = { expanded = !expanded }, contentPadding = PaddingValues(0.dp)) {
            Text(if (expanded) "Show fewer" else "Show all ${routes.size} routes")
        }
    }
}

private const val COLLAPSED_ROUTES = 6

private fun routeLine(r: RouteEntry): String = buildString {
    append(r.destination)
    append(" via ")
    append(r.gateway ?: "on-link")
    r.interfaceName?.let { append(" dev $it") }
    r.type?.takeIf { it != "unicast" }?.let { append(" [$it]") }
    if (r.isDefault) append("  ← default")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SimCard(
    sim: SimInfo,
    good: androidx.compose.ui.graphics.Color,
    warn: androidx.compose.ui.graphics.Color,
    neutral: androidx.compose.ui.graphics.Color,
) {
    SectionCard(
        title = sim.label,
        subtitle = "subscription ${sim.subscriptionId}",
        trailing = {
            if (sim.isDefaultData) Badge("DATA", good)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (sim.isDefaultVoice) Badge("VOICE", neutral)
                if (sim.isDefaultSms) Badge("SMS", neutral)
                if (sim.isEmbedded) Badge("eSIM", neutral)
                if (sim.roaming == true) Badge("ROAMING", warn)
            }
            InfoRow("Slot", if (sim.slotIndex >= 0) "${sim.slotIndex + 1}" else null)
            InfoRow("Carrier", sim.carrierName)
            InfoRow("Registered on", sim.networkOperatorName)
            InfoRow("MCC/MNC", sim.mccMnc, mono = true)
            InfoRow("Country", sim.countryIso?.uppercase())
            InfoRow("Data network", sim.dataNetworkType ?: "needs phone permission")
        }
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
        subtitle = buildList {
            add("netId ${net.key}")
            net.purposes.takeIf { it.isNotEmpty() }?.let { add("for ${it.joinToString(", ")}") }
        }.joinToString(" · "),
        copyText = net.dnsServers.joinToString("\n").ifEmpty { net.label },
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
                for (p in net.purposes) Badge(p.uppercase(), if (p == "internet") good else neutral)
            }
            InfoRow("SIM", net.simLabel, copyable = false)
            if (net.subscriptionIsGuess) {
                Text(
                    "SIM attribution is inferred: NetworkCapabilities.getSubscriptionIds() needs " +
                        "Android 12, so below that only the data SIM's internet bearer can be identified.",
                    style = MaterialTheme.typography.bodySmall,
                    color = warn,
                )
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
                RouteList(net.routes)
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
