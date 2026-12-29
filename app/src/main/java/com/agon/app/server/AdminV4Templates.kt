package com.agon.app.server

import com.agon.app.model.ActiveNetworkStatus
import com.agon.app.model.PortalConfig
import com.agon.app.model.ShellLogEntry
import com.agon.app.model.SystemHealthSnapshot
import com.agon.app.model.WifiNetworkInfo
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * V4 RouterOS Arabic RTL HTML renderers for the new web admin screens mirroring
 * NetworkScreen.kt (الشبكة والسيرفر) and TerminalScreen.kt (الطرفية), plus reusable UI pills.
 */
object AdminV4Templates {

    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    private val dateTimeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

    fun esc(value: Any?): String = (value ?: "").toString()
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")

    fun formatBytes(bytes: Long): String {
        val b = bytes.coerceAtLeast(0L)
        return when {
            b >= 1024L * 1024L * 1024L -> "%.2f GB".format(Locale.US, b / (1024.0 * 1024.0 * 1024.0))
            b >= 1024L * 1024L -> "%.1f MB".format(Locale.US, b / (1024.0 * 1024.0))
            b >= 1024L -> "%.1f KB".format(Locale.US, b / 1024.0)
            else -> "$b B"
        }
    }

    fun formatUptime(seconds: Long): String {
        val s = seconds.coerceAtLeast(0L)
        val h = s / 3600
        val m = (s % 3600) / 60
        val rem = s % 60
        return when {
            h > 0 -> "${h}س ${m}د"
            m > 0 -> "${m}د ${rem}ث"
            else -> "${rem}ث"
        }
    }

    fun formatTimestamp(ms: Long): String {
        if (ms <= 0L) return "-"
        return dateTimeFormat.format(Date(ms))
    }

    fun healthPill(label: String, ok: Boolean, warn: Boolean = false): String {
        val cls = when {
            ok -> "hp-ok"
            warn -> "hp-warn"
            else -> "hp-bad"
        }
        val dot = when {
            ok -> "#10b981"
            warn -> "#f59e0b"
            else -> "#ef4444"
        }
        return """<span class="health-pill $cls"><span class="dot" style="background:$dot"></span>${esc(label)}</span>"""
    }

    fun hookPillsRow(health: SystemHealthSnapshot, config: PortalConfig): String {
        val sslOk = config.smartHttpsMode || health.httpsServerAlive
        val sslLabel = if (config.smartHttpsMode) "SSL ذكي آمن" else if (health.httpsServerAlive) "HTTPS" else "HTTPS متوقف"
        val ipv6Ok = !config.enableIpv6Guard || health.ipv6HookActive || !health.ip6tablesAvailable
        val rootOk = health.isRootAvailable
        return """
            <div class="health-pills">
                ${healthPill("خادم HTTP", health.httpServerAlive)}
                ${healthPill("توجيه NAT", health.natHookActive, warn = !rootOk)}
                ${healthPill("جدار FWD", health.fwdHookActive, warn = !rootOk)}
                ${healthPill("العدادات", health.acctHookActive, warn = !rootOk)}
                ${healthPill("IP Forward", health.ipForwardEnabled, warn = !rootOk)}
                ${healthPill(sslLabel, sslOk)}
                ${healthPill("حماية IPv6", ipv6Ok, warn = !health.ip6tablesAvailable)}
                ${healthPill("DNS مفلتر", health.dnsFilterAlive, warn = !health.dnsFilterAlive)}
            </div>
        """.trimIndent()
    }

    private fun signalBars(level: Int): String {
        val lvl = level.coerceIn(0, 4)
        val color = when {
            lvl >= 3 -> "#10b981"
            lvl == 2 -> "#f59e0b"
            else -> "#ef4444"
        }
        return (1..4).joinToString("") { i ->
            val h = 5 + i * 3
            val bg = if (i <= lvl.coerceAtLeast(1) && lvl > 0) color else "#334155"
            """<span style="display:inline-block;width:4px;height:${h}px;background:$bg;border-radius:1px;margin-inline-end:2px;vertical-align:bottom"></span>"""
        }
    }

