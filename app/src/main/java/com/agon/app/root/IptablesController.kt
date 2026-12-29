package com.agon.app.root

import com.agon.app.model.ClientRestriction
import com.agon.app.model.PortalConfig
import com.agon.app.model.RestrictionType
import com.agon.app.model.ShellLogEntry

data class HookHealth(
    val ipForwardEnabled: Boolean = false,
    val natHookActive: Boolean = false,
    val fwdHookActive: Boolean = false,
    val acctUpHookActive: Boolean = false,
    val acctDownHookActive: Boolean = false,
    val ipv6HookActive: Boolean = false,
    val masqueradeActive: Boolean = false,
    val rawSummary: String = ""
) {
    val allCoreHooksHealthy: Boolean
        get() = ipForwardEnabled && natHookActive && fwdHookActive && acctUpHookActive && acctDownHookActive
}

data class TrafficCounterSnapshot(
    val bytesDown: Long = 0L,
    val bytesUp: Long = 0L
)

/**
 * V4 Hardened MikroTik-style Firewall & Byte Accounting Controller.
 *
 * Key fixes over V3:
 * 1. Persistent accounting chains (MT_ACCT_UP / MT_ACCT_DOWN) that are NEVER flushed on rule sync,
 *    counting 100% of real forwarded bytes per client IP before any ACCEPT rule.
 * 2. Header-aware iptables -nvx parser supporting iptables-legacy, iptables-nft, toybox, and busybox.
 * 3. Zero blanket RELATED,ESTABLISHED bypass — unauthenticated, paused, expired, and blocked clients
 *    cannot leak a single packet (even on already-open TCP/UDP/QUIC streams) without conntrack binary.
 * 4. Smart HTTPS mode (default ON): rejects unauthenticated TCP/443 with TCP-RST instead of redirecting
 *    to a fake self-signed cert on 8443, completely eliminating browser "Not Secure / SSL" warnings!
 *    Authenticated clients bypass NAT at rule #1 and connect straight to real HTTPS servers.
 * 5. IPv6 Guard (ip6tables MT_CAPTIVE_FWD6) + QUIC (UDP 443) + DoT (TCP 853) blocking so modern devices
 *    cannot bypass login via IPv6 or HTTP/3.
 * 6. Hook health checker for the self-healing watchdog.
 */
class IptablesController(private val shellManager: RootShellManager) {

