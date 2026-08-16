package dev.ipv6info.netinfo.ip

/**
 * Kernel `IFA_F_*` flags as reported by `android.net.LinkAddress.getFlags()` (public API 29+).
 * Values mirror `<linux/if_addr.h>`; they are the only *authoritative* source for
 * "is this address stable or temporary" — everything else is a guess from the bit pattern.
 */
object AddressFlags {
    /** For IPv6 this bit is `IFA_F_TEMPORARY` (RFC 4941/8981 privacy address). */
    const val SECONDARY_OR_TEMPORARY = 0x01
    const val NODAD = 0x02
    const val OPTIMISTIC = 0x04
    const val DADFAILED = 0x08
    const val HOMEADDRESS = 0x10
    const val DEPRECATED = 0x20
    const val TENTATIVE = 0x40
    const val PERMANENT = 0x80
    const val MANAGETEMPADDR = 0x100
    const val NOPREFIXROUTE = 0x200
    const val MCAUTOJOIN = 0x400
    const val STABLE_PRIVACY = 0x800

    private val NAMES = listOf(
        SECONDARY_OR_TEMPORARY to "TEMPORARY",
        NODAD to "NODAD",
        OPTIMISTIC to "OPTIMISTIC",
        DADFAILED to "DADFAILED",
        HOMEADDRESS to "HOMEADDRESS",
        DEPRECATED to "DEPRECATED",
        TENTATIVE to "TENTATIVE",
        PERMANENT to "PERMANENT",
        MANAGETEMPADDR to "MANAGETEMPADDR",
        NOPREFIXROUTE to "NOPREFIXROUTE",
        MCAUTOJOIN to "MCAUTOJOIN",
        STABLE_PRIVACY to "STABLE_PRIVACY",
    )

    fun names(flags: Int): List<String> = NAMES.filter { flags and it.first != 0 }.map { it.second }

    fun explain(flag: String): String = when (flag) {
        "TEMPORARY" -> "RFC 8981 privacy address: random IID, short lifetime, preferred for outbound connections and then rotated."
        "NODAD" -> "Duplicate Address Detection was skipped for this address."
        "OPTIMISTIC" -> "RFC 4429 optimistic DAD: usable while DAD is still running."
        "DADFAILED" -> "Duplicate Address Detection failed — another node on the link claims this address."
        "HOMEADDRESS" -> "Mobile IPv6 home address."
        "DEPRECATED" -> "Past its preferred lifetime: still valid for existing flows, not chosen for new ones."
        "TENTATIVE" -> "Duplicate Address Detection is still in progress; the address is not usable yet."
        "PERMANENT" -> "No lifetime attached — statically configured rather than learned from a Router Advertisement."
        "MANAGETEMPADDR" -> "This public address is the basis from which temporary addresses are generated."
        "NOPREFIXROUTE" -> "No on-link route was auto-created for the prefix of this address."
        "MCAUTOJOIN" -> "The interface auto-joined the corresponding multicast group."
        "STABLE_PRIVACY" -> "RFC 7217 semantically opaque IID: random-looking, but stable for this prefix + interface."
        else -> ""
    }

    /** `RT_SCOPE_*` from `<linux/rtnetlink.h>`, as returned by `LinkAddress.getScope()`. */
    fun scopeName(scope: Int): String = when (scope) {
        0 -> "GLOBAL (universe)"
        200 -> "SITE"
        253 -> "LINK"
        254 -> "HOST"
        255 -> "NOWHERE"
        else -> "0x${Integer.toHexString(scope)}"
    }
}
