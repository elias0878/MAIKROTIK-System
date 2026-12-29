package com.agon.app.service

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import com.agon.app.MainActivity
import com.agon.app.MikroTikPortalApp
import com.agon.app.data.ConfigRepository
import com.agon.app.db.VoucherRepository
import com.agon.app.model.ClientSession
import com.agon.app.model.PortalConfig
import com.agon.app.model.RestrictionType
import com.agon.app.model.SmartSetupReport
import com.agon.app.model.SystemHealthSnapshot
import com.agon.app.model.VoucherStatus
import com.agon.app.receiver.PortalBootReceiver
import com.agon.app.root.ClientIdentityResolver
import com.agon.app.root.DnsmasqController
import com.agon.app.root.HookHealth
import com.agon.app.root.IptablesController
import com.agon.app.root.NetworkMonitorManager
import com.agon.app.root.RootShellManager
import com.agon.app.root.TetheringController
import com.agon.app.root.TrafficControlManager
import com.agon.app.server.DnsFilterServer
import com.agon.app.server.MikrotikHttpServer
import com.agon.app.server.TrafficDelta
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.DecimalFormat

/**
 * V4 Persistent Self-Healing Captive Portal Foreground Service.
 *
 * - Runs continuously even when the app is swiped away (onTaskRemoved alarm + START_STICKY).
 * - Automatically probes kernel capabilities (iptables-nft/legacy, conntrack, ip6tables).
 * - Restores ACTIVE authenticated sessions from SQLite on restart so usage/time never reset.
 * - Reads REAL kernel byte counters from persistent MT_ACCT_UP / MT_ACCT_DOWN chains.
 * - Immediately hard-cuts internet for expired/revoked/paused/blocked clients.
 * - Self-healing watchdog verifies HTTP socket, ip_forward, NAT/FWD/ACCT/IPv6 hooks, and repairs any drift.
 */
class CaptivePortalService : Service() {

    private val binder = LocalBinder()
    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var monitorJob: Job? = null
    private var watchdogJob: Job? = null

    private lateinit var repository: VoucherRepository
    private lateinit var configRepository: ConfigRepository
    private lateinit var shellManager: RootShellManager
    private lateinit var iptablesController: IptablesController
    private lateinit var tcManager: TrafficControlManager
    private lateinit var dnsmasqController: DnsmasqController
    private lateinit var tetheringController: TetheringController
    private lateinit var identityResolver: ClientIdentityResolver
    private lateinit var dnsFilterServer: DnsFilterServer
    private lateinit var httpServer: MikrotikHttpServer
    private lateinit var networkMonitor: NetworkMonitorManager

    private val _serviceRunning = MutableStateFlow(false)
    val serviceRunning: StateFlow<Boolean> = _serviceRunning.asStateFlow()

    private val _totalThroughputDownKbps = MutableStateFlow(0.0)
    val totalThroughputDownKbps: StateFlow<Double> = _totalThroughputDownKbps.asStateFlow()

    private val _totalThroughputUpKbps = MutableStateFlow(0.0)
    val totalThroughputUpKbps: StateFlow<Double> = _totalThroughputUpKbps.asStateFlow()

    private val _totalBytesServed = MutableStateFlow(0L)
    val totalBytesServed: StateFlow<Long> = _totalBytesServed.asStateFlow()

    private val _healthSnapshot = MutableStateFlow(SystemHealthSnapshot())
    val healthSnapshot: StateFlow<SystemHealthSnapshot> = _healthSnapshot.asStateFlow()

    private val _lastSetupReport = MutableStateFlow<SmartSetupReport?>(null)
    val lastSetupReport: StateFlow<SmartSetupReport?> = _lastSetupReport.asStateFlow()

    private var portalConfig = PortalConfig()
    private var lastAppliedConfig: PortalConfig? = null
    private var lastRuleSignature = ""
    private var lastNotificationText = ""
    private var lastLeaseRefreshMs = 0L
    private var startedAtMs = 0L
    private var selfHealCount = 0
    private var lastHealTimestamp = 0L
    private var lastHealReason = ""
    private var lastError = ""
    private val previousCounters = mutableMapOf<String, Pair<Long, Long>>()
    private var intentionalStop = false