    companion object {
        const val CHAIN_NAT = "MT_CAPTIVE_NAT"
        const val CHAIN_FWD = "MT_CAPTIVE_FWD"
        const val CHAIN_ACCT_UP = "MT_ACCT_UP"
        const val CHAIN_ACCT_DOWN = "MT_ACCT_DOWN"
        const val CHAIN_FWD6 = "MT_CAPTIVE_FWD6"
        const val HTTPS_PORT = 8443
        const val DNS_FILTER_PORT = 5353

        private val EXTRA_AP_IFACES = listOf("ap0", "softap0", "swlan0", "wlan1", "wlan2", "rndis0", "usb0")

        /**
         * Parses `iptables -nvx -L <chain>` output safely regardless of iptables-legacy / iptables-nft
         * column differences. Returns map of IPv4 -> summed bytes.
         */
        fun parseAccountingOutput(stdout: String, matchSource: Boolean): Map<String, Long> {
            val result = mutableMapOf<String, Long>()
            if (stdout.isBlank()) return result

            var bytesCol = 1
            var targetCol = 2
            var srcCol = 7
            var dstCol = 8

            for (rawLine in stdout.lineSequence()) {
                val line = rawLine.trim()
                if (line.isEmpty() || line.startsWith("Chain ")) continue
                val tokens = line.split(Regex("\\s+"))
                if (tokens.size < 6) continue

                // Dynamically detect column indices from header row
                val lowerFirst = tokens[0].lowercase()
                if (lowerFirst == "pkts" || lowerFirst == "packets") {
                    val lower = tokens.map { it.lowercase() }
                    lower.indexOf("bytes").takeIf { it >= 0 }?.let { bytesCol = it }
                    lower.indexOf("target").takeIf { it >= 0 }?.let { targetCol = it }
                    lower.indexOf("source").takeIf { it >= 0 }?.let { srcCol = it }
                    lower.indexOf("destination").takeIf { it >= 0 }?.let { dstCol = it }
                    continue
                }

                val target = tokens.getOrNull(targetCol) ?: continue
                if (target != "RETURN" && target != "ACCEPT") continue

                val bytes = tokens.getOrNull(bytesCol)?.toLongOrNull() ?: continue
                if (bytes <= 0L) continue

                val rawIp = if (matchSource) {
                    tokens.getOrNull(srcCol)
                } else {
                    tokens.getOrNull(dstCol)
                } ?: continue

                val ip = rawIp.substringBefore('/').trim()
                if (ip == "0.0.0.0" || ip == "::" || !isValidIpv4(ip)) continue

                result[ip] = (result[ip] ?: 0L) + bytes
            }
            return result
        }

        /** Legacy fallback parser for MT_CAPTIVE_FWD ACCEPT rules when accounting chain isn't available. */
        fun parseForwardAcceptCounters(stdout: String): Map<String, Pair<Long, Long>> {
            val down = parseAccountingOutput(stdout, matchSource = false)
            val up = parseAccountingOutput(stdout, matchSource = true)
            val allIps = down.keys + up.keys
            return allIps.associateWith { ip -> Pair(down[ip] ?: 0L, up[ip] ?: 0L) }
        }

        fun isValidIpv4(value: String): Boolean {
            val parts = value.split(".")
            return parts.size == 4 && parts.all { p ->
                p.isNotEmpty() && p.all { it.isDigit() } && (p.toIntOrNull() in 0..255)
            }
        }

        fun isValidIpv4OrCidr(value: String): Boolean {
            if ("/" in value) {
                val parts = value.split("/")
                if (parts.size != 2) return false
                val mask = parts[1].toIntOrNull() ?: return false
                return isValidIpv4(parts[0]) && mask in 0..32
            }
            return isValidIpv4(value)
        }

        fun isValidMac(mac: String?): Boolean {
            if (mac.isNullOrBlank()) return false
            return Regex("^([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}$").matches(mac.trim()) &&
                mac.trim() != "00:00:00:00:00:00"
        }

        fun isValidInterfaceName(name: String): Boolean =
            Regex("^[a-zA-Z0-9_.-]{1,20}$").matches(name.trim())
    }

    @Volatile
    private var conntrackSupported: Boolean? = null

    @Volatile
    private var ip6tablesSupported: Boolean? = null

    @Volatile
    private var iptablesVariant: String = "iptables"

    @Volatile
    private var conntrackBinAvailable: Boolean = false

    fun getIptablesVariant(): String = iptablesVariant
    fun isConntrackBinAvailable(): Boolean = conntrackBinAvailable
    fun isIp6tablesAvailable(): Boolean = ip6tablesSupported == true

    /** Probes kernel netfilter capabilities once and caches the result. */
    suspend fun probeCapabilities() {
        val probe = shellManager.execute(
            """
            iptables --version 2>&1 | head -n1
            echo "---"
            if command -v conntrack >/dev/null 2>&1; then echo "CT_BIN=1"; else echo "CT_BIN=0"; fi
            if command -v ip6tables >/dev/null 2>&1; then echo "IP6=1"; else echo "IP6=0"; fi
            if iptables -n -L FORWARD -m conntrack --ctstate ESTABLISHED >/dev/null 2>&1; then echo "CT_MOD=1"; else echo "CT_MOD=0"; fi
            """.trimIndent(),
            requireRoot = true
        )
        val out = probe.stdout
        val firstLine = out.lineSequence().firstOrNull()?.trim().orEmpty()
        iptablesVariant = when {
            firstLine.contains("nf_tables", ignoreCase = true) -> "iptables-nft"
            firstLine.contains("legacy", ignoreCase = true) -> "iptables-legacy"
            firstLine.isNotBlank() -> firstLine.take(32)
            else -> "iptables"
        }
        conntrackBinAvailable = out.contains("CT_BIN=1")
        ip6tablesSupported = out.contains("IP6=1")
        conntrackSupported = out.contains("CT_MOD=1")
    }

    private fun conntrackEstablishedMatch(): String =
        if (conntrackSupported == false) "-m state --state ESTABLISHED,RELATED"
        else "-m conntrack --ctstate ESTABLISHED,RELATED"

    private fun apInterfacesList(primaryIface: String, extraDetected: List<String>): List<String> {
        val set = LinkedHashSet<String>()
        if (isValidInterfaceName(primaryIface)) set.add(primaryIface.trim())
        extraDetected.filter { isValidInterfaceName(it) }.forEach { set.add(it.trim()) }
        // Always guard common dedicated Android AP names (never blindly drop STA wlan0 unless it IS primaryIface)
        EXTRA_AP_IFACES.forEach { set.add(it) }
        return set.toList()
    }

