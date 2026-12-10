package dev.fedebyes.miboxhdrfix

/**
 * Recognises the Tailscale tunnel among the device's network interfaces.
 *
 * Hard-coding the interface name is wrong: Android hands the VPN its lowest
 * free `tunN`, and on this box it is `tun1` (measured 2026-12-10), so a check
 * for `tun0` reported "no tunnel" while Tailscale was fully connected.
 *
 * Pure Kotlin, no Android imports: the caller enumerates the interfaces and
 * passes name + addresses, so the rule is unit-testable.
 */
object VpnInterface {

    /** Android VPN interfaces are `tun0`, `tun1`, … — never the kernel's `tunl0`. */
    private val TUN_NAME = Regex("^tun\\d+$")

    /**
     * True when this interface carries the Tailscale tunnel.
     *
     * Two independent signals, either suffices: a `tunN` interface name, or an
     * address inside 100.64.0.0/10 (the CGNAT range Tailscale assigns from).
     */
    fun isTunnel(name: String, addresses: List<String>): Boolean =
        TUN_NAME.matches(name) || addresses.any { isTailscaleAddress(it) }

    /** 100.64.0.0/10 — first octet 100, second octet 64..127. */
    fun isTailscaleAddress(address: String): Boolean {
        val parts = address.substringBefore('%').split('.')
        if (parts.size != 4) return false
        val first = parts[0].toIntOrNull() ?: return false
        val second = parts[1].toIntOrNull() ?: return false
        return first == 100 && second in 64..127
    }
}
