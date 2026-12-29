package com.agon.app.model

import kotlinx.serialization.Serializable

@Serializable
data class NetworkInterfaceInfo(
    val name: String,
    val displayName: String,
    val ipAddress: String,
    val subnetMask: String = "255.255.255.0",
    val isUp: Boolean = true,
    val isHotspotCandidate: Boolean = false,
    val isUpstreamCandidate: Boolean = false
)

@Serializable
data class PortalConfig(
    val portalTitle: String = "بوابة MikroTik HotSpot",
    val companyName: String = "MikroTik RouterOS",
    val welcomeMessage: String = "مرحباً بك في شبكتنا اللاسلكية. أدخل رمز القسيمة للاتصال بالإنترنت.",
    val supportContact: String = "الدعم الفني: تواصل مع إدارة الشبكة",
    val serverPort: Int = 8080,
    val gatewayIp: String = "192.168.43.1",
    val hotspotInterface: String = "ap0",
    val upstreamInterface: String = "rmnet_data0",
    val enableDnsmasqSpoofing: Boolean = true,
    val enableTcThrottling: Boolean = true,
    val enableAutoDropUnauth: Boolean = true,
    val sessionCheckIntervalSeconds: Int = 5,
    val simulateTrafficInDemo: Boolean = false,
    // ---- V4 Smart Security & Reliability Options ----
    /** Recommended: reject unauth TCP/443 with TCP-RST instead of fake self-signed cert (zero browser SSL errors). */
    val smartHttpsMode: Boolean = true,
    /** Blocks IPv6 forwarding on AP interfaces so clients cannot bypass the captive portal over IPv6. */
    val enableIpv6Guard: Boolean = true,
    /** Blocks UDP/443 (QUIC/HTTP3) and TCP/853 (DoT) for unauthenticated clients. */
    val blockQuicAndDot: Boolean = true,
    /** Binds authenticated firewall rules strictly to IP + MAC when MAC is known. */
    val strictMacBinding: Boolean = true,
    /** Automatically repairs dropped iptables/ip6tables hooks, ip_forward, or crashed sockets. */
    val enableAutoHeal: Boolean = true,
    /** Automatically resumes the foreground portal service on device boot, update, or app swipe-away. */
    val autoStartOnBoot: Boolean = true,
    /** Ensures iptables POSTROUTING MASQUERADE exists on upstream interface for authenticated traffic. */
    val enableNatMasquerade: Boolean = true,
    /** Interval in seconds between watchdog health checks. */
    val watchdogIntervalSeconds: Int = 12
)

@Serializable
data class AdminCredentials(
    val username: String = "admin",
    val password: String = "admin123"
)

@Serializable
data class ShellLogEntry(
    val id: Long = System.nanoTime(),
    val timestamp: Long = System.currentTimeMillis(),
    val command: String,
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val isRoot: Boolean = true
)

@Serializable
data class SystemStats(
    val activeClientsCount: Int = 0,
    val unauthClientsCount: Int = 0,
    val totalVouchersCount: Int = 0,
    val activeVouchersCount: Int = 0,
    val expiredVouchersCount: Int = 0,
    val currentThroughputDownKbps: Double = 0.0,
    val currentThroughputUpKbps: Double = 0.0,
    val totalBytesServed: Long = 0L,
    val isPortalRunning: Boolean = false,
    val isRootAvailable: Boolean = false,
    val serverUrl: String = "http://192.168.43.1:8080"
)

@Serializable
data class SystemHealthSnapshot(
    val isRootAvailable: Boolean = false,
    val rootMethod: String = "غير متوفر",
    val iptablesVariant: String = "غير معروف",
    val conntrackAvailable: Boolean = false,
    val ip6tablesAvailable: Boolean = false,
    val tcAvailable: Boolean = false,
    val ipForwardEnabled: Boolean = false,
    val natHookActive: Boolean = false,
    val fwdHookActive: Boolean = false,
    val acctHookActive: Boolean = false,
    val ipv6HookActive: Boolean = false,
    val httpServerAlive: Boolean = false,
    val httpsServerAlive: Boolean = false,
    val dnsFilterAlive: Boolean = false,
    val serviceUptimeSeconds: Long = 0L,
    val selfHealCount: Int = 0,
    val lastHealTimestamp: Long = 0L,
    val lastHealReason: String = "",
    val lastError: String = "",
    val lastCheckTimestamp: Long = 0L,
    val androidVersion: String = "",
    val deviceModel: String = "",
    val ramUsedMb: Long = 0L,
    val ramTotalMb: Long = 0L,
    val batteryPercent: Int = 0,
    val batteryTempC: Float = 0f,
    val smartHttpsActive: Boolean = true
) {
    val isHealthy: Boolean
        get() = httpServerAlive && (!isRootAvailable || (natHookActive && fwdHookActive && acctHookActive && ipForwardEnabled))
}

@Serializable
data class WifiNetworkInfo(
    val ssid: String,
    val bssid: String,
    val signalDbm: Int,
    val signalLevel: Int,
    val frequencyMhz: Int,
    val security: String,
    val isConnected: Boolean = false
) {
    val bandLabel: String
        get() = when {
            frequencyMhz >= 5925 -> "6 GHz"
            frequencyMhz >= 4900 -> "5 GHz"
            frequencyMhz > 0 -> "2.4 GHz"
            else -> "Wi-Fi"
        }

    val channel: Int
        get() = when {
            frequencyMhz in 2412..2472 -> (frequencyMhz - 2407) / 5
            frequencyMhz == 2484 -> 14
            frequencyMhz in 5180..5885 -> (frequencyMhz - 5000) / 5
            else -> 0
        }

    val isSecured: Boolean
        get() = security != "مفتوحة" && security != "Open"
}

@Serializable
data class ActiveNetworkStatus(
    val transportLabel: String = "غير متصل",
    val isConnected: Boolean = false,
    val isInternetValidated: Boolean = false,
    val connectedSsid: String = "",
    val connectedBssid: String = "",
    val localIp: String = "",
    val gatewayIp: String = "",
    val dnsServers: List<String> = emptyList(),
    val linkSpeedMbps: Int = 0,
    val frequencyMhz: Int = 0,
    val signalDbm: Int = -127,
    val signalLevel: Int = 0,
    val upstreamInterface: String = "",
    val hotspotInterface: String = "",
    val hotspotGatewayIp: String = "",
    val isHotspotActive: Boolean = false,
    val availableInterfaces: List<NetworkInterfaceInfo> = emptyList(),
    val lastUpdatedMs: Long = 0L
)

@Serializable
data class SmartSetupReport(
    val timestamp: Long = System.currentTimeMillis(),
    val success: Boolean = false,
    val detectedGatewayIp: String = "",
    val detectedApInterface: String = "",
    val detectedUpstreamInterface: String = "",
    val rootAvailable: Boolean = false,
    val steps: List<String> = emptyList(),
    val summary: String = ""
)