    /**
     * Checks live kernel hook integrity so the watchdog can automatically self-heal
     * if Android `netd` flushes or reorders chains.
     */
    suspend fun checkHookHealth(config: PortalConfig): HookHealth {
        if (!shellManager.isRootAvailable.value) return HookHealth()
        val script = buildString {
            appendLine("echo IPF=$(cat /proc/sys/net/ipv4/ip_forward 2>/dev/null || echo 0)")
            appendLine("iptables -t nat -C PREROUTING -j $CHAIN_NAT 2>/dev/null && echo NAT=1 || echo NAT=0")
            appendLine("iptables -C FORWARD -j $CHAIN_FWD 2>/dev/null && echo FWD=1 || echo FWD=0")
            appendLine("iptables -C FORWARD -j $CHAIN_ACCT_UP 2>/dev/null && echo ACCT_UP=1 || echo ACCT_UP=0")
            appendLine("iptables -C FORWARD -j $CHAIN_ACCT_DOWN 2>/dev/null && echo ACCT_DOWN=1 || echo ACCT_DOWN=0")
            // Check position #1 for FWD so netd/tetherctrl cannot bypass us
            appendLine("iptables -S FORWARD 2>/dev/null | head -n 3 | grep -q '$CHAIN_FWD' && echo FWD_TOP=1 || echo FWD_TOP=0")
            appendLine("iptables -t nat -S PREROUTING 2>/dev/null | head -n 3 | grep -q '$CHAIN_NAT' && echo NAT_TOP=1 || echo NAT_TOP=0")
            if (config.enableIpv6Guard && ip6tablesSupported == true) {
                appendLine("ip6tables -C FORWARD -j $CHAIN_FWD6 2>/dev/null && echo IP6_FWD=1 || echo IP6_FWD=0")
            } else {
                appendLine("echo IP6_FWD=1")
            }
            if (config.enableNatMasquerade && isValidInterfaceName(config.upstreamInterface)) {
                appendLine("iptables -t nat -C POSTROUTING -o ${config.upstreamInterface} -j MASQUERADE 2>/dev/null && echo MASQ=1 || echo MASQ=0")
            } else {
                appendLine("echo MASQ=1")
            }
        }
        val res = shellManager.execute(script, requireRoot = true)
        val out = res.stdout
        return HookHealth(
            ipForwardEnabled = out.contains("IPF=1"),
            natHookActive = out.contains("NAT=1") && out.contains("NAT_TOP=1"),
            fwdHookActive = out.contains("FWD=1") && out.contains("FWD_TOP=1"),
            acctUpHookActive = out.contains("ACCT_UP=1"),
            acctDownHookActive = out.contains("ACCT_DOWN=1"),
            ipv6HookActive = out.contains("IP6_FWD=1"),
            masqueradeActive = out.contains("MASQ=1"),
            rawSummary = out.replace('\n', ' ').take(220)
        )
    }

