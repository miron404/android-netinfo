package dev.ipv6info.netinfo.ui.screens

import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.ipv6info.netinfo.data.AddressEntry
import dev.ipv6info.netinfo.ip.AddressFlags
import dev.ipv6info.netinfo.ip.Confidence
import dev.ipv6info.netinfo.ip.IidKind
import dev.ipv6info.netinfo.ip.Stability
import dev.ipv6info.netinfo.ui.components.Badge
import dev.ipv6info.netinfo.ui.components.InfoRow
import dev.ipv6info.netinfo.ui.components.SectionCard
import dev.ipv6info.netinfo.ui.components.classLabel
import dev.ipv6info.netinfo.ui.components.colorFor
import dev.ipv6info.netinfo.ui.components.copyToClipboard
import dev.ipv6info.netinfo.ui.components.stabilityLabel
import dev.ipv6info.netinfo.ui.theme.LocalStatusColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddressDetailScreen(entry: AddressEntry, contentPadding: PaddingValues) {
    val context = LocalContext.current
    val a = entry.analysis
    val status = LocalStatusColors.current

    LazyColumn(
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(horizontal = 16.dp),
    ) {
        item {
            SectionCard(
                title = "Address",
                subtitle = "tap to copy",
                modifier = Modifier.clickable {
                    copyToClipboard(context, "address", "${entry.text}/${entry.prefixLength}")
                },
            ) {
                Column {
                    InfoRow("Canonical", a.canonical, mono = true)
                    InfoRow("Prefix length", "/${entry.prefixLength}")
                    InfoRow("Network", a.networkPrefix, mono = true)
                    InfoRow("Expanded", a.expanded, mono = true)
                    InfoRow("Interface", entry.interfaceName, mono = true)
                    InfoRow("Reverse DNS", a.reversePointer, mono = true)
                    if (entry.scopeId != 0) InfoRow("Zone index", "%${entry.scopeId}")
                }
            }
        }

        item {
            SectionCard("Classification", subtitle = a.allocation.reference) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Badge(classLabel(a.addressClass), colorFor(a.addressClass))
                        if (a.allocation.deprecated) Badge("DEPRECATED PREFIX", status.warn)
                    }
                    InfoRow("Allocation", a.allocation.name)
                    InfoRow("Registry prefix", a.allocation.prefix, mono = true)
                    InfoRow("Reference", a.allocation.reference)
                    InfoRow("Embedded IPv4", a.embeddedIpv4, mono = true)
                }
            }
        }

        if (entry.isV6 && a.stability != Stability.NOT_APPLICABLE) {
            item {
                SectionCard(
                    "Stability",
                    subtitle = when (a.stabilityConfidence) {
                        Confidence.AUTHORITATIVE -> "from kernel flags"
                        Confidence.LIKELY -> "inferred — kernel flags unavailable or silent"
                        Confidence.GUESS -> "guess from the bit pattern only"
                    },
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Badge(stabilityLabel(a.stability), colorFor(a.stability))
                        Text(stabilityExplanation(a.stability), style = MaterialTheme.typography.bodySmall)
                        InfoRow("Currently", lifetimeState(entry.flags))
                        Text(
                            "Android does not expose the preferred/valid timers to apps — " +
                                "LinkAddress.getExpirationTime() is a system API — so the kernel flags above " +
                                "are the only lifetime information available.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        a.iid?.let { iid ->
            item {
                SectionCard("Interface identifier", subtitle = "lower 64 bits") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        InfoRow("Raw", iid.hex.chunked(4).joinToString(":"), mono = true)
                        InfoRow("Kind", iidLabel(iid.kind))
                        InfoRow("u/l bit", if (iid.universalBit) "1 — universal (globally unique)" else "0 — local")
                        InfoRow("Derived MAC", iid.derivedMac, mono = true)
                        InfoRow("Embedded IPv4", iid.embeddedIpv4, mono = true)
                    }
                }
            }
        }

        a.multicast?.let { m ->
            item {
                SectionCard("Multicast", subtitle = m.wellKnownName ?: "group address") {
                    Column {
                        InfoRow("Scope", m.scope)
                        InfoRow("Transient (T)", if (m.transient) "1 — dynamically assigned" else "0 — IANA well-known")
                        InfoRow("Prefix-based (P)", if (m.prefixBased) "1 — RFC 3306" else "0")
                        InfoRow("Embedded RP (R)", if (m.embeddedRp) "1 — RFC 3956" else "0")
                    }
                }
            }
        }

        entry.flags?.let { flags ->
            item {
                SectionCard("Kernel flags", subtitle = "IFA_F_* — 0x${Integer.toHexString(flags)}") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val names = AddressFlags.names(flags)
                        if (names.isEmpty()) {
                            Text("No flags set.", style = MaterialTheme.typography.bodySmall)
                        }
                        for (name in names) {
                            Column {
                                Text(name, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    AddressFlags.explain(name),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        entry.rtScope?.let { InfoRow("Route scope", AddressFlags.scopeName(it)) }
                    }
                }
            }
        }

        if (a.notes.isNotEmpty()) {
            item {
                SectionCard("Notes") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (note in a.notes) {
                            Text(
                                "• ${note.text}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorFor(note.severity),
                            )
                        }
                    }
                }
            }
        }

        item { Text("", modifier = Modifier.padding(bottom = 16.dp)) }
    }
}

