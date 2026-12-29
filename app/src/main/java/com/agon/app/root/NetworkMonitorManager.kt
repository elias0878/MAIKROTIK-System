package com.agon.app.root

import android.Manifest
import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.net.NetworkRequest
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.agon.app.model.ActiveNetworkStatus
import com.agon.app.model.WifiNetworkInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * Real Android SDK Network Telemetry, Wi-Fi Scanner, Network Switcher & Reconnect Controller.
 * Zero mock data: reads genuine ConnectivityManager, WifiManager, ActivityManager, and BatteryManager APIs.
 */
class NetworkMonitorManager(
    private val context: Context,
    private val tetheringController: TetheringController,
    private val shellManager: RootShellManager
) {
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val wifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager

    private val _activeNetwork = MutableStateFlow(ActiveNetworkStatus())
    val activeNetwork: StateFlow<ActiveNetworkStatus> = _activeNetwork.asStateFlow()

    private val _availableNetworks = MutableStateFlow<List<WifiNetworkInfo>>(emptyList())
    val availableNetworks: StateFlow<List<WifiNetworkInfo>> = _availableNetworks.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _lastActionMessage = MutableStateFlow<String?>(null)
    val lastActionMessage: StateFlow<String?> = _lastActionMessage.asStateFlow()

    private var scanReceiverRegistered = false
    private var networkCallbackRegistered = false

    private val scanReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action == WifiManager.SCAN_RESULTS_AVAILABLE_ACTION) {
                readScanResults()
                _isScanning.value = false
            }
        }
    }

    fun startListening() {
        if (!scanReceiverRegistered) {
            try {
                ContextCompat.registerReceiver(
                    context,
                    scanReceiver,
                    IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION),
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
                scanReceiverRegistered = true
            } catch (_: Exception) {}
        }
        if (!networkCallbackRegistered) {
            try {
                connectivityManager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: android.net.Network) { refreshNetworkStatus() }
                    override fun onLost(network: android.net.Network) { refreshNetworkStatus() }
                    override fun onCapabilitiesChanged(network: android.net.Network, nc: NetworkCapabilities) {
                        refreshNetworkStatus()
                    }
                    override fun onLinkPropertiesChanged(network: android.net.Network, lp: android.net.LinkProperties) {
                        refreshNetworkStatus()
                    }
                })
                networkCallbackRegistered = true
            } catch (_: Exception) {}
        }
        refreshNetworkStatus()
        readScanResults()
    }

    fun hasLocationOrNearbyPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val nearby = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.NEARBY_WIFI_DEVICES) == PackageManager.PERMISSION_GRANTED
        } else false
        return fine || nearby
    }

    fun refreshNetworkStatus(): ActiveNetworkStatus {
        val interfaces = tetheringController.detectInterfaces()
        val gatewayInfo = tetheringController.detectGatewayInfo()
        val hotspotActive = tetheringController.isHotspotCurrentlyActive()
        val upstreamIface = tetheringController.detectUpstreamInterface(gatewayInfo?.interfaceName)

        var transportLabel = "غير متصل"
        var isConnected = false
        var isValidated = false
        var localIp = ""
        var gwIp = ""
        var dnsList = emptyList<String>()
        var ssid = ""
        var bssid = ""
        var linkSpeed = 0
        var freq = 0
        var rssi = -127
        var level = 0

        try {
            val activeNet = connectivityManager.activeNetwork
            val caps = activeNet?.let { connectivityManager.getNetworkCapabilities(it) }
            val lp = activeNet?.let { connectivityManager.getLinkProperties(it) }

            if (caps != null) {
                isConnected = true
                isValidated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                transportLabel = when {
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "بيانات الهاتف (Cellular)"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "إيثرنت (Ethernet)"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                    else -> "متصل"
                }

                val wifiInfo: WifiInfo? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && caps.transportInfo is WifiInfo) {
                    caps.transportInfo as WifiInfo
                } else {
                    @Suppress("DEPRECATION")
                    wifiManager.connectionInfo
                }

                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && wifiInfo != null) {
                    val rawSsid = wifiInfo.ssid?.removePrefix("\"")?.removeSuffix("\"").orEmpty()
                    ssid = if (rawSsid == "<unknown ssid>") "" else rawSsid
                    bssid = wifiInfo.bssid?.takeIf { it != "02:00:00:00:00:00" }.orEmpty()
                    linkSpeed = wifiInfo.linkSpeed.coerceAtLeast(0)
                    freq = wifiInfo.frequency.coerceAtLeast(0)
                    rssi = wifiInfo.rssi
                    level = WifiManager.calculateSignalLevel(rssi, 5).coerceIn(0, 4)
                }
            }

            if (lp != null) {
                localIp = lp.linkAddresses
                    .firstOrNull { it.address is java.net.Inet4Address }
                    ?.address?.hostAddress.orEmpty()
                gwIp = lp.routes
                    .firstOrNull { it.isDefaultRoute && it.gateway is java.net.Inet4Address }
                    ?.gateway?.hostAddress.orEmpty()
                dnsList = lp.dnsServers
                    .mapNotNull { it.hostAddress }
                    .distinct()
            }
        } catch (_: Exception) {}

        val status = ActiveNetworkStatus(
            transportLabel = transportLabel,
            isConnected = isConnected,
            isInternetValidated = isValidated,
            connectedSsid = ssid,
            connectedBssid = bssid,
            localIp = localIp,
            gatewayIp = gwIp,
            dnsServers = dnsList,
            linkSpeedMbps = linkSpeed,
            frequencyMhz = freq,
            signalDbm = rssi,
            signalLevel = level,
            upstreamInterface = upstreamIface,
            hotspotInterface = gatewayInfo?.interfaceName.orEmpty(),
            hotspotGatewayIp = gatewayInfo?.gatewayIp.orEmpty(),
            isHotspotActive = hotspotActive,
            availableInterfaces = interfaces,
            lastUpdatedMs = System.currentTimeMillis()
        )
        _activeNetwork.value = status
        return status
    }

    /** Triggers a real Android Wi-Fi scan and refreshes available networks list. */
    suspend fun scanAvailableNetworks() = withContext(Dispatchers.IO) {
        _isScanning.value = true
        try {
            refreshNetworkStatus()
            @Suppress("DEPRECATION")
            val started = wifiManager.startScan()
            readScanResults()
            if (!started) {
                // On Android 9+, OS throttles scans to 4 per 2 min; still show cached genuine results
                _lastActionMessage.value = "تم تحديث القائمة (آخر نتائج المسح المتاحة من النظام)"
            } else {
                _lastActionMessage.value = "جاري تحديث الشبكات المتوفرة..."
            }
        } catch (e: SecurityException) {
            _lastActionMessage.value = "يرجى منح صلاحية الموقع / الأجهزة القريبة لمسح شبكات Wi-Fi"
        } catch (e: Exception) {
            _lastActionMessage.value = "تعذر مسح الشبكات: ${e.message ?: "خطأ غير معروف"}"
        } finally {
            _isScanning.value = false
        }
    }

    private fun readScanResults() {
        try {
            val currentSsid = _activeNetwork.value.connectedSsid
            val currentBssid = _activeNetwork.value.connectedBssid
            val results: List<ScanResult> = try {
                @Suppress("DEPRECATION")
                wifiManager.scanResults ?: emptyList()
            } catch (_: SecurityException) {
                emptyList()
            }
            val deduped = LinkedHashMap<String, WifiNetworkInfo>()
            results
                .sortedByDescending { it.level }
                .forEach { sr ->
                    val rawSsid = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        sr.wifiSsid?.toString()?.removePrefix("\"")?.removeSuffix("\"").orEmpty()
                    } else {
                        @Suppress("DEPRECATION")
                        sr.SSID.orEmpty()
                    }
                    if (rawSsid.isBlank()) return@forEach
                    val isConn = (currentSsid.isNotBlank() && rawSsid == currentSsid) ||
                        (currentBssid.isNotBlank() && sr.BSSID.equals(currentBssid, ignoreCase = true))
                    if (!deduped.containsKey(rawSsid) || isConn) {
                        deduped[rawSsid] = WifiNetworkInfo(
                            ssid = rawSsid,
                            bssid = sr.BSSID.orEmpty(),
                            signalDbm = sr.level,
                            signalLevel = WifiManager.calculateSignalLevel(sr.level, 5).coerceIn(0, 4),
                            frequencyMhz = sr.frequency,
                            security = parseSecurity(sr.capabilities.orEmpty()),
                            isConnected = isConn
                        )
                    }
                }
            _availableNetworks.value = deduped.values.sortedWith(
                compareByDescending<WifiNetworkInfo> { it.isConnected }
                    .thenByDescending { it.signalDbm }
            )
        } catch (_: Exception) {}
    }

    private fun parseSecurity(capabilities: String): String {
        val c = capabilities.uppercase()
        return when {
            c.contains("WPA3") || c.contains("SAE") -> "WPA3"
            c.contains("WPA2") || c.contains("RSN") -> "WPA2"
            c.contains("WPA") -> "WPA"
            c.contains("WEP") -> "WEP"
            else -> "مفتوحة"
        }
    }

    /** Reconnects active Wi-Fi interface cleanly (root toggle or WifiManager reconnect). */
    suspend fun reconnectWifi(): String = withContext(Dispatchers.IO) {
        val msg = if (shellManager.isRootAvailable.value) {
            shellManager.execute("svc wifi disable; sleep 1; svc wifi enable", requireRoot = true)
            "تم إعادة تشغيل Wi-Fi وإعادة الاتصال عبر Root"
        } else {
            try {
                @Suppress("DEPRECATION")
                val ok = wifiManager.reconnect()
                if (ok) "تم إرسال طلب إعادة الاتصال بالشبكة"
                else {
                    openWifiPanel()
                    "تم فتح لوحة شبكات Wi-Fi لإعادة الاتصال"
                }
            } catch (_: Exception) {
                openWifiPanel()
                "تم فتح إعدادات Wi-Fi"
            }
        }
        refreshNetworkStatus()
        _lastActionMessage.value = msg
        msg
    }

    /**
     * Switches device Wi-Fi connection to another network:
     * - Rooted devices: real direct switch via `cmd wifi connect-network`.
     * - Non-rooted Android 10+: uses system WifiNetworkSpecifier dialog (or Wi-Fi panel fallback).
     */
    suspend fun connectToNetwork(ssid: String, password: String, security: String): String =
        withContext(Dispatchers.IO) {
            val cleanSsid = ssid.trim()
            if (cleanSsid.isEmpty()) return@withContext "اسم الشبكة غير صالح"

            // Sanitize shell arguments safely for root cmd wifi
            if (shellManager.isRootAvailable.value) {
                val secType = when {
                    security.contains("WPA3", true) -> "wpa3"
                    security.contains("WPA", true) -> "wpa2"
                    else -> "open"
                }
                val safeSsid = shellSingleQuote(cleanSsid)
                val safePwd = shellSingleQuote(password)
                val cmd = if (secType == "open") {
                    "cmd wifi connect-network $safeSsid open"
                } else {
                    "cmd wifi connect-network $safeSsid $secType $safePwd"
                }
                val res = shellManager.execute(cmd, requireRoot = true)
                val ok = res.exitCode == 0 && !res.stdout.contains("error", ignoreCase = true)
                refreshNetworkStatus()
                val msg = if (ok) {
                    "تم إرسال أمر الاتصال بالشبكة: $cleanSsid"
                } else {
                    openWifiPanel()
                    "تعذر التبديل التلقائي، تم فتح لوحة Wi-Fi لاختيار $cleanSsid"
                }
                _lastActionMessage.value = msg
                return@withContext msg
            }

            // Non-root Android 10+ WifiNetworkSpecifier
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                try {
                    val specBuilder = WifiNetworkSpecifier.Builder().setSsid(cleanSsid)
                    if (password.isNotEmpty() && security != "مفتوحة") {
                        if (security.contains("WPA3", true)) {
                            specBuilder.setWpa3Passphrase(password)
                        } else {
                            specBuilder.setWpa2Passphrase(password)
                        }
                    }
                    val req = NetworkRequest.Builder()
                        .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                        .setNetworkSpecifier(specBuilder.build())
                        .build()
                    connectivityManager.requestNetwork(req, object : ConnectivityManager.NetworkCallback() {
                        override fun onAvailable(network: android.net.Network) {
                            refreshNetworkStatus()
                            _lastActionMessage.value = "تم الاتصال بالشبكة: $cleanSsid"
                        }
                        override fun onUnavailable() {
                            _lastActionMessage.value = "تعذر الاتصال بالشبكة: $cleanSsid"
                        }
                    })
                    val msg = "تم إرسال طلب الاتصال بالشبكة: $cleanSsid"
                    _lastActionMessage.value = msg
                    return@withContext msg
                } catch (_: Exception) {}
            }

            openWifiPanel()
            val msg = "تم فتح لوحة Wi-Fi للتبديل إلى $cleanSsid"
            _lastActionMessage.value = msg
            msg
        }

    private fun shellSingleQuote(value: String): String =
        "'" + value.replace("'", "'\"'\"'") + "'"

    fun openWifiPanel() {
        try {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Intent(Settings.Panel.ACTION_WIFI)
            } else {
                Intent(Settings.ACTION_WIFI_SETTINGS)
            }.apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }
            context.startActivity(intent)
        } catch (_: Exception) {}
    }

    fun clearActionMessage() { _lastActionMessage.value = null }

    /** Reads live RAM usage (MB). */
    fun getRamUsageMb(): Pair<Long, Long> {
        return try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            val totalMb = mi.totalMem / (1024L * 1024L)
            val usedMb = (mi.totalMem - mi.availMem) / (1024L * 1024L)
            usedMb to totalMb
        } catch (_: Exception) { 0L to 0L }
    }

    /** Reads live battery level (%) and temperature (°C). */
    fun getBatteryInfo(): Pair<Int, Float> {
        return try {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val tempTenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
            val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 0
            pct to (tempTenths / 10f)
        } catch (_: Exception) { 0 to 0f }
    }
}