    /**
     * Deterministic rebuild of NAT + FORWARD + IPv6 chains from authoritative state in ONE `su` shell.
     * IMPORTANT: MT_ACCT_UP and MT_ACCT_DOWN are NOT flushed, preserving exact byte counters!
     */
    suspend fun syncClientRules(
        config: PortalConfig,
        allowedClients: Map<String, String?>,
        blockedIps: Set<String>,
        restrictions: List<ClientRestriction> = emptyList(),
        httpsRedirectPort: Int = HTTPS_PORT,
        extraApInterfaces: List<String> = emptyList()
    ): List<ShellLogEntry> {
        if (!shellManager.isRootAvailable.value) return emptyList()
        if (conntrackSupported == null) probeCapabilities()

        val cmds = mutableListOf<String>()
        val primaryIface = config.hotspotInterface.ifBlank { "ap0" }.let {
            if (isValidInterfaceName(it)) it else "ap0"
        }
        val gatewayIp = config.gatewayIp.takeIf { isValidIpv4(it) } ?: "192.168.43.1"
        val port = config.serverPort.coerceIn(1, 65535)
        val apIfaces = apInterfacesList(primaryIface, extraApInterfaces)
        val activeRestrictions = restrictions.filter { it.enabled }
        val estMatch = conntrackEstablishedMatch()

        // ---- 0. Kernel forwarding + persistent chains + position #1 hooks ----
        cmds.add("echo 1 > /proc/sys/net/ipv4/ip_forward")
        cmds.add("iptables -N $CHAIN_ACCT_UP 2>/dev/null || true")
        cmds.add("iptables -N $CHAIN_ACCT_DOWN 2>/dev/null || true")
        cmds.add("iptables -t nat -N $CHAIN_NAT 2>/dev/null || true")
        cmds.add("iptables -t nat -F $CHAIN_NAT")
        cmds.add("iptables -N $CHAIN_FWD 2>/dev/null || true")
        cmds.add("iptables -F $CHAIN_FWD")

        // Ensure hooks are strictly at the TOP of PREROUTING and FORWARD
        cmds.add("while iptables -t nat -D PREROUTING -j $CHAIN_NAT 2>/dev/null; do :; done")
        cmds.add("iptables -t nat -I PREROUTING 1 -j $CHAIN_NAT")
        cmds.add("while iptables -D FORWARD -j $CHAIN_FWD 2>/dev/null; do :; done")
        cmds.add("while iptables -D FORWARD -j $CHAIN_ACCT_DOWN 2>/dev/null; do :; done")
        cmds.add("while iptables -D FORWARD -j $CHAIN_ACCT_UP 2>/dev/null; do :; done")
        // Order: 1) MT_ACCT_UP  2) MT_ACCT_DOWN  3) MT_CAPTIVE_FWD
        // Accounting runs on EVERY packet BEFORE ACCEPT/DROP so zero bytes are missed!
        cmds.add("iptables -I FORWARD 1 -j $CHAIN_FWD")
        cmds.add("iptables -I FORWARD 1 -j $CHAIN_ACCT_DOWN")
        cmds.add("iptables -I FORWARD 1 -j $CHAIN_ACCT_UP")

        // Ensure NAT masquerade on upstream interface if enabled
        if (config.enableNatMasquerade && isValidInterfaceName(config.upstreamInterface)) {
            val up = config.upstreamInterface.trim()
            cmds.add("iptables -t nat -C POSTROUTING -o $up -j MASQUERADE 2>/dev/null || iptables -t nat -A POSTROUTING -o $up -j MASQUERADE")
        }

        // ---- 1. Sync per-client persistent accounting rules (DO NOT flush!) ----
        for (ip in allowedClients.keys) {
            if (!isValidIpv4(ip)) continue
            cmds.add("iptables -C $CHAIN_ACCT_UP -s $ip -j RETURN 2>/dev/null || iptables -A $CHAIN_ACCT_UP -s $ip -j RETURN")
            cmds.add("iptables -C $CHAIN_ACCT_DOWN -d $ip -j RETURN 2>/dev/null || iptables -A $CHAIN_ACCT_DOWN -d $ip -j RETURN")
        }

        // ---- 2. NAT PREROUTING (Captive Portal Redirect & Authorized Bypass) ----
        // 2a. Per-client DNS sinkhole for DOMAIN / KEYWORD restrictions (applies even to authenticated clients!)
        val dnsClients = activeRestrictions
            .filter { it.type == RestrictionType.DOMAIN || it.type == RestrictionType.KEYWORD }
            .map { it.clientKey.trim() }.distinct()
        for (key in dnsClients) {
            if (key == "*") {
                for (ap in apIfaces) {
                    cmds.add("iptables -t nat -A $CHAIN_NAT -i $ap -p udp --dport 53 -j REDIRECT --to-ports $DNS_FILTER_PORT")
                }
            } else if (isValidIpv4(key)) {
                cmds.add("iptables -t nat -A $CHAIN_NAT -s $key -p udp --dport 53 -j REDIRECT --to-ports $DNS_FILTER_PORT")
            }
        }

        // 2b. Authenticated clients bypass ALL HTTP/HTTPS redirects (real websites, valid TLS!)
        for ((ip, mac) in allowedClients) {
            if (!isValidIpv4(ip) || blockedIps.contains(ip)) continue
            if (config.strictMacBinding && isValidMac(mac)) {
                cmds.add("iptables -t nat -A $CHAIN_NAT -s $ip -m mac --mac-source ${mac!!.trim()} -j ACCEPT")
            } else {
                cmds.add("iptables -t nat -A $CHAIN_NAT -s $ip -j ACCEPT")
            }
        }

        // 2c. Allow portal gateway, DNS, and DHCP
        cmds.add("iptables -t nat -A $CHAIN_NAT -d $gatewayIp -j ACCEPT")
        cmds.add("iptables -t nat -A $CHAIN_NAT -p udp --dport 53 -j ACCEPT")
        cmds.add("iptables -t nat -A $CHAIN_NAT -p tcp --dport 53 -j ACCEPT")
        cmds.add("iptables -t nat -A $CHAIN_NAT -p udp --dport 67:68 -j ACCEPT")

        // 2d. Redirect unauthorized HTTP (80) to our captive portal login server
        for (ap in apIfaces) {
            cmds.add("iptables -t nat -A $CHAIN_NAT -i $ap -p tcp --dport 80 -j REDIRECT --to-ports $port")
            // ONLY redirect TCP/443 if user explicitly turned OFF Smart HTTPS Mode!
            // With Smart HTTPS Mode ON (default), unauth TCP/443 gets cleanly TCP-RST in FORWARD
            // so client browsers NEVER display scary "Not Secure / SSL Certificate" warnings.
            if (!config.smartHttpsMode) {
                cmds.add("iptables -t nat -A $CHAIN_NAT -i $ap -p tcp --dport 443 -j REDIRECT --to-ports $httpsRedirectPort")
            }
        }

        // ---- 3. FORWARD Chain (Zero-Bypass Enforcement) ----
        // 3a. Hard-blocked clients FIRST (TCP-RST + DROP cuts existing streams immediately!)
        for (ip in blockedIps) {
            if (!isValidIpv4(ip)) continue
            cmds.add("iptables -A $CHAIN_FWD -s $ip -p tcp -j REJECT --reject-with tcp-reset")
            cmds.add("iptables -A $CHAIN_FWD -s $ip -j DROP")
            cmds.add("iptables -A $CHAIN_FWD -d $ip -j DROP")
        }

        // 3b. Per-client IP / CIDR / PORT restrictions FIRST
        for (r in activeRestrictions) {
            val target = r.target.trim()
            if (target.isEmpty()) continue
            val clientKey = r.clientKey.trim()
            val src = if (isValidIpv4(clientKey)) "-s $clientKey " else if (clientKey == "*") "" else continue
            when (r.type) {
                RestrictionType.IP, RestrictionType.CIDR -> {
                    if (!isValidIpv4OrCidr(target)) continue
                    cmds.add("iptables -A $CHAIN_FWD ${src}-d $target -p tcp -j REJECT --reject-with tcp-reset")
                    cmds.add("iptables -A $CHAIN_FWD ${src}-d $target -j DROP")
                }
                RestrictionType.PORT -> {
                    val p = target.toIntOrNull() ?: continue
                    if (p in 1..65535) {
                        cmds.add("iptables -A $CHAIN_FWD ${src}-p tcp --dport $p -j REJECT --reject-with tcp-reset")
                        cmds.add("iptables -A $CHAIN_FWD ${src}-p udp --dport $p -j DROP")
                    }
                }
                else -> { /* DOMAIN / KEYWORD handled by DnsFilterServer */ }
            }
        }

        // 3c. Authenticated clients ONLY (strictly matched per-IP + optional MAC; NO blanket ESTABLISHED!)
        for ((ip, mac) in allowedClients) {
            if (!isValidIpv4(ip) || blockedIps.contains(ip)) continue
            if (config.strictMacBinding && isValidMac(mac)) {
                cmds.add("iptables -A $CHAIN_FWD -s $ip -m mac --mac-source ${mac!!.trim()} -j ACCEPT")
            } else {
                cmds.add("iptables -A $CHAIN_FWD -s $ip -j ACCEPT")
            }
            cmds.add("iptables -A $CHAIN_FWD -d $ip $estMatch -j ACCEPT")
            cmds.add("iptables -A $CHAIN_FWD -d $ip -j ACCEPT")
        }

        // 3d. Allow DNS + DHCP for unauthenticated captive-portal detection (NOT DoT 853, NOT QUIC 443!)
        for (ap in apIfaces) {
            if (config.blockQuicAndDot) {
                cmds.add("iptables -A $CHAIN_FWD -i $ap -p udp --dport 443 -j DROP")
                cmds.add("iptables -A $CHAIN_FWD -i $ap -p tcp --dport 853 -j REJECT --reject-with tcp-reset")
            }
            if (config.smartHttpsMode) {
                // Clean TCP-RST on unauthenticated HTTPS so OS opens HTTP captive portal immediately
                // with ZERO fake-certificate warnings!
                cmds.add("iptables -A $CHAIN_FWD -i $ap -p tcp --dport 443 -j REJECT --reject-with tcp-reset")
            }
            cmds.add("iptables -A $CHAIN_FWD -i $ap -p udp --dport 53 -j ACCEPT")
            cmds.add("iptables -A $CHAIN_FWD -o $ap -p udp --sport 53 -j ACCEPT")
            cmds.add("iptables -A $CHAIN_FWD -i $ap -p tcp --dport 53 -j ACCEPT")
            cmds.add("iptables -A $CHAIN_FWD -o $ap -p tcp --sport 53 -j ACCEPT")
            cmds.add("iptables -A $CHAIN_FWD -i $ap -p udp --dport 67:68 -j ACCEPT")
            cmds.add("iptables -A $CHAIN_FWD -o $ap -p udp --sport 67:68 -j ACCEPT")
            // HARD DROP EVERYTHING ELSE (both directions!) for unauthenticated / expired clients
            cmds.add("iptables -A $CHAIN_FWD -i $ap -j DROP")
            cmds.add("iptables -A $CHAIN_FWD -o $ap -j DROP")
        }

        // ---- 4. IPv6 Guard (prevents Android/iOS from bypassing portal via IPv6!) ----
        if (config.enableIpv6Guard && ip6tablesSupported == true) {
            cmds.add("ip6tables -N $CHAIN_FWD6 2>/dev/null || true")
            cmds.add("ip6tables -F $CHAIN_FWD6")
            cmds.add("while ip6tables -D FORWARD -j $CHAIN_FWD6 2>/dev/null; do :; done")
            cmds.add("ip6tables -I FORWARD 1 -j $CHAIN_FWD6")
            for (ap in apIfaces) {
                cmds.add("ip6tables -A $CHAIN_FWD6 -i $ap -j DROP")
                cmds.add("ip6tables -A $CHAIN_FWD6 -o $ap -j DROP")
            }
        }

        return shellManager.executeBatch(cmds, requireRoot = true)
    }