private fun stabilityExplanation(stability: Stability) = when (stability) {
    Stability.STABLE ->
        "A stable, semantically opaque identifier (RFC 7217). It looks random but is a hash of the " +
            "prefix, the interface and a device-local secret, so it stays the same as long as you are on " +
            "this network and changes completely on another one. This is the address inbound connections " +
            "and listening sockets use."
    Stability.TEMPORARY ->
        "A temporary privacy address (RFC 8981). The kernel generates a new one roughly once a day and " +
            "deprecates the old one; outbound connections prefer it so remote servers cannot correlate you " +
            "over time."
    Stability.MAC_DERIVED ->
        "Derived from the interface's hardware address via modified EUI-64. Stable, but it carries the MAC " +
            "into every packet and follows the device across networks."
    Stability.STATIC ->
        "No lifetime attached, so it was configured rather than learned from a Router Advertisement."
    Stability.UNKNOWN -> "Not enough information to tell — Android exposes address flags only from API 29."
    Stability.NOT_APPLICABLE -> ""
}

private fun iidLabel(kind: IidKind) = when (kind) {
    IidKind.EUI64_UNIVERSAL -> "Modified EUI-64 from a universal MAC (RFC 4291 App. A)"
    IidKind.EUI64_LOCAL -> "Modified EUI-64 from a local/randomised MAC"
    IidKind.ISATAP -> "ISATAP (RFC 5214)"
    IidKind.LOW_ORDER -> "Low-order value — manually configured"
    IidKind.EMBEDDED_IPV4 -> "Embedded IPv4"
    IidKind.SUBNET_ROUTER_ANYCAST -> "Subnet-router anycast (all zeros)"
    IidKind.RESERVED_ANYCAST -> "Reserved subnet anycast (RFC 2526)"
    IidKind.PSEUDO_RANDOM -> "Pseudo-random / opaque"
    IidKind.NOT_APPLICABLE -> "—"
}

/** The most the kernel flags can say about where the address is in its lifetime. */
private fun lifetimeState(flags: Int?): String = when {
    flags == null -> "unknown — address flags need Android 10"
    flags and AddressFlags.TENTATIVE != 0 -> "tentative, DAD in progress"
    flags and AddressFlags.DEPRECATED != 0 -> "deprecated — past its preferred lifetime"
    flags and AddressFlags.PERMANENT != 0 -> "permanent — no lifetime attached"
    else -> "preferred — inside its preferred lifetime"
}
