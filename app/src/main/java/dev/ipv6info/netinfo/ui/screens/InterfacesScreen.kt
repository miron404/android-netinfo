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
import androidx.compose.ui.unit.dp
import dev.ipv6info.netinfo.data.InterfaceInfo
import dev.ipv6info.netinfo.data.Snapshot
import dev.ipv6info.netinfo.ui.components.AddressCard
import dev.ipv6info.netinfo.ui.components.Badge
import dev.ipv6info.netinfo.ui.components.InfoRow
import dev.ipv6info.netinfo.ui.components.SectionCard
import dev.ipv6info.netinfo.ui.theme.LocalStatusColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InterfacesScreen(
    snapshot: Snapshot,
    contentPadding: PaddingValues,
    simBar: @Composable () -> Unit,
    onAddressClick: (String) -> Unit,
) {
    val status = LocalStatusColors.current
    LazyColumn(
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(horizontal = 16.dp),
    ) {
        item { simBar() }
        item {
            Text(
                "Every interface the kernel exposes. Addresses shown with kernel flags come from " +
                    "Android's LinkProperties; the rest are read straight off the interface.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        for (iface in snapshot.interfaces) {
            item(key = "iface-${iface.name}") {
                SectionCard(
                    title = iface.name,
                    subtitle = describe(iface),
                    trailing = {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Badge(if (iface.isUp) "UP" else "DOWN", if (iface.isUp) status.good else status.neutral)
                        }
                    },
                ) {
                    Column {
                        InfoRow("Index", iface.index.takeIf { it >= 0 }?.toString())
                        InfoRow("MTU", iface.mtu.takeIf { it > 0 }?.toString())
                        InfoRow("Hardware addr", iface.hardwareAddress ?: "hidden by Android", mono = true)
                        InfoRow("Android network", iface.networkLabel ?: "not tracked", copyable = false)
                        InfoRow(
                            "Flags",
                            listOfNotNull(
                                if (iface.isLoopback) "loopback" else null,
                                if (iface.isPointToPoint) "point-to-point" else null,
                                if (iface.isVirtual) "virtual" else null,
                                if (iface.supportsMulticast) "multicast" else null,
                            ).joinToString(", ").ifEmpty { "—" },
                        )
                        InfoRow("Addresses", "${iface.v6Count} IPv6 · ${iface.v4Count} IPv4")
                        val hint = interfaceHint(iface.name)
                        if (hint != null) {
                            Text(
                                hint,
                                style = MaterialTheme.typography.bodySmall,
                                color = status.accent,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                }
            }
            items(iface.addresses.size, key = { "addr-${iface.name}-$it" }) { index ->
                val entry = iface.addresses[index]
                AddressCard(entry, modifier = Modifier.padding(start = 12.dp)) { onAddressClick(entry.id) }
            }
        }
        item { Text("", modifier = Modifier.padding(bottom = 16.dp)) }
    }
}

private fun describe(iface: InterfaceInfo): String = buildString {
    append(iface.displayName)
    if (iface.networkLabel != null) append(" · ${iface.networkLabel}")
}

/** Names that mean something specific on Android, and are worth explaining once. */
private fun interfaceHint(name: String): String? = when {
    name.startsWith("v4-") ->
        "CLAT interface: the 464XLAT translator that fakes IPv4 for apps on an IPv6-only network (RFC 6877)."
    name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("pdp") ->
        "Cellular data interface (one per PDN/APN)."
    name.startsWith("tun") || name.startsWith("ppp") ->
        "VPN or tunnel interface."
    name.startsWith("wlan") -> "Wi-Fi interface."
    name.startsWith("ap") -> "Wi-Fi hotspot (tethering) interface."
    name == "lo" -> "Loopback."
    name.startsWith("dummy") -> "Kernel dummy interface."
    else -> null
}
