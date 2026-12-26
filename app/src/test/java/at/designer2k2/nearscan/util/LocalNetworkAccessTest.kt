package at.designer2k2.nearscan.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalNetworkAccessTest {

    @Test
    fun `permission is only enforced from API 37`() {
        assertFalse(LocalNetworkAccess.isEnforced(36))
        assertTrue(LocalNetworkAccess.isEnforced(37))
    }

    @Test
    fun `private IPv4 brokers are local`() {
        listOf(
            "tcp://192.168.1.10:1883", "ssl://10.0.0.5:8883", "172.16.0.1", "tcp://172.31.255.254:1883",
            "tcp://169.254.1.1:1883", "tcp://user@192.168.0.2:1883/path",
        ).forEach { assertTrue(it, LocalNetworkAccess.isLocalHost(it)) }
    }

    @Test
    fun `public and non-private IPv4 brokers are not local`() {
        listOf(
            "tcp://8.8.8.8:1883", "tcp://172.15.0.1:1883", "tcp://172.32.0.1:1883",
            "tcp://192.169.1.1:1883", "tcp://127.0.0.1:1883", "tcp://100.64.0.1:1883",
        ).forEach { assertFalse(it, LocalNetworkAccess.isLocalHost(it)) }
    }

    @Test
    fun `mDNS and single-label hostnames are local, public hostnames are not`() {
        assertTrue(LocalNetworkAccess.isLocalHost("tcp://homeassistant.local:1883"))
        assertTrue(LocalNetworkAccess.isLocalHost("tcp://homeassistant:1883"))
        assertFalse(LocalNetworkAccess.isLocalHost("ssl://broker.hivemq.com:8883"))
        assertFalse(LocalNetworkAccess.isLocalHost("tcp://example.com"))
    }

    @Test
    fun `IPv6 unique-local and link-local are local, loopback and global are not`() {
        assertTrue(LocalNetworkAccess.isLocalHost("tcp://[fd12:3456::1]:1883"))
        assertTrue(LocalNetworkAccess.isLocalHost("tcp://[fe80::1]:1883"))
        assertFalse(LocalNetworkAccess.isLocalHost("tcp://[::1]:1883"))
        assertFalse(LocalNetworkAccess.isLocalHost("tcp://[2001:db8::1]:1883"))
    }

    @Test
    fun `blank broker is not local`() {
        assertFalse(LocalNetworkAccess.isLocalHost(""))
        assertFalse(LocalNetworkAccess.isLocalHost("tcp://"))
    }
}