    companion object {
        const val CHANNEL_ID = "mikrotik_captive_portal_channel"
        const val NOTIFICATION_ID = 9901
        const val ACTION_START = "com.agon.app.action.START"
        const val ACTION_STOP = "com.agon.app.action.STOP"
        const val ACTION_SMART_SETUP = "com.agon.app.action.SMART_SETUP"
        const val ACTION_HEAL_NOW = "com.agon.app.action.HEAL_NOW"

        @Volatile
        var instance: CaptivePortalService? = null

        private val _globalHealth = MutableStateFlow(SystemHealthSnapshot())
        val globalHealth: StateFlow<SystemHealthSnapshot> = _globalHealth.asStateFlow()

        private val _globalRunning = MutableStateFlow(false)
        val globalRunning: StateFlow<Boolean> = _globalRunning.asStateFlow()
    }

    inner class LocalBinder : Binder() {
        fun getService(): CaptivePortalService = this@CaptivePortalService
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onCreate() {
        super.onCreate()
        instance = this

        val app = application as MikroTikPortalApp
        repository = app.repository
        configRepository = app.configRepository
        shellManager = app.shellManager
        iptablesController = app.iptablesController
        tcManager = app.tcManager
        dnsmasqController = app.dnsmasqController
        tetheringController = app.tetheringController
        identityResolver = app.identityResolver
        dnsFilterServer = app.dnsFilterServer
        httpServer = app.httpServer
        networkMonitor = app.networkMonitor

        httpServer.onRulesDirty = {
            lastRuleSignature = ""
            applyFirewall(portalConfig, force = true)
        }
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action ?: ACTION_START) {
            ACTION_START -> {
                intentionalStop = false
                startForeground(
                    NOTIFICATION_ID,
                    buildNotification("MikroTik HotSpot V4 — نشط", "جاري تهيئة الحماية وحساب الاستهلاك...")
                )
                serviceScope.launch { configRepository.setPortalDesiredRunning(true) }
                startPortalEngine()
            }
            ACTION_SMART_SETUP -> {
                intentionalStop = false
                startForeground(
                    NOTIFICATION_ID,
                    buildNotification("MikroTik HotSpot V4", "جاري تنفيذ الإعداد التلقائي الذكي...")
                )
                serviceScope.launch {
                    configRepository.setPortalDesiredRunning(true)
                    runSmartAutoSetup()
                }
            }
            ACTION_HEAL_NOW -> {
                serviceScope.launch { performSelfHealCheck(forceRepair = true) }
            }
            ACTION_STOP -> {
                intentionalStop = true
                serviceScope.launch { configRepository.setPortalDesiredRunning(false) }
                stopPortalEngine()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Keep portal running even if the user closes/swipes away the app from Recents!
        if (!intentionalStop && _serviceRunning.value) {
            scheduleRestartAlarm(2000L)
        }
        super.onTaskRemoved(rootIntent)
    }

    private fun scheduleRestartAlarm(delayMs: Long) {
        try {
            val restartIntent = Intent(applicationContext, PortalBootReceiver::class.java).apply {
                action = PortalBootReceiver.ACTION_WATCHDOG_RESTART
            }
            val pending = PendingIntent.getBroadcast(
                applicationContext,
                9902,
                restartIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            am.setExactAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + delayMs,
                pending
            )
        } catch (_: Exception) {}
    }

    fun startPortalEngine(config: PortalConfig? = null) {
        if (_serviceRunning.value) return
        val baseConfig = config ?: configRepository.configFlow.value
        this.portalConfig = baseConfig
        _serviceRunning.value = true
        _globalRunning.value = true
        startedAtMs = System.currentTimeMillis()

        serviceScope.launch {
            try {
                val hasRoot = shellManager.checkRoot()
                if (hasRoot) {
                    iptablesController.probeCapabilities()
                    if (!tetheringController.isHotspotCurrentlyActive()) {
                        tetheringController.enableHotspot(this@CaptivePortalService, shellManager)
                    }
                }

                // Smart auto-detection of real AP interface, gateway, and upstream
                val gatewayInfo = tetheringController.detectGatewayInfo()
                val detectedAp = gatewayInfo?.interfaceName ?: baseConfig.hotspotInterface
                val detectedUpstream = tetheringController.detectUpstreamInterface(detectedAp)
                val effectiveConfig = baseConfig.copy(
                    gatewayIp = gatewayInfo?.gatewayIp ?: baseConfig.gatewayIp,
                    hotspotInterface = detectedAp,
                    upstreamInterface = detectedUpstream
                )
                portalConfig = effectiveConfig
                lastAppliedConfig = effectiveConfig
                configRepository.updateConfig(effectiveConfig)

                // Restore any active sessions from SQLite before applying firewall!
                httpServer.restoreActiveSessionsFromDb()
                // Kick any active vouchers that expired while the service was stopped
                reconcileExpiredDbVouchers()

                httpServer.start()
                syncDnsFilter()

                if (hasRoot) {
                    applyFirewall(effectiveConfig, force = true)
                    if (effectiveConfig.enableTcThrottling) {
                        tcManager.setupQdisc(effectiveConfig.hotspotInterface)
                    }
                    if (effectiveConfig.enableDnsmasqSpoofing) {
                        dnsmasqController.configureDnsmasqInterception(effectiveConfig.gatewayIp)
                    }
                }
                startMonitoringLoop()
                startWatchdogLoop()
            } catch (e: Exception) {
                lastError = e.message ?: "Start error"
            }
        }
    }

    /** One-tap Smart Auto-Setup: detects root, AP/upstream interfaces, repairs firewall & accounting, starts engine. */
    suspend fun runSmartAutoSetup(): SmartSetupReport {
        val steps = mutableListOf<String>()
        val hasRoot = shellManager.checkRoot()
        steps.add(if (hasRoot) "تم اكتشاف صلاحيات Root (${shellManager.rootMethod.value})" else "لا توجد صلاحيات Root — سيعمل الخادم بوضع العرض/البوابة فقط")

        if (hasRoot) {
            iptablesController.probeCapabilities()
            steps.add("نوع الجدار الناري: ${iptablesController.getIptablesVariant()}")
            steps.add(if (iptablesController.isIp6tablesAvailable()) "حماية IPv6 جاهزة (ip6tables)" else "ip6tables غير متوفر على النواة")
            steps.add(if (iptablesController.isConntrackBinAvailable()) "أداة conntrack متوفرة لقطع الاتصالات الفوري" else "قطع الاتصالات يعمل عبر TCP-RST + DROP (بدون conntrack)")

            if (!tetheringController.isHotspotCurrentlyActive()) {
                val enabled = tetheringController.enableHotspot(this, shellManager)
                steps.add(if (enabled) "تم تشغيل نقطة الاتصال تلقائياً" else "يرجى تشغيل نقطة الاتصال يدوياً من إعدادات الهاتف")
            } else {
                steps.add("نقطة الاتصال نشطة وجاهزة")
            }
        }

        val gw = tetheringController.detectGatewayInfo()
        val apIface = gw?.interfaceName ?: portalConfig.hotspotInterface.ifBlank { "ap0" }
        val gwIp = gw?.gatewayIp ?: portalConfig.gatewayIp.ifBlank { "192.168.43.1" }
        val upIface = tetheringController.detectUpstreamInterface(apIface)

        steps.add("الواجهة المكتشفة: $apIface | البوابة: $gwIp | الإنترنت: $upIface")

        val smartConfig = configRepository.configFlow.value.copy(
            gatewayIp = gwIp,
            hotspotInterface = apIface,
            upstreamInterface = upIface,
            smartHttpsMode = true,
            enableIpv6Guard = true,
            blockQuicAndDot = true,
            enableAutoDropUnauth = true,
            enableAutoHeal = true,
            enableNatMasquerade = true,
            strictMacBinding = true,
            autoStartOnBoot = true
        )
        configRepository.updateConfig(smartConfig)
        portalConfig = smartConfig
        lastAppliedConfig = smartConfig

        if (!_serviceRunning.value) {
            startPortalEngine(smartConfig)
            steps.add("تم تشغيل خدمة البوابة الدائمة في الخلفية")
        } else {
            httpServer.restoreActiveSessionsFromDb()
            httpServer.restart()
            if (hasRoot) {
                lastRuleSignature = ""
                applyFirewall(smartConfig, force = true)
                if (smartConfig.enableTcThrottling) tcManager.setupQdisc(apIface)
                if (smartConfig.enableDnsmasqSpoofing) dnsmasqController.configureDnsmasqInterception(gwIp)
            }
            steps.add("تمت إعادة تطبيق قواعد الحماية والمحاسبة بنجاح")
        }

        steps.add("وضع HTTPS الذكي مفعّل (بدون تحذيرات أمان SSL)")
        networkMonitor.refreshNetworkStatus()

        val report = SmartSetupReport(
            timestamp = System.currentTimeMillis(),
            success = true,
            detectedGatewayIp = gwIp,
            detectedApInterface = apIface,
            detectedUpstreamInterface = upIface,
            rootAvailable = hasRoot,
            steps = steps,
            summary = if (hasRoot) "تم الإعداد الذكي الكامل بنجاح ($apIface ← $gwIp)" else "تم ضبط البوابة على $gwIp (وضع بدون Root)"
        )
        _lastSetupReport.value = report
        return report
    }

    private fun syncDnsFilter() {
        val needsDns = configRepository.restrictionsFlow.value.any {
            it.enabled && (it.type == RestrictionType.DOMAIN || it.type == RestrictionType.KEYWORD)
        }
        if (needsDns) dnsFilterServer.start() else dnsFilterServer.stop()
    }

    private suspend fun applyFirewall(config: PortalConfig, force: Boolean = false) {
        if (!shellManager.isRootAvailable.value) return
        val allowed = httpServer.getAuthenticatedClients()
        val blocked = configRepository.blockedClientsFlow.value
        val restrictions = configRepository.restrictionsFlow.value
        val extraAp = tetheringController.detectAllHotspotInterfaces()
        val signature = buildRuleSignature(config, allowed, blocked, restrictions, extraAp)
        if (!force && signature == lastRuleSignature) return
        iptablesController.initializeCaptivePortal(
            config = config,
            allowedClients = allowed,
            blockedIps = blocked,
            httpsRedirectPort = httpServer.getHttpsRedirectPort(),
            restrictions = restrictions,
            extraApInterfaces = extraAp
        )
        lastRuleSignature = signature
    }

    private fun buildRuleSignature(
        config: PortalConfig,
        allowed: Map<String, String?>,
        blocked: Set<String>,
        restrictions: List<com.agon.app.model.ClientRestriction>,
        extraAp: List<String>
    ): String = listOf(
        config.gatewayIp, config.hotspotInterface, config.upstreamInterface, config.serverPort,
        config.enableAutoDropUnauth.toString(), config.smartHttpsMode.toString(),
        config.enableIpv6Guard.toString(), config.blockQuicAndDot.toString(),
        config.strictMacBinding.toString(), config.enableNatMasquerade.toString(),
        httpServer.getHttpsRedirectPort().toString(),
        extraAp.sorted().joinToString(","),
        allowed.entries.sortedBy { it.key }.joinToString(";") { "${it.key}=${it.value}" },
        blocked.sorted().joinToString(";"),
        restrictions.sortedBy { it.id }.joinToString(";") { "${it.id}:${it.enabled}:${it.type}:${it.clientKey}:${it.target}" }
    ).joinToString("|")

    fun stopPortalEngine() {
        _serviceRunning.value = false
        _globalRunning.value = false
        monitorJob?.cancel()
        watchdogJob?.cancel()
        previousCounters.clear()
        lastRuleSignature = ""
        lastNotificationText = ""
        httpServer.onRulesDirty = null

        serviceScope.launch {
            httpServer.stop()
            dnsFilterServer.stop()
            if (shellManager.isRootAvailable.value) {
                iptablesController.flushRules()
                tcManager.clearTc(portalConfig.hotspotInterface)
                dnsmasqController.cleanupDnsmasq()
            }
            updateHealthSnapshot(HookHealth())
        }
    }

    private fun tickDelaySeconds(): Int {
        val base = portalConfig.sessionCheckIntervalSeconds.coerceIn(3, 60)
        return if (configRepository.powerSaveFlow.value) maxOf(10, base * 2) else maxOf(4, base)
    }

    private fun startMonitoringLoop() {
        monitorJob?.cancel()
        monitorJob = serviceScope.launch {
            var lastTick = System.currentTimeMillis()
            while (isActive && _serviceRunning.value) {
                try {
                    val now = System.currentTimeMillis()
                    val elapsedSeconds = ((now - lastTick) / 1000L).coerceIn(1, 300).toInt()
                    lastTick = now

                    val liveConfig = configRepository.configFlow.value
                    if (liveConfig != lastAppliedConfig) {
                        val portOrTlsChanged = liveConfig.serverPort != lastAppliedConfig?.serverPort ||
                            liveConfig.smartHttpsMode != lastAppliedConfig?.smartHttpsMode
                        lastAppliedConfig = liveConfig
                        portalConfig = liveConfig
                        if (portOrTlsChanged || !httpServer.isHttpSocketAlive()) {
                            httpServer.restart()
                        }
                        if (shellManager.isRootAvailable.value) {
                            lastRuleSignature = ""
                            applyFirewall(liveConfig, force = true)
                            if (liveConfig.enableTcThrottling) {
                                tcManager.setupQdisc(liveConfig.hotspotInterface)
                            }
                            if (liveConfig.enableDnsmasqSpoofing) {
                                dnsmasqController.configureDnsmasqInterception(liveConfig.gatewayIp)
                            }
                        }
                    }

                    syncDnsFilter()

                    if (now - lastLeaseRefreshMs > 45_000L) {
                        identityResolver.refreshLeases()
                        networkMonitor.refreshNetworkStatus()
                        lastLeaseRefreshMs = now
                    }

                    discoverClients()
                    reconcileExpiredDbVouchers()
                    applyFirewall(portalConfig)
                    checkAndEnforceSessions(elapsedSeconds)
                } catch (e: Exception) {
                    lastError = e.message ?: "Monitor tick error"
                }
                delay(tickDelaySeconds() * 1000L)
            }
        }
    }

    /**
     * Self-Healing Watchdog: detects crashed HTTP socket, dropped/reordered netfilter hooks,
     * reset ip_forward, or changed AP interface, and repairs them automatically.
     */
    private fun startWatchdogLoop() {
        watchdogJob?.cancel()
        watchdogJob = serviceScope.launch {
            while (isActive && _serviceRunning.value) {
                delay(portalConfig.watchdogIntervalSeconds.coerceIn(6, 120) * 1000L)
                try {
                    performSelfHealCheck(forceRepair = false)
                } catch (e: Exception) {
                    lastError = e.message ?: "Watchdog error"
                }
            }
        }
    }

    suspend fun performSelfHealCheck(forceRepair: Boolean = false) {
        val reasons = mutableListOf<String>()

        // 1. Check HTTP Server Socket health
        if (!httpServer.isHttpSocketAlive()) {
            reasons.add("إعادة تشغيل خادم HTTP")
            httpServer.restart()
        }

        // 2. Check Hotspot interface / gateway drift
        val liveGw = tetheringController.detectGatewayInfo()
        if (liveGw != null && (liveGw.interfaceName != portalConfig.hotspotInterface || liveGw.gatewayIp != portalConfig.gatewayIp)) {
            val newUp = tetheringController.detectUpstreamInterface(liveGw.interfaceName)
            portalConfig = portalConfig.copy(
                hotspotInterface = liveGw.interfaceName,
                gatewayIp = liveGw.gatewayIp,
                upstreamInterface = newUp
            )
            configRepository.updateConfig(portalConfig)
            reasons.add("تحديث الواجهة (${liveGw.interfaceName})")
        }

        // 3. Check Kernel Hooks (iptables NAT / FWD / ACCT / IPv6 / ip_forward / MASQUERADE)
        var hookHealth = HookHealth()
        if (shellManager.isRootAvailable.value) {
            hookHealth = iptablesController.checkHookHealth(portalConfig)
            val needsRepair = forceRepair ||
                !hookHealth.allCoreHooksHealthy ||
                (portalConfig.enableIpv6Guard && iptablesController.isIp6tablesAvailable() && !hookHealth.ipv6HookActive) ||
                (portalConfig.enableNatMasquerade && !hookHealth.masqueradeActive)

            if (needsRepair && portalConfig.enableAutoHeal) {
                if (!hookHealth.ipForwardEnabled) reasons.add("تفعيل ip_forward")
                if (!hookHealth.natHookActive) reasons.add("استعادة MT_CAPTIVE_NAT")
                if (!hookHealth.fwdHookActive) reasons.add("استعادة MT_CAPTIVE_FWD")
                if (!hookHealth.acctUpHookActive || !hookHealth.acctDownHookActive) reasons.add("استعادة عدادات الاستهلاك")
                if (!hookHealth.ipv6HookActive) reasons.add("استعادة حماية IPv6")
                if (forceRepair && reasons.isEmpty()) reasons.add("فحص وإصلاح يدوي")

                applyFirewall(portalConfig, force = true)
                hookHealth = iptablesController.checkHookHealth(portalConfig)
            }
        }

        if (reasons.isNotEmpty()) {
            selfHealCount++
            lastHealTimestamp = System.currentTimeMillis()
            lastHealReason = reasons.joinToString(" • ")
        }

        updateHealthSnapshot(hookHealth)
    }

    private fun updateHealthSnapshot(hookHealth: HookHealth) {
        val (ramUsed, ramTotal) = networkMonitor.getRamUsageMb()
        val (batPct, batTemp) = networkMonitor.getBatteryInfo()
        val uptime = if (startedAtMs > 0L) ((System.currentTimeMillis() - startedAtMs) / 1000L).coerceAtLeast(0L) else 0L
        val snap = SystemHealthSnapshot(
            isRootAvailable = shellManager.isRootAvailable.value,
            rootMethod = shellManager.rootMethod.value,
            iptablesVariant = iptablesController.getIptablesVariant(),
            conntrackAvailable = iptablesController.isConntrackBinAvailable(),
            ip6tablesAvailable = iptablesController.isIp6tablesAvailable(),
            tcAvailable = shellManager.isRootAvailable.value,
            ipForwardEnabled = hookHealth.ipForwardEnabled,
            natHookActive = hookHealth.natHookActive,
            fwdHookActive = hookHealth.fwdHookActive,
            acctHookActive = hookHealth.acctUpHookActive && hookHealth.acctDownHookActive,
            ipv6HookActive = hookHealth.ipv6HookActive,
            httpServerAlive = httpServer.isHttpSocketAlive(),
            httpsServerAlive = httpServer.isHttpsSocketAlive(),
            dnsFilterAlive = dnsFilterServer.isRunning,
            serviceUptimeSeconds = uptime,
            selfHealCount = selfHealCount,
            lastHealTimestamp = lastHealTimestamp,
            lastHealReason = lastHealReason,
            lastError = lastError,
            lastCheckTimestamp = System.currentTimeMillis(),
            androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
            ramUsedMb = ramUsed,
            ramTotalMb = ramTotal,
            batteryPercent = batPct,
            batteryTempC = batTemp,
            smartHttpsActive = portalConfig.smartHttpsMode
        )
        _healthSnapshot.value = snap
        _globalHealth.value = snap
    }

    private suspend fun discoverClients() {
        val gateway = portalConfig.gatewayIp
        val arpEntries = tetheringController.scanArpTableWithRoot(shellManager)
            .filter { tetheringController.isInHotspotSubnet(it.first, gateway) }
        val ipSet = arpEntries.map { it.first }.toSet()
        for ((ip, mac) in arpEntries) {
            httpServer.ensureClientSession(ip, mac, identityResolver.hostnameFor(mac))
        }
        httpServer.removeStaleClientSessions(ipSet)
    }

    private suspend fun reconcileExpiredDbVouchers() {
        val expired = repository.reconcileExpiredActiveVouchers()
        if (expired.isEmpty()) return
        val sessions = httpServer.activeSessions.value
        for (v in expired) {
            val matchingIps = sessions.filterValues { it.voucherCode.equals(v.code, ignoreCase = true) }.keys.toMutableSet()
            v.boundIp?.takeIf { it.isNotBlank() }?.let { matchingIps.add(it) }
            for (ip in matchingIps) {
                val mac = sessions[ip]?.macAddress ?: v.boundMac
                iptablesController.revokeAccess(ip, mac)
                tcManager.removeBandwidthLimit(portalConfig.hotspotInterface, ip)
                httpServer.manuallyDisconnectClient(ip)
                previousCounters.remove(ip)
            }
        }
        lastRuleSignature = ""
        applyFirewall(portalConfig, force = true)
    }

    private suspend fun checkAndEnforceSessions(elapsedSeconds: Int) {
        val activeSessions = httpServer.activeSessions.value
        val iptablesCounters = if (shellManager.isRootAvailable.value) {
            iptablesController.fetchTrafficCounters()
        } else emptyMap()

        val updates = mutableMapOf<String, TrafficDelta>()
        var totalDownThisTick = 0L
        var totalUpThisTick = 0L
        val currentActiveIps = activeSessions.filterValues { it.isAuthenticated }.keys
        previousCounters.keys.retainAll(currentActiveIps)

        for ((ip, session) in activeSessions) {
            if (!session.isAuthenticated) continue
            val code = session.voucherCode ?: continue
            val voucher = repository.getVoucherByCode(code)
            if (voucher == null || voucher.isExpired || voucher.status == VoucherStatus.REVOKED || voucher.status == VoucherStatus.PAUSED) {
                revokeAndKick(ip, session)
                continue
            }

            val hwCounters = iptablesCounters[ip]
            val deltaDown: Long
            val deltaUp: Long
            if (hwCounters != null) {
                val prev = previousCounters[ip]
                if (prev == null) {
                    deltaDown = hwCounters.first
                    deltaUp = hwCounters.second
                } else {
                    // Safe monotonic delta (handles counter reset cleanly)
                    deltaDown = if (hwCounters.first >= prev.first) hwCounters.first - prev.first else hwCounters.first
                    deltaUp = if (hwCounters.second >= prev.second) hwCounters.second - prev.second else hwCounters.second
                }
                previousCounters[ip] = hwCounters
            } else if (portalConfig.simulateTrafficInDemo) {
                deltaDown = ((25 + (ip.hashCode().let { if (it < 0) -it else it } % 90)) * 1024L)
                deltaUp = ((8 + (ip.hashCode().let { if (it < 0) -it else it } % 25)) * 1024L)
            } else {
                deltaDown = 0L
                deltaUp = 0L
            }

            totalDownThisTick += deltaDown
            totalUpThisTick += deltaUp
            val safeElapsed = elapsedSeconds.coerceAtLeast(1)
            val rateDownKbps = (deltaDown * 8.0) / (safeElapsed * 1000.0)
            val rateUpKbps = (deltaUp * 8.0) / (safeElapsed * 1000.0)
            updates[ip] = TrafficDelta(deltaDown, deltaUp, rateDownKbps, rateUpKbps)

            val updatedVoucher = repository.updateVoucherUsage(
                code = code,
                deltaBytesDown = deltaDown,
                deltaBytesUp = deltaUp,
                deltaSeconds = elapsedSeconds.toLong()
            )
            if (updatedVoucher != null && (updatedVoucher.status == VoucherStatus.EXPIRED || updatedVoucher.isExpired)) {
                revokeAndKick(ip, session)
            }
        }

        httpServer.updateClientTrafficStatsBatch(updates)

        val safeSec = elapsedSeconds.coerceAtLeast(1)
        val totalDownRate = (totalDownThisTick * 8.0) / (safeSec * 1000.0)
        val totalUpRate = (totalUpThisTick * 8.0) / (safeSec * 1000.0)
        _totalThroughputDownKbps.value = totalDownRate
        _totalThroughputUpKbps.value = totalUpRate
        _totalBytesServed.value = _totalBytesServed.value + (totalDownThisTick + totalUpThisTick)

        val df = DecimalFormat("#.##")
        val activeCount = activeSessions.values.count { it.isAuthenticated }
        val healSuffix = if (selfHealCount > 0) " | إصلاح: $selfHealCount" else ""
        val text = "نشط: $activeCount | ⬇ ${df.format(totalDownRate)} | ⬆ ${df.format(totalUpRate)} Kbps$healSuffix"
        if (text != lastNotificationText) {
            lastNotificationText = text
            val notifManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notifManager.notify(NOTIFICATION_ID, buildNotification("MikroTik HotSpot V4 — يعمل", text))
        }
    }

    private suspend fun revokeAndKick(ip: String, session: ClientSession) {
        if (shellManager.isRootAvailable.value) {
            iptablesController.revokeAccess(ip, session.macAddress)
        }
        tcManager.removeBandwidthLimit(portalConfig.hotspotInterface, ip)
        httpServer.manuallyDisconnectClient(ip)
        previousCounters.remove(ip)
        lastRuleSignature = ""
        applyFirewall(portalConfig, force = true)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "MikroTik HotSpot V4",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "بوابة الهوتسبوت الدائمة مع المراقبة والإصلاح الذاتي"
                setShowBadge(false)
            }
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(title: String, content: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(content)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    override fun onDestroy() {
        if (!intentionalStop && _serviceRunning.value) {
            scheduleRestartAlarm(2000L)
        }
        stopPortalEngine()
        instance = null
        super.onDestroy()
    }
}
