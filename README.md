# ipv6-info

An Android app that shows what your network actually gave you — with the emphasis on IPv6:
which addresses are allocated, which of them are **stable** and which are **temporary**, where
they came from, and what a normal app can and cannot see.

Kotlin · Jetpack Compose · Material 3 · minSdk 26 · no third-party runtime dependencies.

---

## What it shows

### Overview
A one-line verdict (`IPv6 is up` / `local only` / `no IPv6`), the active network's stack type,
DNS, MTU, default routes, private DNS state, NAT64 prefix, and a list of findings about how
autoconfiguration went.

### Interfaces
Every interface the kernel exposes — including ones Android does not track, such as the
`v4-*` CLAT interface on IPv6-only mobile networks — with each address classified.

### Address detail
Per address:

| | |
|---|---|
| **Allocation** | Longest-prefix match against the IANA special-purpose registry: GUA, ULA, link-local, documentation (`2001:db8::/32` *and* `3fff::/20`), NAT64 (`64:ff9b::/96`, `64:ff9b:1::/48`), Teredo, 6to4, ORCHIDv2, SRv6 SIDs, discard-only, benchmarking, multicast, and more — each with its RFC. |
| **Stability** | `STABLE` (RFC 7217 opaque), `TEMPORARY` (RFC 8981 privacy), `MAC-DERIVED` (modified EUI-64), `STATIC`. Read from the kernel's `IFA_F_*` flags when Android exposes them, inferred from the bit pattern otherwise — and the UI always says which. |
| **Interface identifier** | EUI-64 detection with the original MAC reconstructed (u/l bit flipped, `ff:fe` removed), ISATAP, embedded IPv4, subnet-router anycast, RFC 2526 reserved anycast, pseudo-random. |
| **Lifetime phase** | Preferred / deprecated / tentative / permanent. The exact timers are unreachable — `LinkAddress.getExpirationTime()` is a system API — so this comes from the flags. |
| **Kernel flags** | `TEMPORARY`, `DEPRECATED`, `TENTATIVE`, `DADFAILED`, `MANAGETEMPADDR`, `STABLE_PRIVACY`, `OPTIMISTIC`, … each with an explanation of what it means for you. |
| **Multicast** | Scope and the T/P/R flag bits decoded, well-known groups named, solicited-node addresses recognised. |
| **Text forms** | RFC 5952 canonical form, fully expanded form, network prefix, `ip6.arpa` reverse pointer. |

### Networks
Per Android `Network`: transports, every `NET_CAPABILITY_*`, validated / captive-portal /
metered state, estimated bandwidth, signal strength, MTU, DNS and private DNS, search domains,
the full route table, NAT64 prefix and proxy. Plus Wi-Fi (band, channel, standard, RSSI) and
cellular (operator, data network type).

### Address configuration
The DHCP tab, and the one that explains the thing that surprises people:

> **Android has no DHCPv6 client.** Not on any version. There is no IA_NA address assignment and
> no DHCPv6 option processing, so every IPv6 address on the device came from SLAAC driven by a
> Router Advertisement, and IPv6 DNS servers came from the RA's RDNSS option (RFC 8106). On a
> network that hands out addresses *only* over DHCPv6, an Android device gets no IPv6 at all.

Alongside it: the IPv4 DHCP lease (address, netmask, gateway, server, DNS, lease time) as far as
`WifiManager.getDhcpInfo()` reports it, the SLAAC prefixes actually in use, the RA-learned
default router, and each IPv6 address's lifetime phase.

### Tools
Probes that only run when you press a button:

- **Source address selection (RFC 6724)** — `connect()`s an unbound UDP socket to several
  destinations and reports the source address the kernel picked. No packet is sent.
- **NAT64 / DNS64 discovery (RFC 7050)** — resolves `ipv4only.arpa`; a synthesised AAAA proves
  DNS64 is in the path, and the NAT64 prefix is extracted per RFC 6052 at all six legal lengths.
- **Dual-stack reachability** — resolves a host, then times a TCP handshake over each family and
  reports the Happy Eyeballs (RFC 8305) gap.
- **External address** — off by default, behind an explicit switch, because it tells a third
  party your IP.

---

## Privacy

The first four tabs are entirely passive: they read `NetworkInterface`, `ConnectivityManager`
and `WifiManager` and send nothing. The Tools tab sends packets only on an explicit tap, and the
only probe that leaves your network is disabled until you turn it on.

Location and phone permissions are optional. Denying them costs you the SSID/BSSID and the
cellular data-network type; everything else works.

---

## Building

The main build is GitHub Actions — push and the `Android CI` workflow produces
`ipv6-info-debug-apk` as a build artifact.

To build locally you need JDK 17 and an Android SDK with platform 35:

```bash
# One-off: the wrapper JAR is not committed, so materialise it first.
gradle wrapper --gradle-version 8.11.1

./gradlew testDebugUnitTest    # pure-JVM tests for the address analysis
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
```

If you have no Gradle on PATH, install it (`sdk install gradle 8.11.1`) or let CI build for you
and download the APK from the workflow run.

### Signed releases

Push a `v*` tag to trigger the `Release` workflow. It builds an unsigned release APK unless you
set these repository secrets, in which case it signs it:

| Secret | Contents |
|---|---|
| `KEYSTORE_BASE64` | `base64 -w0 release.jks` |
| `KEYSTORE_PASSWORD` | keystore password |
| `KEY_ALIAS` | key alias |
| `KEY_PASSWORD` | key password |

---

## Layout

```
app/src/main/java/dev/ipv6info/netinfo/
  ip/          pure Kotlin, no Android imports — unit-tested
    IpText          parsing, RFC 5952 canonical form, prefix maths, ip6.arpa
    IpAnalysis      the special-purpose registry and all the classification logic
    AddressFlags    IFA_F_* decoding
    Nat64           RFC 6052 embedded-IPv4 extraction
  data/        Android collection layer
    NetworkRepository  merges NetworkInterface with LinkProperties
    Diagnostics        the active probes
    Report             plain-text export
  ui/          Compose screens
```

Everything under `ip/` is deliberately free of Android APIs so it runs in ordinary JVM tests —
which is where the interesting logic is verified in CI, since the rest needs a device.

## What Android will not let an app see

- Hardware MAC addresses (hidden since Android 6).
- `/proc/net/*` (unreadable by normal apps since Android 10) — so no raw neighbour or route tables.
- Raw sockets — so no ping, no traceroute, no packet capture.
- Address flags and scopes need API 29; exact address lifetimes are a system API and out of reach entirely.
- SSID/BSSID need location permission *and* location services enabled.
- RA contents, the neighbour cache and the DHCPv4 exchange itself: no public API at all.

## Licence

MIT — see [LICENSE](LICENSE).
