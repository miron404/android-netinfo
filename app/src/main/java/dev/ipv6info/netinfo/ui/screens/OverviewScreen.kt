package dev.ipv6info.netinfo.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.ipv6info.netinfo.data.Snapshot
import dev.ipv6info.netinfo.data.StackType
import dev.ipv6info.netinfo.ip.AddressClass
import dev.ipv6info.netinfo.ip.Stability
import dev.ipv6info.netinfo.ui.components.AddressCard
import dev.ipv6info.netinfo.ui.components.Badge
import dev.ipv6info.netinfo.ui.components.InfoRow
import dev.ipv6info.netinfo.ui.components.SectionCard
import dev.ipv6info.netinfo.ui.components.colorFor
import dev.ipv6info.netinfo.ui.theme.LocalStatusColors

@Composable
fun OverviewScreen(
    snapshot: Snapshot,
    contentPadding: PaddingValues,
    simBar: @Composable () -> Unit,
    onAddressClick: (String) -> Unit,
) {
    val status = LocalStatusColors.current
    val active = snapshot.activeNetwork
    val v6 = snapshot.allAddresses.filter {
        it.isV6 && (it.analysis.addressClass == AddressClass.GLOBAL || it.analysis.addressClass == AddressClass.PRIVATE)
    }
    val globals = v6.filter { it.analysis.addressClass == AddressClass.GLOBAL }

    LazyColumn(
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(horizontal = 16.dp),
    ) {
        item { simBar() }
        item {
            val headline = when {
                globals.isNotEmpty() -> "IPv6 is up"
                v6.isNotEmpty() -> "IPv6 is local only"
                else -> "No IPv6"
            }
            val tone = when {
                globals.isNotEmpty() -> status.good
                v6.isNotEmpty() -> status.warn
                else -> status.bad
            }
            Card(
                Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = tone.copy(alpha = 0.12f)),
            ) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(headline, style = MaterialTheme.typography.headlineSmall, color = tone, fontWeight = FontWeight.Bold)
                    Text(
                        when (active?.stackType) {
                            StackType.DUAL_STACK -> "Dual-stack on ${active.label}"
                            StackType.V6_ONLY -> "IPv6-only on ${active.label}" +
                                if (active.nat64Prefix != null) " with NAT64" else ""
                            StackType.V4_ONLY -> "IPv4-only on ${active.label}"
                            StackType.NONE, null -> "No default network with addresses"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Badge("${globals.size} global", colorFor(AddressClass.GLOBAL))
                        Badge(
                            "${v6.count { it.analysis.stability == Stability.TEMPORARY }} temporary",
                            colorFor(Stability.TEMPORARY),
                        )
                        if (active?.isValidated == true) Badge("VALIDATED", status.good)
                        if (active?.isMetered == true) Badge("METERED", status.warn)
                    }
                }
            }
        }

        item {
            SectionCard("What autoconfiguration says", subtitle = "SLAAC, RA and DHCP state") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (f in snapshot.autoconf.findings) {
                        Column {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Badge(f.level.name, colorFor(f.level))
                                Text(f.title, style = MaterialTheme.typography.titleSmall)
                            }
                            Text(
                                f.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                }
            }
        }

        if (active != null) {
            item {
                SectionCard(
                    "Active network",
                    subtitle = active.label,
                    copyText = buildString {
                        appendLine(active.label)
                        appendLine("interface: ${active.interfaceName ?: "-"}")
                        appendLine("dns: ${active.dnsServers.joinToString(", ").ifEmpty { "-" }}")
                        appendLine("routes: " + active.routes.filter { it.isDefault }
                            .joinToString("; ") { "${it.destination} via ${it.gateway ?: "on-link"}" })
                    },
                ) {
                    Column {
                        InfoRow("Transports", active.transports.joinToString(", ").ifEmpty { "—" })
                        InfoRow("Interface", active.interfaceName, mono = true)
                        InfoRow("MTU", active.mtu.takeIf { it > 0 }?.toString())
                        InfoRow("DNS", active.dnsServers.joinToString("\n").ifEmpty { "—" }, mono = true)
                        InfoRow(
                            "Private DNS",
                            if (active.privateDnsActive) (active.privateDnsServer ?: "opportunistic (strict off)") else "off",
                        )
                        InfoRow("Search domains", active.domains)
                        InfoRow("NAT64 prefix", active.nat64Prefix, mono = true)
                        InfoRow("HTTP proxy", active.httpProxy, mono = true)
                        InfoRow(
                            "Default routes",
                            active.routes.filter { it.isDefault }
                                .joinToString("\n") { "${it.destination} via ${it.gateway ?: "on-link"}" }
                                .ifEmpty { "none" },
                            mono = true,
                        )
                    }
                }
            }
        }

        if (globals.isNotEmpty()) {
            item {
                Text(
                    "Global IPv6 addresses",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            items(globals, key = { it.id }) { entry ->
                AddressCard(entry) { onAddressClick(entry.id) }
            }
        }

        if (snapshot.warnings.isNotEmpty()) {
            item {
                SectionCard("Limits of what an app can see") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (w in snapshot.warnings.distinct()) {
                            Text("• $w", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        item {
            Text(
                "Captured ${java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date(snapshot.capturedAt))}",
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
    }
}
