package dev.ipv6info.netinfo.ip

/**
 * Textual conversions for IPv4/IPv6 addresses that do not touch [java.net.InetAddress],
 * so they stay usable from plain JVM unit tests and behave identically on every API level.
 *
 * Java's `Inet6Address.getHostAddress()` never compresses zero runs, so the canonical
 * RFC 5952 form has to be produced here.
 */
object IpText {

    /** Parses a bare IPv4 literal into 4 bytes, or returns null. */
    fun parseIpv4(text: String): ByteArray? {
        val parts = text.split('.')
        if (parts.size != 4) return null
        val out = ByteArray(4)
        for (i in 0 until 4) {
            val p = parts[i]
            if (p.isEmpty() || p.length > 3 || !p.all { it in '0'..'9' }) return null
            if (p.length > 1 && p[0] == '0') return null // no leading zeros (RFC 6943)
            val v = p.toInt()
            if (v > 255) return null
            out[i] = v.toByte()
        }
        return out
    }

    /**
     * Parses an IPv6 literal into 16 bytes. Accepts `::` compression, an embedded
     * dotted-quad tail and an optional `%zone` suffix (the zone is ignored here).
     */
    fun parseIpv6(input: String): ByteArray? {
        var text = input.trim()
        if (text.startsWith("[") && text.endsWith("]")) text = text.substring(1, text.length - 1)
        val pct = text.indexOf('%')
        if (pct >= 0) text = text.substring(0, pct)
        if (text.isEmpty()) return null

        // An embedded IPv4 tail becomes two more hex groups.
        var head = text
        var tailBytes: ByteArray? = null
        val lastColon = head.lastIndexOf(':')
        if (lastColon >= 0 && head.indexOf('.', lastColon) > 0) {
            tailBytes = parseIpv4(head.substring(lastColon + 1)) ?: return null
            head = head.substring(0, lastColon + 1) // keep the colon as a group separator
        }

        val doubleColon = head.indexOf("::")
        if (doubleColon != head.lastIndexOf("::")) return null // at most one "::"

        val left: List<String>
        val right: List<String>
        if (doubleColon >= 0) {
            left = splitGroups(head.substring(0, doubleColon)) ?: return null
            right = splitGroups(head.substring(doubleColon + 2)) ?: return null
        } else {
            left = splitGroups(head) ?: return null
            right = emptyList()
        }

        val tailGroups = if (tailBytes != null) 2 else 0
        val total = left.size + right.size + tailGroups
        if (doubleColon < 0 && total != 8) return null
        if (doubleColon >= 0 && total > 7) return null

        val out = ByteArray(16)
        var idx = 0
        for (g in left) {
            val v = parseGroup(g) ?: return null
            out[idx++] = (v ushr 8).toByte()
            out[idx++] = (v and 0xFF).toByte()
        }
        idx = 16 - (right.size + tailGroups) * 2
        for (g in right) {
            val v = parseGroup(g) ?: return null
            out[idx++] = (v ushr 8).toByte()
            out[idx++] = (v and 0xFF).toByte()
        }
        if (tailBytes != null) System.arraycopy(tailBytes, 0, out, 12, 4)
        return out
    }

    /** Parses either family; returns null if the text is not an IP literal. */
    fun parse(text: String): ByteArray? =
        if (text.contains(':')) parseIpv6(text) else parseIpv4(text)

    private fun splitGroups(s: String): List<String>? {
        if (s.isEmpty()) return emptyList()
        val trimmed = if (s.endsWith(":")) s.dropLast(1) else s
        if (trimmed.isEmpty()) return emptyList()
        val parts = trimmed.split(':')
        if (parts.any { it.isEmpty() }) return null
        return parts
    }

    private fun parseGroup(g: String): Int? {
        if (g.length !in 1..4) return null
        var v = 0
        for (c in g) {
            val d = Character.digit(c, 16)
            if (d < 0) return null
            v = (v shl 4) or d
        }
        return v
    }

    fun formatIpv4(bytes: ByteArray, offset: Int = 0): String =
        (0 until 4).joinToString(".") { (bytes[offset + it].toInt() and 0xFF).toString() }

    /** All eight groups, four hex digits each: `2001:0db8:0000:0000:0000:0000:0000:0001`. */
    fun expandIpv6(bytes: ByteArray): String =
        groups(bytes).joinToString(":") { String.format("%04x", it) }

