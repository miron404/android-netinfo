package dev.ipv6info.netinfo.data

import dev.ipv6info.netinfo.ip.AddressFlags
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Renders a [Snapshot] as plain text for sharing into a bug report or a chat. */
object Report {

    fun render(snapshot: Snapshot): String = buildString {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date(snapshot.capturedAt))
        appendLine("ipv6-info snapshot — $stamp")
        appendLine("=".repeat(64))
        appendLine()

        appendLine("## Autoconfiguration")
        for (f in snapshot.autoconf.findings) {
            appendLine("[${f.level}] ${f.title}: ${f.detail}")
        }
        appendLine()

        appendLine("## Networks (${snapshot.networks.size})")
        for (n in snapshot.networks) {
            appendLine("- ${n.label}${if (n.isDefault) "  [default]" else ""}")
            appendLine("    stack        : ${n.stackType}")
            appendLine("    transports   : ${n.transports.joinToString(", ").ifEmpty { "-" }}")
            appendLine("    capabilities : ${n.capabilities.joinToString(", ").ifEmpty { "-" }}")
            appendLine("    mtu          : ${n.mtu}")
            appendLine("    dns          : ${n.dnsServers.joinToString(", ").ifEmpty { "-" }}")
            if (n.privateDnsActive) appendLine("    private dns  : ${n.privateDnsServer ?: "opportunistic"}")
            if (n.domains != null) appendLine("    domains      : ${n.domains}")
            if (n.nat64Prefix != null) appendLine("    nat64        : ${n.nat64Prefix}")
            if (n.httpProxy != null) appendLine("    proxy        : ${n.httpProxy}")
            if (n.signalStrength != null) appendLine("    signal       : ${n.signalStrength} dBm")
            appendLine("    bandwidth    : ${n.downstreamKbps} / ${n.upstreamKbps} kbps (down/up)")
            for (r in n.routes) {
                appendLine("    route        : ${r.destination} via ${r.gateway ?: "on-link"} dev ${r.interfaceName ?: "-"}" +
                    (if (r.isDefault) " [default]" else "") + (r.mtu?.let { " mtu $it" } ?: ""))
            }
            appendLine()
        }

        appendLine("## Interfaces (${snapshot.interfaces.size})")
        for (i in snapshot.interfaces) {
            appendLine("- ${i.name} (${i.displayName}) index=${i.index} mtu=${i.mtu} " +
                "up=${i.isUp} loopback=${i.isLoopback} p2p=${i.isPointToPoint} multicast=${i.supportsMulticast}")
            if (i.hardwareAddress != null) appendLine("    hwaddr: ${i.hardwareAddress}")
            if (i.networkLabel != null) appendLine("    network: ${i.networkLabel}")
            for (a in i.addresses) appendLine(renderAddress(a))
            appendLine()
        }

        snapshot.dhcpV4?.let { d ->
            appendLine("## DHCPv4 lease (WifiManager.getDhcpInfo)")
            appendLine("    address : ${d.ipAddress}/${d.prefixLength}")
            appendLine("    netmask : ${d.netmask}")
            appendLine("    gateway : ${d.gateway}")
            appendLine("    server  : ${d.serverAddress}")
            appendLine("    dns     : ${d.dns1}, ${d.dns2}")
            appendLine("    lease   : ${d.leaseDurationSeconds} s")
            appendLine()
        }

        snapshot.wifi?.let { w ->
            appendLine("## Wi-Fi")
            appendLine("    ssid    : ${w.ssid ?: "(hidden — needs location permission)"}")
            appendLine("    bssid   : ${w.bssid ?: "(hidden)"}")
            appendLine("    band    : ${w.band} ${w.frequencyMhz} MHz, channel ${w.channel ?: "?"}")
            appendLine("    rssi    : ${w.rssiDbm} dBm, link ${w.linkSpeedMbps} Mbps")
            if (w.standard != null) appendLine("    standard: ${w.standard}")
            appendLine()
        }

        snapshot.telephony?.let { t ->
            appendLine("## Cellular")
            appendLine("    operator: ${t.operatorName ?: "-"}")
            appendLine("    sim     : ${t.simOperator ?: "-"}")
            appendLine("    type    : ${t.dataNetworkType ?: "(needs phone permission)"}")
            appendLine("    roaming : ${t.roaming ?: "-"}")
            appendLine()
        }

        if (snapshot.warnings.isNotEmpty()) {
            appendLine("## Notes")
            snapshot.warnings.forEach { appendLine("    - $it") }
        }
    }

    private fun renderAddress(a: AddressEntry): String = buildString {
        append("    ${a.text}/${a.prefixLength}")
        append("  ${a.analysis.allocation.name}")
        if (a.isV6) append("  stability=${a.analysis.stability}")
        a.flags?.let { f ->
            val names = AddressFlags.names(f)
            if (names.isNotEmpty()) append("  flags=${names.joinToString("|")}")
        }
        a.rtScope?.let { append("  scope=${AddressFlags.scopeName(it)}") }
        a.analysis.iid?.let { append("  iid=${it.kind}") }
    }
}