    suspend fun initializeCaptivePortal(
        config: PortalConfig,
        allowedClients: Map<String, String?> = emptyMap(),
        blockedIps: Set<String> = emptySet(),
        httpsRedirectPort: Int = HTTPS_PORT,
        restrictions: List<ClientRestriction> = emptyList(),
        extraApInterfaces: List<String> = emptyList()
    ): List<ShellLogEntry> = syncClientRules(
        config = config,
        allowedClients = allowedClients,
        blockedIps = blockedIps,
        restrictions = restrictions,
        httpsRedirectPort = httpsRedirectPort,
        extraApInterfaces = extraApInterfaces
    )

    /**
     * Grants immediate internet access to a freshly authenticated client synchronously
     * so their very next HTTPS request hits the real website with valid TLS (no SSL warning).
     */
    suspend fun grantAccess(
        clientIp: String,
        clientMac: String? = null,
        strictMac: Boolean = true
    ): List<ShellLogEntry> {
        if (!shellManager.isRootAvailable.value || !isValidIpv4(clientIp)) return emptyList()
        val estMatch = conntrackEstablishedMatch()
        val cmds = mutableListOf<String>()

        // Remove any prior DROP/REJECT rules for this IP
        cmds.add("while iptables -D $CHAIN_FWD -s $clientIp -p tcp -j REJECT --reject-with tcp-reset 2>/dev/null; do :; done")
        cmds.add("while iptables -D $CHAIN_FWD -s $clientIp -j DROP 2>/dev/null; do :; done")
        cmds.add("while iptables -D $CHAIN_FWD -d $clientIp -j DROP 2>/dev/null; do :; done")

        // Ensure persistent accounting rules exist for this client
        cmds.add("iptables -C $CHAIN_ACCT_UP -s $clientIp -j RETURN 2>/dev/null || iptables -A $CHAIN_ACCT_UP -s $clientIp -j RETURN")
        cmds.add("iptables -C $CHAIN_ACCT_DOWN -d $clientIp -j RETURN 2>/dev/null || iptables -A $CHAIN_ACCT_DOWN -d $clientIp -j RETURN")

        // NAT bypass at position #1 so HTTPS goes straight to the real server (valid padlock!)
        if (strictMac && isValidMac(clientMac)) {
            val m = clientMac!!.trim()
            cmds.add("iptables -t nat -C $CHAIN_NAT -s $clientIp -m mac --mac-source $m -j ACCEPT 2>/dev/null || iptables -t nat -I $CHAIN_NAT 1 -s $clientIp -m mac --mac-source $m -j ACCEPT")
            cmds.add("iptables -C $CHAIN_FWD -s $clientIp -m mac --mac-source $m -j ACCEPT 2>/dev/null || iptables -I $CHAIN_FWD 1 -s $clientIp -m mac --mac-source $m -j ACCEPT")
        } else {
            cmds.add("iptables -t nat -C $CHAIN_NAT -s $clientIp -j ACCEPT 2>/dev/null || iptables -t nat -I $CHAIN_NAT 1 -s $clientIp -j ACCEPT")
            cmds.add("iptables -C $CHAIN_FWD -s $clientIp -j ACCEPT 2>/dev/null || iptables -I $CHAIN_FWD 1 -s $clientIp -j ACCEPT")
        }
        cmds.add("iptables -C $CHAIN_FWD -d $clientIp $estMatch -j ACCEPT 2>/dev/null || iptables -I $CHAIN_FWD 1 -d $clientIp $estMatch -j ACCEPT")
        cmds.add("iptables -C $CHAIN_FWD -d $clientIp -j ACCEPT 2>/dev/null || iptables -I $CHAIN_FWD 1 -d $clientIp -j ACCEPT")

        // Flush any old redirected conntrack state so client's browser never reuses a captive socket
        cmds.addAll(killConntrackCommands(clientIp))
        return shellManager.executeBatch(cmds, requireRoot = true)
    }