    fun renderNetworkContent(
        config: PortalConfig,
        activeNet: ActiveNetworkStatus,
        availableNetworks: List<WifiNetworkInfo>,
        health: SystemHealthSnapshot,
        isPortalRunning: Boolean,
        message: String?
    ): String {
        val msgHtml = if (!message.isNullOrBlank()) {
            """<div class="alert alert-success">${esc(message)}</div>"""
        } else ""

        val ramPct = if (health.ramTotalMb > 0) {
            ((health.ramUsedMb * 100) / health.ramTotalMb).toInt().coerceIn(0, 100)
        } else 0
        val ramColor = when {
            ramPct >= 85 -> "#ef4444"
            ramPct >= 65 -> "#f59e0b"
            else -> "#00A3E0"
        }

        val wifiRows = if (availableNetworks.isEmpty()) {
            """<div class="empty-state" style="padding:26px 12px">لا توجد شبكات Wi-Fi ظاهرة حالياً. اضغط «تحديث ومسح الشبكات» وتأكد من تفعيل Wi-Fi وصلاحية الموقع على الهاتف.</div>"""
        } else {
            availableNetworks.joinToString("\n") { net ->
                val band = esc(net.bandLabel)
                val ch = if (net.channel > 0) " • ق ${net.channel}" else ""
                val badge = if (net.isConnected) {
                    """<span class="pill pill-active">متصل الآن</span>"""
                } else {
                    """<span class="pill pill-unused">${esc(net.security)}</span>"""
                }
                val connectControls = if (net.isConnected) {
                    """
                    <form method="POST" action="/admin/network/reconnect" class="inline">
                        <button type="submit" class="btn btn-outline btn-sm">إعادة الاتصال</button>
                    </form>
                    """.trimIndent()
                } else {
                    val passInput = if (net.isSecured) {
                        """<input type="password" name="password" placeholder="كلمة مرور الشبكة" autocomplete="off" style="margin:0;padding:6px 10px;font-size:12px;width:165px">"""
                    } else {
                        """<input type="hidden" name="password" value="">"""
                    }
                    """
                    <form method="POST" action="/admin/network/connect" class="net-connect-form">
                        <input type="hidden" name="ssid" value="${esc(net.ssid)}">
                        <input type="hidden" name="security" value="${esc(net.security)}">
                        $passInput
                        <button type="submit" class="btn btn-primary btn-sm">تبديل الاتصال</button>
                    </form>
                    """.trimIndent()
                }
                """
                <div class="net-item ${if (net.isConnected) "net-item-active" else ""}">
                    <div class="net-info">
                        <div class="net-title">
                            ${signalBars(net.signalLevel)}
                            <b>${esc(net.ssid)}</b>
                            $badge
                        </div>
                        <div class="net-meta mono" dir="ltr">
                            ${net.signalDbm} dBm • $band$ch • ${esc(net.security)} • ${esc(net.bssid)}
                        </div>
                    </div>
                    <div class="net-actions">$connectControls</div>
                </div>
                """.trimIndent()
            }
        }

        val ifaceRows = if (activeNet.availableInterfaces.isEmpty()) {
            """<tr><td colspan="4" class="empty-state" style="padding:18px">لم يتم رصد واجهات شبكة محلية حالياً.</td></tr>"""
        } else {
            activeNet.availableInterfaces.joinToString("\n") { iface ->
                val isCurrent = iface.name == config.hotspotInterface
                val roleBadge = when {
                    isCurrent -> """<span class="pill pill-active">بوابة الهوتسبوت الحالية</span>"""
                    iface.isHotspotCandidate -> """<span class="pill pill-paused">مرشّحة للهوتسبوت</span>"""
                    iface.isUpstreamCandidate -> """<span class="pill pill-unused">إنترنت (Upstream)</span>"""
                    else -> """<span class="pill pill-expired">محلية</span>"""
                }
                val bindBtn = if (isCurrent) {
                    """<span class="pill pill-active">مربوطة</span>"""
                } else {
                    """
                    <form method="POST" action="/admin/network/interface" class="inline">
                        <input type="hidden" name="interfaceName" value="${esc(iface.name)}">
                        <input type="hidden" name="gatewayIp" value="${esc(iface.ipAddress)}">
                        <button type="submit" class="btn btn-outline btn-sm">تعيين كبوابة</button>
                    </form>
                    """.trimIndent()
                }
                """
                <tr>
                    <td class="mono"><b>${esc(iface.name)}</b></td>
                    <td class="mono" dir="ltr">${esc(iface.ipAddress)}</td>
                    <td>$roleBadge</td>
                    <td>$bindBtn</td>
                </tr>
                """.trimIndent()
            }
        }

        val netBadge = when {
            activeNet.isConnected && activeNet.isInternetValidated -> """<span class="pill pill-active">متصل مع إنترنت</span>"""
            activeNet.isConnected -> """<span class="pill pill-paused">متصل بدون تحقق</span>"""
            else -> """<span class="pill pill-revoked">غير متصل</span>"""
        }

        val lastHealRow = if (health.lastHealReason.isNotBlank()) {
            """<tr><td>آخر إصلاح ذاتي</td><td>${esc(health.lastHealReason)} (${formatTimestamp(health.lastHealTimestamp)})</td></tr>"""
        } else ""
        val lastErrRow = if (health.lastError.isNotBlank()) {
            """<tr><td>آخر خطأ مرصود</td><td style="color:#f87171">${esc(health.lastError)}</td></tr>"""
        } else ""

        return """
            $msgHtml
            <div class="hero-card">
                <div class="hero-main">
                    <div>
                        <div class="eyebrow">الاتصال النشط والشبكة الحالية</div>
                        <div class="hero-title">${esc(activeNet.connectedSsid.ifBlank { activeNet.transportLabel })} $netBadge</div>
                        <div class="hero-sub">
                            نوع الاتصال: <b>${esc(activeNet.transportLabel)}</b>
                            • نقطة البث: <b>${if (activeNet.isHotspotActive) "نشطة" else "غير نشطة"}</b>
                            • آخر تحديث: <span class="mono">${formatTimestamp(activeNet.lastUpdatedMs)}</span>
                        </div>
                    </div>
                    <div class="hero-actions">
                        <form method="POST" action="/admin/network/reconnect" class="inline">
                            <button type="submit" class="btn btn-primary">↻ إعادة الاتصال</button>
                        </form>
                        <form method="POST" action="/admin/network/scan" class="inline">
                            <button type="submit" class="btn btn-outline">⟳ تحديث الشبكات</button>
                        </form>
                    </div>
                </div>
                <div class="mini-grid" style="margin-top:14px">
                    <div class="mini-stat"><span>عنوان IP المحلي</span><b class="mono" dir="ltr">${esc(activeNet.localIp.ifBlank { "-" })}</b></div>
                    <div class="mini-stat"><span>بوابة الإنترنت</span><b class="mono" dir="ltr">${esc(activeNet.gatewayIp.ifBlank { "-" })}</b></div>
                    <div class="mini-stat"><span>خوادم DNS</span><b class="mono" dir="ltr">${esc(activeNet.dnsServers.joinToString(", ").ifBlank { "-" })}</b></div>
                    <div class="mini-stat"><span>سرعة الرابط</span><b class="mono" dir="ltr">${if (activeNet.linkSpeedMbps > 0) "${activeNet.linkSpeedMbps} Mbps" else "-"}</b></div>
                    <div class="mini-stat"><span>قوة الإشارة</span><b class="mono" dir="ltr">${if (activeNet.signalDbm > -120) "${activeNet.signalDbm} dBm" else "-"}</b></div>
                    <div class="mini-stat"><span>التردد</span><b class="mono" dir="ltr">${if (activeNet.frequencyMhz > 0) "${activeNet.frequencyMhz} MHz" else "-"}</b></div>
                </div>
            </div>

            <div class="grid grid-2" style="margin-top:16px">
                <div class="card">
                    <div class="toolbar">
                        <div class="section-title" style="margin-bottom:0">مواصفات النظام والسيرفر</div>
                        <form method="POST" action="/admin/portal/heal" class="inline">
                            <input type="hidden" name="returnTo" value="/admin/network">
                            <button type="submit" class="btn btn-success btn-sm">🛠 فحص وإصلاح ذاتي</button>
                        </form>
                    </div>
                    <table>
                        <tr><td>حالة البوابة</td><td><span class="pill ${if (isPortalRunning) "pill-active" else "pill-revoked"}">${if (isPortalRunning) "تعمل" else "متوقفة"}</span></td></tr>
                        <tr><td>إصدار Android / الجهاز</td><td class="mono" dir="ltr">${esc(health.androidVersion.ifBlank { "-" })} • ${esc(health.deviceModel.ifBlank { "-" })}</td></tr>
                        <tr><td>صلاحيات Root</td><td><span class="pill ${if (health.isRootAvailable) "pill-active" else "pill-paused"}">${esc(health.rootMethod)}</span></td></tr>
                        <tr><td>محرك الجدار الناري</td><td class="mono" dir="ltr">${esc(health.iptablesVariant)}</td></tr>
                        <tr><td>الأدوات المساعدة</td><td>
                            ${healthPill("conntrack", health.conntrackAvailable, warn = true)}
                            ${healthPill("ip6tables", health.ip6tablesAvailable, warn = true)}
                            ${healthPill("tc", health.tcAvailable, warn = true)}
                        </td></tr>
                        <tr><td>مدة تشغيل الخدمة</td><td class="mono">${formatUptime(health.serviceUptimeSeconds)}</td></tr>
                        <tr><td>عدد عمليات الإصلاح الذاتي</td><td class="mono">${health.selfHealCount}</td></tr>
                        <tr><td>البطارية والحرارة</td><td class="mono" dir="ltr">${health.batteryPercent}% • ${"%.1f".format(Locale.US, health.batteryTempC)}°C</td></tr>
                        <tr><td>الذاكرة (RAM)</td><td>
                            <div class="progress-wrap">
                                <div class="progress-bar"><div class="progress-fill" style="width:${ramPct}%;background:$ramColor"></div></div>
                                <span class="mono" dir="ltr">${health.ramUsedMb} / ${health.ramTotalMb} MB ($ramPct%)</span>
                            </div>
                        </td></tr>
                        $lastHealRow
                        $lastErrRow
                    </table>
                    <div style="margin-top:14px">
                        <div class="stat-label" style="margin-bottom:8px">حالة طبقات الحماية والعدادات</div>
                        ${hookPillsRow(health, config)}
                    </div>
                </div>

                <div class="card">
                    <div class="toolbar">
                        <div class="section-title" style="margin-bottom:0">الواجهات المحلية (${activeNet.availableInterfaces.size})</div>
                        <a class="btn btn-outline btn-sm" href="/admin/settings">تعديل المنافذ</a>
                    </div>
                    <p class="hint">الواجهة الحالية للهوتسبوت: <code class="mono">${esc(config.hotspotInterface)}</code> • عنوان البوابة: <code class="mono" dir="ltr">${esc(config.gatewayIp)}:${config.serverPort}</code> • واجهة الإنترنت: <code class="mono">${esc(config.upstreamInterface)}</code></p>
                    <div style="overflow-x:auto">
                        <table>
                            <tr><th>الواجهة</th><th>IP</th><th>الدور</th><th>الإجراء</th></tr>
                            $ifaceRows
                        </table>
                    </div>
                </div>
            </div>

            <div class="card" style="margin-top:16px">
                <div class="toolbar">
                    <div class="section-title" style="margin-bottom:0">شبكات Wi-Fi المتوفرة (${availableNetworks.size})</div>
                    <form method="POST" action="/admin/network/scan" class="inline">
                        <button type="submit" class="btn btn-primary btn-sm">⟳ تحديث مسح الشبكات</button>
                    </form>
                </div>
                <p class="hint">يمكنك تبديل اتصال جهاز السيرفر إلى أي شبكة Wi-Fi أخرى مباشرة من هنا. ملاحظة: أجهزة Android بدون Root قد تفتح نافذة تأكيد الشبكة على شاشة الهاتف.</p>
                <div class="net-list">
                    $wifiRows
                </div>
            </div>
        """.trimIndent()
    }

