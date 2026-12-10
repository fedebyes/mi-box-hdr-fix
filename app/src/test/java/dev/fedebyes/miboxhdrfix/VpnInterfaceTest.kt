package dev.fedebyes.miboxhdrfix

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression: the tunnel detection used to look for `tun0` only, and the box
 * assigns `tun1`. The device's kernel interfaces incl. `tunl0` must never be
 * mistaken for a tunnel.
 */
class VpnInterfaceTest {

    @Test
    fun `tun1 is the tunnel on the mibox`() {
        assertTrue(VpnInterface.isTunnel("tun1", listOf("100.83.135.30")))
        assertTrue(VpnInterface.isTunnel("tun0", emptyList()))
        assertTrue(VpnInterface.isTunnel("tun12", listOf("fe80::1")))
    }

    @Test
    fun `kernel tunnel interfaces are not the vpn`() {
        assertFalse(VpnInterface.isTunnel("tunl0", emptyList()))
        assertFalse(VpnInterface.isTunnel("ip6tnl0", emptyList()))
        assertFalse(VpnInterface.isTunnel("ip6_vti0", emptyList()))
        assertFalse(VpnInterface.isTunnel("sit0", emptyList()))
    }

    @Test
    fun `wlan with a tailscale address still counts`() {
        assertTrue(VpnInterface.isTunnel("wlan0", listOf("192.168.1.138", "100.101.2.3")))
        assertFalse(VpnInterface.isTunnel("wlan0", listOf("192.168.1.138")))
    }

    @Test
    fun `cgnat range boundaries`() {
        assertTrue(VpnInterface.isTailscaleAddress("100.64.0.1"))
        assertTrue(VpnInterface.isTailscaleAddress("100.127.255.254"))
        assertFalse(VpnInterface.isTailscaleAddress("100.63.255.255"))
        assertFalse(VpnInterface.isTailscaleAddress("100.128.0.1"))
        assertFalse(VpnInterface.isTailscaleAddress("101.64.0.1"))
        assertFalse(VpnInterface.isTailscaleAddress("10.0.0.1"))
        assertFalse(VpnInterface.isTailscaleAddress("fd7a:115c:a1e0::1d33:8720"))
        assertFalse(VpnInterface.isTailscaleAddress(""))
        assertFalse(VpnInterface.isTailscaleAddress("100.64"))
    }

    @Test
    fun `zone suffix is ignored`() {
        assertTrue(VpnInterface.isTailscaleAddress("100.83.135.30%tun1"))
    }
}