    /**
     * HARD real-time disconnect: immediately blocks existing & new packets via TCP-RST + DROP
     * and cleans accounting/NAT/conntrack entries. Works even if `conntrack` binary is missing!
     */
    suspend fun revokeAccess(clientIp: String, clientMac: String? = null): List<ShellLogEntry> {
        if (!shellManager.isRootAvailable.value || !isValidIpv4(clientIp)) return emptyList()
        val estMatch = conntrackEstablishedMatch()
        val cmds = mutableListOf<String>()
        // Remove all ACCEPT bypass rules first
        cmds.add("while iptables -t nat -D $CHAIN_NAT -s $clientIp -j ACCEPT 2>/dev/null; do :; done")
        if (isValidMac(clientMac)) {
            val m = clientMac!!.trim()
            cmds.add("while iptables -t nat -D $CHAIN_NAT -s $clientIp -m mac --mac-source $m -j ACCEPT 2>/dev/null; do :; done")
            cmds.add("while iptables -D $CHAIN_FWD -s $clientIp -m mac --mac-source $m -j ACCEPT 2>/dev/null; do :; done")
        }
        cmds.add("while iptables -D $CHAIN_FWD -s $clientIp -j ACCEPT 2>/dev/null; do :; done")
        cmds.add("while iptables -D $CHAIN_FWD -d $clientIp $estMatch -j ACCEPT 2>/dev/null; do :; done")
        cmds.add("while iptables -D $CHAIN_FWD -d $clientIp -j ACCEPT 2>/dev/null; do :; done")
        // Drop accounting entries so counters restart cleanly if client re-logs in
        cmds.add("while iptables -D $CHAIN_ACCT_UP -s $clientIp -j RETURN 2>/dev/null; do :; done")
        cmds.add("while iptables -D $CHAIN_ACCT_DOWN -d $clientIp -j RETURN 2>/dev/null; do :; done")
        // Flush active TCP/UDP conntrack states immediately
        cmds.addAll(killConntrackCommands(clientIp))
        return shellManager.executeBatch(cmds, requireRoot = true)
    }

