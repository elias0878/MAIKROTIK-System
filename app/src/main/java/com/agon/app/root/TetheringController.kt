package com.agon.app.root

import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.agon.app.model.NetworkInterfaceInfo
import java.io.File
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.Locale

data class GatewayInfo(
    val gatewayIp: String,
    val interfaceName: String
)

class TetheringController {

    /** Attempts to turn on Wi-Fi Hotspot via root shell commands. */
    suspend fun enableHotspot(context: Context, shellManager: RootShellManager): Boolean {
        if (shellManager.isRootAvailable.value) {
            val cmds = listOf(
                "cmd connectivity start-tethering 0",
                "cmd tethering start-tethering 0",
                "cmd connectivity start-tethering wifi",
                "cmd tethering start-tethering wifi",
                "service call tethering 4 i32 0",
                "service call connectivity 24 i32 0"
            )
            for (cmd in cmds) {
                val res = shellManager.execute(cmd, requireRoot = true)
                if (res.exitCode == 0 && !res.stdout.contains("Error", ignoreCase = true)) return true
            }
        }
        return false
    }

    /** Attempts to turn off Wi-Fi Hotspot via root shell commands. */
    suspend fun disableHotspot(context: Context, shellManager: RootShellManager): Boolean {
        if (shellManager.isRootAvailable.value) {
            val cmds = listOf(
                "cmd connectivity stop-tethering 0",
                "cmd tethering stop-tethering 0",
                "cmd connectivity stop-tethering wifi",
                "cmd tethering stop-tethering wifi"
            )
            for (cmd in cmds) {
                val res = shellManager.execute(cmd, requireRoot = true)
                if (res.exitCode == 0 && !res.stdout.contains("Error", ignoreCase = true)) return true
            }
        }
        return false
    }

