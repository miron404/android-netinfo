package dev.ipv6info.netinfo.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import androidx.core.content.ContextCompat
import dev.ipv6info.netinfo.ip.IpText
import dev.ipv6info.netinfo.ip.Nat64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL

data class ProbeLine(val label: String, val value: String, val level: Level = Level.INFO)

data class ProbeResult(
    val title: String,
    val summary: String,
    val level: Level,
    val lines: List<ProbeLine> = emptyList(),
)

/**
 * Active probes. Everything here sends packets, so each probe is started explicitly by the
 * user; nothing runs on its own. Probes that leave the local network are marked as such
 * in the UI before they are allowed to run.
 */
class Diagnostics(private val context: Context) {

    private val connectivity: ConnectivityManager? =
        ContextCompat.getSystemService(context, ConnectivityManager::class.java)

    private fun activeNetwork(): Network? = runCatching { connectivity?.activeNetwork }.getOrNull()

    // ---- RFC 7050: discover a NAT64 prefix through DNS64 ------------------------------------

    /**
     * Resolves `ipv4only.arpa`. That name has A records only; if the resolver hands back AAAA
     * records anyway, a DNS64 server synthesised them and the NAT64 prefix can be read straight
     * out of the answer (RFC 7050 §3, RFC 6052 §2.2).
     */
    suspend fun detectNat64(): ProbeResult = io {
        val net = activeNetwork()
        val answers = runCatching {
            (net?.getAllByName(WKN) ?: InetAddress.getAllByName(WKN)).toList()
        }.getOrElse {
            return@io ProbeResult("NAT64 / DNS64", "Lookup of $WKN failed: ${it.message}", Level.WARN)
        }
        val v6 = answers.filterIsInstance<Inet6Address>()
        val lines = answers.map { ProbeLine(if (it is Inet6Address) "AAAA" else "A", it.hostAddress ?: "?") }
        if (v6.isEmpty()) {
            return@io ProbeResult(
                "NAT64 / DNS64",
                "No synthesised AAAA for $WKN — this network has no DNS64, so IPv4 literals are not translated.",
                Level.OK,
                lines,
            )
        }
        val prefixes = v6.mapNotNull { Nat64.prefixOf(it.address) }.distinct()
        val detail = if (prefixes.isEmpty()) {
            "DNS64 answered with AAAA records, but none embeds 192.0.0.170/171 at an RFC 6052 offset."
        } else {
            "DNS64 is active. NAT64 prefix: ${prefixes.joinToString(", ")}"
        }
        ProbeResult(
            "NAT64 / DNS64",
            detail,
            if (prefixes.isEmpty()) Level.WARN else Level.INFO,
            lines + prefixes.map { ProbeLine("NAT64 prefix", it, Level.INFO) },
        )
    }

    // ---- RFC 6724 source address selection --------------------------------------------------

    /**
     * Asks the kernel which local address it would use to reach each destination, by
     * `connect()`ing an unbound UDP socket. No packet is sent — connect() on UDP only sets
     * the route — so this is a passive question with an authoritative answer.
     */
    suspend fun sourceAddressSelection(): ProbeResult = io {
        val net = activeNetwork()
        val destinations = listOf(
            "2001:4860:4860::8888" to "Google DNS (IPv6, global)",
            "2606:4700:4700::1111" to "Cloudflare DNS (IPv6, global)",
            "fd00::1" to "ULA destination",
            "8.8.8.8" to "Google DNS (IPv4)",
        )
        val lines = destinations.map { (dest, label) ->
            val src = selectedSourceFor(net, dest)
            ProbeLine("$label\n$dest", src ?: "no route", if (src == null) Level.WARN else Level.OK)
        }
        val anyV6 = lines.any { it.value.contains(':') && it.value != "no route" }
        ProbeResult(
            "Source address selection (RFC 6724)",
            if (anyV6) {
                "The kernel picks the source addresses below. A temporary address here means outbound " +
                    "traffic uses privacy addressing."
            } else {
                "No IPv6 source address was selected for any global destination — IPv6 is not usable for outbound traffic."
            },
            if (anyV6) Level.OK else Level.WARN,
            lines,
        )
    }

    private fun selectedSourceFor(net: Network?, destination: String): String? = runCatching {
        DatagramSocket().use { socket ->
            net?.bindSocket(socket)
            socket.connect(InetSocketAddress(InetAddress.getByName(destination), 53))
            val local = socket.localAddress ?: return null
            if (local.isAnyLocalAddress) null else IpText.format(local.address)
        }
    }.getOrNull()

    // ---- dual-stack reachability -------------------------------------------------------------