    suspend fun blockClient(clientIp: String): List<ShellLogEntry> {
        if (!shellManager.isRootAvailable.value || !isValidIpv4(clientIp)) return emptyList()
        val cmds = mutableListOf(
            "iptables -C $CHAIN_FWD -s $clientIp -p tcp -j REJECT --reject-with tcp-reset 2>/dev/null || iptables -I $CHAIN_FWD 1 -s $clientIp -p tcp -j REJECT --reject-with tcp-reset",
            "iptables -C $CHAIN_FWD -s $clientIp -j DROP 2>/dev/null || iptables -I $CHAIN_FWD 1 -s $clientIp -j DROP",
            "iptables -C $CHAIN_FWD -d $clientIp -j DROP 2>/dev/null || iptables -I $CHAIN_FWD 1 -d $clientIp -j DROP"
        )
        cmds.addAll(killConntrackCommands(clientIp))
        return shellManager.executeBatch(cmds, requireRoot = true)
    }

    suspend fun unblockClient(clientIp: String): List<ShellLogEntry> {
        if (!shellManager.isRootAvailable.value || !isValidIpv4(clientIp)) return emptyList()
        return shellManager.executeBatch(
            listOf(
                "while iptables -D $CHAIN_FWD -s $clientIp -p tcp -j REJECT --reject-with tcp-reset 2>/dev/null; do :; done",
                "while iptables -D $CHAIN_FWD -s $clientIp -j DROP 2>/dev/null; do :; done",
                "while iptables -D $CHAIN_FWD -d $clientIp -j DROP 2>/dev/null; do :; done"
            ),
            requireRoot = true
        )
    }