    /** Opens Android Native Tethering / Hotspot Settings. */
    fun openHotspotSettings(context: Context) {
        try {
            val intent = Intent(Intent.ACTION_MAIN).apply {
                setClassName("com.android.settings", "com.android.settings.TetherSettings")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            try {
                context.startActivity(Intent("android.settings.TETHER_SETTINGS").apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                })
            } catch (e2: Exception) {
                context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                })
            }
        }
    }

    /** Lists all active IPv4 network interfaces, classifying AP/hotspot and upstream candidates. */
    fun detectInterfaces(): List<NetworkInterfaceInfo> {
        val list = mutableListOf<NetworkInterfaceInfo>()
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return list
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (iface.isLoopback) continue

                val addresses = iface.inetAddresses
                var ipStr = ""
                while (addresses.hasMoreElements()) {
                    val addr = addresses.nextElement()
                    if (!addr.isLoopbackAddress && addr is InetAddress && addr.hostAddress != null) {
                        val host = addr.hostAddress ?: ""
                        if (!host.contains(":")) { // IPv4
                            ipStr = host
                            break
                        }
                    }
                }

                if (ipStr.isNotEmpty()) {
                    val name = iface.name
                    val isAp = isApInterfaceName(name)
                    val isUpstream = isUpstreamInterfaceName(name)
                    list.add(
                        NetworkInterfaceInfo(
                            name = name,
                            displayName = iface.displayName ?: name,
                            ipAddress = ipStr,
                            isUp = iface.isUp,
                            isHotspotCandidate = isAp || (name.startsWith("wlan") && isLikelyGatewayIp(ipStr)),
                            isUpstreamCandidate = isUpstream
                        )
                    )
                }
            }
        } catch (e: Exception) {
            // Fallback
        }
        return list.sortedWith(
            compareByDescending<NetworkInterfaceInfo> { it.isUp }
                .thenByDescending { it.isHotspotCandidate }
                .thenBy { it.name }
        )
    }

    /** Returns ALL active AP / hotspot interfaces (handles dual-AP / USB tethering simultaneously). */
    fun detectAllHotspotInterfaces(): List<String> =
        detectInterfaces()
            .filter { it.isUp && (isApInterfaceName(it.name) || (it.name.startsWith("wlan") && isLikelyGatewayIp(it.ipAddress))) }
            .map { it.name }
            .distinct()

    /** Detects the most likely upstream internet interface for NAT masquerading. */
    fun detectUpstreamInterface(excludeApInterface: String? = null): String {
        val ifaces = detectInterfaces().filter { it.isUp && it.name != excludeApInterface }
        return ifaces.firstOrNull { isCellularInterfaceName(it.name) }?.name
            ?: ifaces.firstOrNull { it.name.startsWith("eth") }?.name
            ?: ifaces.firstOrNull { it.name == "wlan0" && !isLikelyGatewayIp(it.ipAddress) }?.name
            ?: ifaces.firstOrNull { !isApInterfaceName(it.name) }?.name
            ?: "rmnet_data0"
    }

    /**
     * Resolves the real hotspot gateway IP & Linux AP interface name.
     * Avoids mistakenly picking the STA wlan0 interface when a dedicated AP interface is active.
     */
    fun detectGatewayInfo(): GatewayInfo? {
        val ifaces = detectInterfaces().filter { it.isUp }
        val byScore = compareByDescending<NetworkInterfaceInfo> { isLikelyGatewayIp(it.ipAddress) }
            .thenByDescending { it.isHotspotCandidate }

        // 1. Dedicated Android AP interfaces (ap0, softap0, swlan0, rndis0, wlan1/2...)
        val ap = ifaces.filter { isApInterfaceName(it.name) }.sortedWith(byScore).firstOrNull()
        if (ap != null) return GatewayInfo(ap.ipAddress, ap.name)

        // 2. Any interface carrying a typical hotspot gateway address (*.1 or 192.168.43.x / 192.168.x.1)
        val gatewayLike = ifaces.filter { isLikelyGatewayIp(it.ipAddress) }.sortedWith(byScore).firstOrNull()
        if (gatewayLike != null) return GatewayInfo(gatewayLike.ipAddress, gatewayLike.name)

        // 3. Last resort: any hotspot candidate
        val candidate = ifaces.firstOrNull { it.isHotspotCandidate }
        return candidate?.let { GatewayInfo(it.ipAddress, it.name) }
    }

    fun isHotspotCurrentlyActive(): Boolean =
        detectInterfaces().any { it.isUp && (isApInterfaceName(it.name) || (it.name.startsWith("wlan") && isLikelyGatewayIp(it.ipAddress))) }

    fun getPreferredGatewayIp(): String = detectGatewayInfo()?.gatewayIp ?: "192.168.43.1"

    fun getPreferredHotspotInterface(): String = detectGatewayInfo()?.interfaceName ?: "ap0"

    fun isApInterfaceName(name: String): Boolean {
        val n = name.lowercase(Locale.ROOT)
        return n.startsWith("ap") || n.startsWith("softap") || n.startsWith("swlan") ||
            n.startsWith("rndis") || n.startsWith("tether") || n.startsWith("usb") ||
            n == "wlan1" || n == "wlan2" || n.startsWith("wlx")
    }

    fun isCellularInterfaceName(name: String): Boolean {
        val n = name.lowercase(Locale.ROOT)
        return n.startsWith("rmnet") || n.startsWith("ccmni") || n.startsWith("wwan") ||
            n.startsWith("pdp") || n.startsWith("seth") || n.startsWith("tun")
    }

    fun isUpstreamInterfaceName(name: String): Boolean {
        val n = name.lowercase(Locale.ROOT)
        return isCellularInterfaceName(n) || n.startsWith("eth") || n == "wlan0"
    }

    fun isLikelyGatewayIp(ip: String): Boolean {
        val parts = ip.split(".").mapNotNull { it.toIntOrNull() }
        if (parts.size != 4) return false
        if (parts[0] == 192 && parts[1] == 168 && parts[2] == 43) return true
        if (parts[0] == 192 && parts[1] == 168 && parts[2] == 49) return true
        if (parts[3] == 1 && (parts[0] == 192 || parts[0] == 10 || (parts[0] == 172 && parts[1] in 16..31))) {
            return true
        }
        return false
    }

    /** True when [ip] belongs to the same /24 hotspot subnet as [gatewayIp]. */
    fun isInHotspotSubnet(ip: String, gatewayIp: String): Boolean {
        val a = ip.split(".").mapNotNull { it.toIntOrNull() }
        val b = gatewayIp.split(".").mapNotNull { it.toIntOrNull() }
        if (a.size != 4 || b.size != 4) return false
        return a[0] == b[0] && a[1] == b[1] && a[2] == b[2] && a[3] != b[3] && a[3] in 1..254
    }

    /**
     * Reads connected clients from `/proc/net/arp` (fast) AND falls back to root
     * `ip neigh show` + `cat /proc/net/arp` so Android 10–15 devices NEVER miss clients!
     */
    suspend fun scanArpTableWithRoot(shellManager: RootShellManager): List<Pair<String, String>> {
        val map = LinkedHashMap<String, String>()

        // 1. Direct read (fast path on older Android / permissive SELinux)
        scanArpTable().forEach { (ip, mac) -> map[ip] = mac }

        // 2. Root neighbor discovery (reliable on Android 10–15!)
        if (shellManager.isRootAvailable.value) {
            try {
                val res = shellManager.execute(
                    "ip -4 neigh show 2>/dev/null; echo '---ARP---'; cat /proc/net/arp 2>/dev/null",
                    requireRoot = true
                )
                if (res.stdout.isNotBlank()) {
                    parseNeighborAndArpOutput(res.stdout).forEach { (ip, mac) ->
                        map[ip] = mac
                    }
                }
            } catch (_: Exception) {}
        }

        return map.entries.map { it.key to it.value }
    }

    /** Synchronous ARP reader (non-root fallback). */
    fun scanArpTable(): List<Pair<String, String>> {
        val clients = mutableListOf<Pair<String, String>>()
        try {
            val file = File("/proc/net/arp")
            if (file.exists() && file.canRead()) {
                file.forEachLine { line ->
                    val tokens = line.trim().split(Regex("\\s+"))
                    if (tokens.size >= 4 && tokens[0] != "IP" && IptablesController.isValidIpv4(tokens[0])) {
                        val ip = tokens[0]
                        val mac = tokens[3].uppercase(Locale.ROOT)
                        if (IptablesController.isValidMac(mac)) {
                            clients.add(ip to mac)
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // Restricted on Android 10+ without root
        }
        return clients
    }

    fun resolveMacForIp(ip: String): String? {
        return scanArpTable().firstOrNull { it.first == ip }?.second?.uppercase(Locale.ROOT)
            ?.takeIf { IptablesController.isValidMac(it) }
    }

    companion object {
        /** Parses combined `ip -4 neigh show` and `/proc/net/arp` output into unique (IP, MAC) pairs. */
        fun parseNeighborAndArpOutput(output: String): List<Pair<String, String>> {
            val map = LinkedHashMap<String, String>()
            for (rawLine in output.lineSequence()) {
                val line = rawLine.trim()
                if (line.isEmpty() || line.startsWith("IP ") || line == "---ARP---") continue
                val tokens = line.split(Regex("\\s+"))
                val ip = tokens.firstOrNull() ?: continue
                if (!IptablesController.isValidIpv4(ip)) continue

                // Skip FAILED / INCOMPLETE neighbor entries
                val upperLine = line.uppercase(Locale.ROOT)
                if (upperLine.contains("FAILED") || upperLine.contains("INCOMPLETE")) continue

                // Format A: `ip neigh`: "192.168.43.10 dev ap0 lladdr AA:BB:CC:DD:EE:FF REACHABLE"
                val llIdx = tokens.indexOf("lladdr")
                if (llIdx >= 0 && llIdx + 1 < tokens.size) {
                    val mac = tokens[llIdx + 1].uppercase(Locale.ROOT)
                    if (IptablesController.isValidMac(mac)) {
                        map[ip] = mac
                        continue
                    }
                }

                // Format B: `/proc/net/arp`: "192.168.43.10 0x1 0x2 AA:BB:CC:DD:EE:FF * ap0"
                if (tokens.size >= 4) {
                    val mac = tokens[3].uppercase(Locale.ROOT)
                    if (IptablesController.isValidMac(mac)) {
                        map[ip] = mac
                    }
                }
            }
            return map.entries.map { it.key to it.value }
        }
    }
}