    /** Canonical RFC 5952 text: lowercase, no leading zeros, longest zero run compressed. */
    fun compressIpv6(bytes: ByteArray): String {
        val g = groups(bytes)

        // RFC 5952 §5: keep the dotted-quad tail for IPv4-mapped and IPv4-compatible forms.
        val leadingZeros = g.take(6).all { it == 0 }
        val v4Tail = when {
            g.take(5).all { it == 0 } && g[5] == 0xFFFF -> true
            leadingZeros && (g[6] != 0 || g[7] > 1) -> true
            else -> false
        }
        val limit = if (v4Tail) 6 else 8

        var bestStart = -1
        var bestLen = 1 // a run has to be at least two groups to be worth compressing
        var i = 0
        while (i < limit) {
            if (g[i] != 0) {
                i++
                continue
            }
            var j = i
            while (j < limit && g[j] == 0) j++
            if (j - i > bestLen) {
                bestLen = j - i
                bestStart = i
            }
            i = j
        }

        val sb = StringBuilder()
        var k = 0
        while (k < limit) {
            if (k == bestStart) {
                sb.append("::")
                k += bestLen
                continue
            }
            sb.append(java.lang.Integer.toHexString(g[k]))
            k++
            if (k < limit && k != bestStart) sb.append(':')
        }
        if (v4Tail) {
            if (sb.isNotEmpty() && !sb.endsWith(":")) sb.append(':')
            sb.append(formatIpv4(bytes, 12))
        }
        return sb.toString()
    }

    fun format(bytes: ByteArray): String =
        if (bytes.size == 4) formatIpv4(bytes) else compressIpv6(bytes)

    fun groups(bytes: ByteArray): IntArray {
        require(bytes.size == 16) { "expected 16 bytes, got ${bytes.size}" }
        return IntArray(8) { ((bytes[it * 2].toInt() and 0xFF) shl 8) or (bytes[it * 2 + 1].toInt() and 0xFF) }
    }

    /** `2001:db8::1` -> `1.0.…​.8.b.d.0.1.0.0.2.ip6.arpa` (RFC 3596 §2.5). */
    fun reversePointer(bytes: ByteArray): String = if (bytes.size == 4) {
        (3 downTo 0).joinToString(".") { (bytes[it].toInt() and 0xFF).toString() } + ".in-addr.arpa"
    } else {
        val sb = StringBuilder()
        for (i in 15 downTo 0) {
            val b = bytes[i].toInt() and 0xFF
            sb.append(java.lang.Integer.toHexString(b and 0x0F)).append('.')
            sb.append(java.lang.Integer.toHexString(b ushr 4)).append('.')
        }
        sb.append("ip6.arpa")
        sb.toString()
    }

    /** Masks [bytes] down to [prefixLength] bits, returning a fresh array. */
    fun networkOf(bytes: ByteArray, prefixLength: Int): ByteArray {
        val out = bytes.copyOf()
        var bitsLeft = prefixLength.coerceIn(0, out.size * 8)
        for (i in out.indices) {
            when {
                bitsLeft >= 8 -> bitsLeft -= 8
                bitsLeft <= 0 -> out[i] = 0
                else -> {
                    val mask = (0xFF shl (8 - bitsLeft)) and 0xFF
                    out[i] = (out[i].toInt() and mask).toByte()
                    bitsLeft = 0
                }
            }
        }
        return out
    }

    /** `2001:db8::/32` for the network containing [bytes]. */
    fun prefixText(bytes: ByteArray, prefixLength: Int): String =
        "${format(networkOf(bytes, prefixLength))}/$prefixLength"

    /** True when the first [bits] bits of [a] and [b] are identical. */
    fun matchesPrefix(a: ByteArray, b: ByteArray, bits: Int): Boolean {
        if (a.size != b.size) return false
        var remaining = bits
        var i = 0
        while (remaining >= 8) {
            if (a[i] != b[i]) return false
            i++; remaining -= 8
        }
        if (remaining == 0) return true
        val mask = (0xFF shl (8 - remaining)) and 0xFF
        return (a[i].toInt() and mask) == (b[i].toInt() and mask)
    }

    /** Number of leading bits shared by [a] and [b]. */
    fun commonPrefixLength(a: ByteArray, b: ByteArray): Int {
        var bits = 0
        for (i in a.indices) {
            if (i >= b.size) break
            val x = (a[i].toInt() xor b[i].toInt()) and 0xFF
            if (x == 0) {
                bits += 8
            } else {
                var m = 0x80
                while (m > 0 && (x and m) == 0) {
                    bits++; m = m shr 1
                }
                break
            }
        }
        return bits
    }

    fun macText(bytes: ByteArray): String =
        bytes.joinToString(":") { String.format("%02x", it.toInt() and 0xFF) }

    /** Decodes a hex prefix like "20010db8" into a 16-byte array, zero-padded. */
    fun fromHexPrefix(hex: String): ByteArray {
        val out = ByteArray(16)
        var i = 0
        while (i + 1 < hex.length && i / 2 < 16) {
            out[i / 2] = ((Character.digit(hex[i], 16) shl 4) or Character.digit(hex[i + 1], 16)).toByte()
            i += 2
        }
        return out
    }
}