    /** Resolves a host, then races a TCP handshake over each family and reports both timings. */
    suspend fun dualStackCheck(host: String, port: Int = 443): ProbeResult = io {
        val net = activeNetwork()
        val addresses = runCatching {
            (net?.getAllByName(host) ?: InetAddress.getAllByName(host)).toList()
        }.getOrElse {
            return@io ProbeResult("Reachability: $host", "DNS lookup failed: ${it.message}", Level.ERROR)
        }
        val v6 = addresses.filterIsInstance<Inet6Address>()
        val v4 = addresses.filterIsInstance<Inet4Address>()
        val lines = mutableListOf<ProbeLine>()
        lines += ProbeLine("AAAA records", if (v6.isEmpty()) "none" else v6.joinToString("\n") { it.hostAddress ?: "?" })
        lines += ProbeLine("A records", if (v4.isEmpty()) "none" else v4.joinToString("\n") { it.hostAddress ?: "?" })

        val v6Time = v6.firstOrNull()?.let { tcpConnect(net, it, port) }
        val v4Time = v4.firstOrNull()?.let { tcpConnect(net, it, port) }
        lines += ProbeLine(
            "TCP/$port over IPv6",
            v6Time?.let { if (it >= 0) "connected in $it ms" else "failed" } ?: "no AAAA",
            if (v6Time != null && v6Time >= 0) Level.OK else Level.WARN,
        )
        lines += ProbeLine(
            "TCP/$port over IPv4",
            v4Time?.let { if (it >= 0) "connected in $it ms" else "failed" } ?: "no A",
            if (v4Time != null && v4Time >= 0) Level.OK else Level.WARN,
        )

        val summary = when {
            v6Time != null && v6Time >= 0 && v4Time != null && v4Time >= 0 ->
                "Dual-stack reachable. Happy Eyeballs (RFC 8305) would prefer IPv6 unless it is more than " +
                    "~250 ms slower; here the gap is ${v6Time - v4Time} ms."
            v6Time != null && v6Time >= 0 -> "Reachable over IPv6 only."
            v4Time != null && v4Time >= 0 ->
                "Reachable over IPv4 only. If AAAA records exist but the connection fails, this is broken " +
                    "IPv6 — the worst case, because clients stall before falling back."
            else -> "Not reachable over either family."
        }
        val level = when {
            v6.isNotEmpty() && (v6Time == null || v6Time < 0) -> Level.ERROR
            v6Time != null && v6Time >= 0 -> Level.OK
            else -> Level.WARN
        }
        ProbeResult("Reachability: $host", summary, level, lines)
    }

    private fun tcpConnect(net: Network?, addr: InetAddress, port: Int): Long = runCatching {
        val start = System.nanoTime()
        Socket().use { socket ->
            net?.bindSocket(socket)
            socket.connect(InetSocketAddress(addr, port), CONNECT_TIMEOUT_MS)
        }
        (System.nanoTime() - start) / 1_000_000
    }.getOrElse { -1L }

    // ---- external address ---------------------------------------------------------------------

    /** Opt-in: contacts a third-party echo service to learn the address the Internet sees. */
    suspend fun externalAddress(url: String): ProbeResult = io {
        val net = activeNetwork()
        val body = runCatching {
            val connection = (net?.openConnection(URL(url)) ?: URL(url).openConnection()) as HttpURLConnection
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = CONNECT_TIMEOUT_MS
            connection.requestMethod = "GET"
            connection.setRequestProperty("User-Agent", "ipv6-info/1.0")
            try {
                connection.inputStream.bufferedReader().use { it.readText() }.trim()
            } finally {
                connection.disconnect()
            }
        }.getOrElse {
            return@io ProbeResult(url, "Request failed: ${it.message}", Level.WARN)
        }
        val parsed = IpText.parse(body)
        ProbeResult(
            url,
            if (parsed != null) IpText.format(parsed) else body.take(200),
            if (parsed != null) Level.OK else Level.INFO,
        )
    }

    // ---- reverse DNS ---------------------------------------------------------------------------

    suspend fun reverseLookup(ip: String): ProbeResult = io {
        val bytes = IpText.parse(ip) ?: return@io ProbeResult("Reverse DNS", "Not an IP literal: $ip", Level.ERROR)
        val addr = runCatching { InetAddress.getByAddress(bytes) }.getOrNull()
            ?: return@io ProbeResult("Reverse DNS", "Could not build address", Level.ERROR)
        val name = runCatching { addr.canonicalHostName }.getOrNull()
        val literal = IpText.format(bytes)
        ProbeResult(
            "Reverse DNS",
            if (name == null || name == literal) "No PTR record for $literal" else name,
            if (name == null || name == literal) Level.INFO else Level.OK,
            listOf(ProbeLine("Query name", IpText.reversePointer(bytes))),
        )
    }

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        withTimeoutOrNull(OVERALL_TIMEOUT_MS) { block() } ?: error("Timed out")
    }

    companion object {
        private const val WKN = "ipv4only.arpa"
        private const val CONNECT_TIMEOUT_MS = 4000
        private const val OVERALL_TIMEOUT_MS = 20_000L

        val EXTERNAL_ENDPOINTS = listOf(
            "https://api6.ipify.org" to "IPv6-only endpoint",
            "https://api.ipify.org" to "IPv4-only endpoint",
        )
    }
}
