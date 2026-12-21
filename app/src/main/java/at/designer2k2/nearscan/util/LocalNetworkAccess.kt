package at.designer2k2.nearscan.util

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * Android 17 (API 37) blocks traffic to local-network addresses for apps targeting 37+ unless the
 * runtime permission `ACCESS_LOCAL_NETWORK` is granted; a blocked TCP connect just times out. For
 * NearScan that is MQTT to a broker on the user's LAN (e.g. Home Assistant). Apps targeting 36 or
 * lower get it implicitly, so the permission must only be requested on API 37+.
 */
object LocalNetworkAccess {
    // String literal so this compiles and unit-tests without depending on the API 37 stubs.
    const val PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"
    private const val API_37 = 37

    fun isEnforced(sdkInt: Int = Build.VERSION.SDK_INT): Boolean = sdkInt >= API_37

    fun isGranted(context: Context): Boolean =
        !isEnforced() ||
            ContextCompat.checkSelfPermission(context, PERMISSION) == PackageManager.PERMISSION_GRANTED

    /** True when MQTT is on, its broker looks like a LAN host, and the OS would block it. */
    fun needsPermission(context: Context, mqttEnabled: Boolean, brokerUrl: String): Boolean =
        mqttEnabled && isEnforced() && isLocalHost(brokerUrl) && !isGranted(context)

    /**
     * Whether [brokerUrl] (`tcp://host:1883`, `ssl://host`, or a bare `host:port`) points at a
     * local-network host: RFC 1918 / link-local IPv4, ULA / link-local IPv6, `.local` (mDNS), or a
     * single-label name like `homeassistant` (resolved by the LAN's DNS). Loopback and
     * carrier-grade NAT ranges are deliberately excluded — the docs don't list them as covered.
     */
    fun isLocalHost(brokerUrl: String): Boolean {
        val host = hostOf(brokerUrl) ?: return false
        if (host.startsWith("[") || host.contains(':')) return isLocalIpv6(host.trim('[', ']'))
        ipv4Octets(host)?.let { return isPrivateIpv4(it) }
        val lower = host.lowercase()
        return lower.endsWith(".local") || '.' !in lower
    }

    private fun hostOf(url: String): String? {
        var rest = url.trim().substringAfter("://")
        rest = rest.substringBefore('/').substringAfterLast('@')
        val host = if (rest.startsWith("[")) {
            rest.substringBefore(']') + "]"
        } else {
            rest.substringBefore(':')
        }
        return host.takeIf { it.isNotBlank() }
    }

    private fun ipv4Octets(host: String): List<Int>? {
        val parts = host.split('.')
        if (parts.size != 4) return null
        val octets = parts.map { it.toIntOrNull() ?: return null }
        return octets.takeIf { o -> o.all { it in 0..255 } }
    }

    private fun isPrivateIpv4(o: List<Int>): Boolean = when {
        o[0] == 10 -> true
        o[0] == 172 && o[1] in 16..31 -> true
        o[0] == 192 && o[1] == 168 -> true
        o[0] == 169 && o[1] == 254 -> true
        else -> false
    }

    private fun isLocalIpv6(addr: String): Boolean {
        val a = addr.lowercase()
        return a.startsWith("fe8") || a.startsWith("fe9") || a.startsWith("fea") || a.startsWith("feb") ||
            a.startsWith("fc") || a.startsWith("fd")
    }
}