    fun renderTerminalContent(
        logs: List<ShellLogEntry>,
        isRoot: Boolean,
        rootMethod: String,
        message: String?
    ): String {
        val msgHtml = if (!message.isNullOrBlank()) {
            """<div class="alert alert-success">${esc(message)}</div>"""
        } else ""

        val presets = listOf(
            "حالة توجيه IP" to "cat /proc/sys/net/ipv4/ip_forward",
            "جدول الأجهزة (neigh)" to "ip -4 neigh show",
            "قواعد FORWARD" to "iptables -S FORWARD",
            "قواعد NAT" to "iptables -t nat -S PREROUTING",
            "العدادات (UP/DOWN)" to "iptables -nvx -L MT_ACCT_DOWN && iptables -nvx -L MT_ACCT_UP",
            "الواجهات وعناوين IP" to "ip -br addr"
        )
        val presetsHtml = presets.joinToString("\n") { (label, cmd) ->
            """
            <form method="POST" action="/admin/terminal/exec" class="inline">
                <input type="hidden" name="command" value="${esc(cmd)}">
                <button type="submit" class="btn btn-outline btn-sm">${esc(label)}</button>
            </form>
            """.trimIndent()
        }

        val logEntries = if (logs.isEmpty()) {
            """<div class="empty-state">لا توجد أوامر منفّذة بعد. جرّب أحد الأوامر السريعة بالأعلى أو اكتب أمراً يدوياً.</div>"""
        } else {
            logs.joinToString("\n") { entry ->
                val ok = entry.exitCode == 0
                val exitCls = if (ok) "pill-active" else "pill-revoked"
                val rootBadge = if (entry.isRoot) """<span class="pill pill-paused">ROOT</span>""" else """<span class="pill pill-unused">SH</span>"""
                val stdoutHtml = if (entry.stdout.isNotBlank()) """<pre class="term-out">${esc(entry.stdout)}</pre>""" else ""
                val stderrHtml = if (entry.stderr.isNotBlank()) """<pre class="term-err">${esc(entry.stderr)}</pre>""" else ""
                """
                <div class="term-entry">
                    <div class="term-head">
                        <span class="mono term-cmd" dir="ltr">$ ${esc(entry.command)}</span>
                        <span class="term-meta">
                            $rootBadge
                            <span class="pill $exitCls" dir="ltr">exit ${entry.exitCode}</span>
                            <span class="mono">${timeFormat.format(Date(entry.timestamp))}</span>
                        </span>
                    </div>
                    $stdoutHtml
                    $stderrHtml
                </div>
                """.trimIndent()
            }
        }

        return """
            $msgHtml
            <div class="card">
                <div class="toolbar">
                    <div>
                        <div class="section-title" style="margin-bottom:4px">الطرفية المباشرة (Root Shell)</div>
                        <div class="hint" style="margin:0">حالة الصلاحيات: <span class="pill ${if (isRoot) "pill-active" else "pill-paused"}">${esc(rootMethod)}</span> • عدد السجلات: ${logs.size}</div>
                    </div>
                    <form method="POST" action="/admin/terminal/clear" class="inline" onsubmit="return confirm('مسح جميع سجلات الطرفية؟')">
                        <button type="submit" class="btn btn-danger btn-sm">مسح السجل</button>
                    </form>
                </div>

                <form method="POST" action="/admin/terminal/exec" style="margin-top:12px">
                    <label>تنفيذ أمر Shell / Root</label>
                    <div class="term-input-row">
                        <input type="text" name="command" dir="ltr" placeholder="iptables -S FORWARD" autocomplete="off" required style="margin:0;font-family:monospace">
                        <button type="submit" class="btn btn-primary">تشغيل الأمر</button>
                    </div>
                </form>

                <div style="margin-top:12px">
                    <div class="stat-label" style="margin-bottom:8px">أوامر فحص سريعة</div>
                    <div class="row-actions">$presetsHtml</div>
                </div>
            </div>

            <div class="card" style="margin-top:16px">
                <div class="section-title">سجل المخرجات المباشر</div>
                <div class="term-list">$logEntries</div>
            </div>
        """.trimIndent()
    }

    fun urlEncode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