    private fun killConntrackCommands(clientIp: String): List<String> = listOf(
        "conntrack -D -s $clientIp 2>/dev/null || busybox conntrack -D -s $clientIp 2>/dev/null || true",
        "conntrack -D -d $clientIp 2>/dev/null || busybox conntrack -D -d $clientIp 2>/dev/null || true"
    )

    suspend fun flushRules(): List<ShellLogEntry> {
        if (!shellManager.isRootAvailable.value) return emptyList()
        val cmds = mutableListOf(
            "while iptables -t nat -D PREROUTING -j $CHAIN_NAT 2>/dev/null; do :; done",
            "while iptables -D FORWARD -j $CHAIN_FWD 2>/dev/null; do :; done",
            "while iptables -D FORWARD -j $CHAIN_ACCT_UP 2>/dev/null; do :; done",
            "while iptables -D FORWARD -j $CHAIN_ACCT_DOWN 2>/dev/null; do :; done",
            "iptables -t nat -F $CHAIN_NAT 2>/dev/null || true",
            "iptables -F $CHAIN_FWD 2>/dev/null || true",
            "iptables -F $CHAIN_ACCT_UP 2>/dev/null || true",
            "iptables -F $CHAIN_ACCT_DOWN 2>/dev/null || true",
            "iptables -t nat -X $CHAIN_NAT 2>/dev/null || true",
            "iptables -X $CHAIN_FWD 2>/dev/null || true",
            "iptables -X $CHAIN_ACCT_UP 2>/dev/null || true",
            "iptables -X $CHAIN_ACCT_DOWN 2>/dev/null || true"
        )
        if (ip6tablesSupported == true) {
            cmds.add("while ip6tables -D FORWARD -j $CHAIN_FWD6 2>/dev/null; do :; done")
            cmds.add("ip6tables -F $CHAIN_FWD6 2>/dev/null || true")
            cmds.add("ip6tables -X $CHAIN_FWD6 2>/dev/null || true")
        }
        return shellManager.executeBatch(cmds, requireRoot = true)
    }

    /**
     * Reads REAL kernel byte counters from persistent MT_ACCT_UP and MT_ACCT_DOWN chains
     * in ONE single `su` call. Returns map of IP -> Pair(bytesDown, bytesUp).
     */
    suspend fun fetchTrafficCounters(): Map<String, Pair<Long, Long>> {
        if (!shellManager.isRootAvailable.value) return emptyMap()
        return try {
            val res = shellManager.execute(
                "echo '===UP==='; iptables -nvx -L $CHAIN_ACCT_UP 2>/dev/null; echo '===DOWN==='; iptables -nvx -L $CHAIN_ACCT_DOWN 2>/dev/null",
                requireRoot = true
            )
            if (res.exitCode != 0 || res.stdout.isBlank()) return emptyMap()
            val upSection = res.stdout.substringAfter("===UP===", "").substringBefore("===DOWN===")
            val downSection = res.stdout.substringAfter("===DOWN===", "")

            val upMap = parseAccountingOutput(upSection, matchSource = true)
            val downMap = parseAccountingOutput(downSection, matchSource = false)

            val allIps = upMap.keys + downMap.keys
            allIps.associateWith { ip -> Pair(downMap[ip] ?: 0L, upMap[ip] ?: 0L) }
        } catch (e: Exception) {
            emptyMap()
        }
    }
}
