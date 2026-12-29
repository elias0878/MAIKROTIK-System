package com.agon.app.server

import com.agon.app.model.ActiveNetworkStatus
import com.agon.app.model.AdminCredentials
import com.agon.app.model.BlockedClientRecord
import com.agon.app.model.ClientRestriction
import com.agon.app.model.ClientSession
import com.agon.app.model.ClientStatus
import com.agon.app.model.LoginCustomization
import com.agon.app.model.PortalConfig
import com.agon.app.model.ShellLogEntry
import com.agon.app.model.SmartSetupReport
import com.agon.app.model.SystemHealthSnapshot
import com.agon.app.model.Voucher
import com.agon.app.model.VoucherProfile
import com.agon.app.model.VoucherStatus
import com.agon.app.model.WifiNetworkInfo
import com.agon.app.server.AdminV4Templates.formatBytes
import com.agon.app.server.AdminV4Templates.formatUptime
import com.agon.app.server.AdminV4Templates.hookPillsRow
import java.util.Locale

/**
 * Unified V4 RouterOS Arabic RTL web admin facade. Mirrors every screen, telemetry indicator,
 * network switcher, root terminal, and smart setting inside the native Android app.
 * Strictly offline-ready (no external CDN assets) and HTML-escapes all dynamic values.
 */
object AdminTemplateEngine {

    internal fun esc(value: Any?): String = AdminV4Templates.esc(value)

    private fun sharedStyles(): String = """
        :root {
            --bg-dark: #0b1220;
            --bg-panel: #0f172a;
            --surface: #162033;
            --card-bg: #1c2940;
            --border: #2b3c57;
            --primary: #00A3E0;
            --primary-hover: #0284c7;
            --text-main: #f8fafc;
            --text-muted: #94a3b8;
            --success: #10b981;
            --danger: #ef4444;
            --warning: #f59e0b;
            --purple: #8b5cf6;
        }
        * { box-sizing: border-box; margin: 0; padding: 0; font-family: "Cairo", "Segoe UI", Tahoma, Roboto, Arial, sans-serif; }
        body { background: radial-gradient(circle at top right, #12233d 0%, var(--bg-dark) 46%); color: var(--text-main); min-height: 100vh; }
        a { color: var(--primary); text-decoration: none; }
        .topbar {
            background: rgba(15, 23, 42, 0.94);
            border-bottom: 1px solid var(--border);
            padding: 12px 18px;
            position: sticky; top: 0; z-index: 20;
            backdrop-filter: blur(8px);
        }
        .topbar-inner { max-width: 1280px; margin: 0 auto; display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 10px; }
        .brand { display: flex; align-items: center; gap: 10px; }
        .brand .logo {
            width: 38px; height: 38px; border-radius: 10px;
            background: linear-gradient(135deg, #00A3E0, #0284c7);
            display: flex; align-items: center; justify-content: center;
            font-weight: 900; font-size: 16px; color: #fff;
            box-shadow: 0 4px 14px rgba(0, 163, 224, 0.35);
        }
        .brand .title { font-weight: 800; font-size: 15px; display: flex; align-items: center; gap: 8px; }
        .brand .sub { font-size: 11px; color: var(--text-muted); }
        .status-dot { display: inline-block; width: 9px; height: 9px; border-radius: 50%; }
        .navtabs { display: flex; gap: 5px; flex-wrap: wrap; align-items: center; }
        .navtabs a { padding: 7px 12px; border-radius: 9px; font-size: 12px; font-weight: 700; color: var(--text-muted); border: 1px solid transparent; transition: .15s; }
        .navtabs a.active { background: var(--primary); color: #04121c; font-weight: 800; }
        .navtabs a:hover:not(.active) { background: var(--card-bg); color: #fff; border-color: var(--border); }
        .topbar-actions { display: flex; gap: 6px; align-items: center; flex-wrap: wrap; }
        .wrap { max-width: 1280px; margin: 0 auto; padding: 18px; }
        .grid { display: grid; gap: 14px; }
        .grid-4 { grid-template-columns: repeat(4, 1fr); }
        .grid-3 { grid-template-columns: repeat(3, 1fr); }
        .grid-2 { grid-template-columns: repeat(2, 1fr); }
        @media (max-width: 980px) { .grid-4 { grid-template-columns: repeat(2, 1fr); } .grid-3 { grid-template-columns: repeat(2, 1fr); } .grid-2 { grid-template-columns: 1fr; } }
        @media (max-width: 580px) { .grid-4, .grid-3 { grid-template-columns: 1fr; } .wrap { padding: 12px; } }
        .card { background: var(--card-bg); border: 1px solid var(--border); border-radius: 14px; padding: 16px; }
        .hero-card {
            background: linear-gradient(135deg, #162a47 0%, #111d33 65%, #0f2536 100%);
            border: 1px solid #2c4a6e; border-radius: 16px; padding: 18px;
            box-shadow: 0 10px 28px rgba(0, 0, 0, 0.25);
        }
        .hero-main { display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 14px; }
        .eyebrow { font-size: 11px; font-weight: 700; color: var(--primary); margin-bottom: 4px; }
        .hero-title { font-size: 20px; font-weight: 900; display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
        .hero-sub { font-size: 12px; color: var(--text-muted); margin-top: 6px; line-height: 1.7; }
        .hero-actions { display: flex; gap: 8px; flex-wrap: wrap; }
        .mini-grid { display: grid; grid-template-columns: repeat(6, 1fr); gap: 8px; }
        @media (max-width: 1000px) { .mini-grid { grid-template-columns: repeat(3, 1fr); } }
        @media (max-width: 580px) { .mini-grid { grid-template-columns: repeat(2, 1fr); } }
        .mini-stat { background: rgba(11, 18, 32, 0.65); border: 1px solid var(--border); border-radius: 10px; padding: 9px 10px; }
        .mini-stat span { display: block; font-size: 10px; color: var(--text-muted); margin-bottom: 4px; }
        .mini-stat b { font-size: 12px; color: #fff; word-break: break-word; }
        .stat-label { font-size: 11px; color: var(--text-muted); font-weight: 700; }
        .stat-val { font-size: 24px; font-weight: 900; margin-top: 5px; }
        .stat-sub { font-size: 11px; color: var(--text-muted); margin-top: 3px; }
        .section-title { font-size: 14px; font-weight: 800; color: var(--primary); margin-bottom: 12px; }
        .hint { font-size: 12px; color: var(--text-muted); line-height: 1.7; margin-bottom: 12px; }
        .sub-hint { font-size: 11px; color: var(--text-muted); margin-top: 2px; }
        table { width: 100%; border-collapse: collapse; font-size: 13px; }
        th { text-align: right; padding: 9px 8px; color: var(--text-muted); font-size: 11px; border-bottom: 1px solid var(--border); white-space: nowrap; }
        td { padding: 9px 8px; border-bottom: 1px solid rgba(43, 60, 87, 0.55); vertical-align: middle; }
        tr:last-child td { border-bottom: none; }
        .pill { display: inline-block; padding: 2px 9px; border-radius: 999px; font-size: 11px; font-weight: 800; white-space: nowrap; }
        .pill-unused { background: rgba(0,163,224,0.16); color: #38bdf8; border: 1px solid rgba(0,163,224,0.4); }
        .pill-active { background: rgba(16,185,129,0.16); color: #34d399; border: 1px solid rgba(16,185,129,0.4); }
        .pill-expired { background: rgba(148,163,184,0.16); color: #cbd5e1; border: 1px solid rgba(148,163,184,0.4); }
        .pill-revoked { background: rgba(239,68,68,0.16); color: #f87171; border: 1px solid rgba(239,68,68,0.4); }
        .pill-paused { background: rgba(245,158,11,0.16); color: #fbbf24; border: 1px solid rgba(245,158,11,0.4); }
        .health-pills { display: flex; flex-wrap: wrap; gap: 6px; }
        .health-pill { display: inline-flex; align-items: center; gap: 5px; padding: 4px 10px; border-radius: 999px; font-size: 11px; font-weight: 700; border: 1px solid var(--border); background: rgba(11,18,32,0.7); }
        .health-pill .dot { width: 7px; height: 7px; border-radius: 50%; display: inline-block; }
        .hp-ok { border-color: rgba(16,185,129,0.45); color: #6ee7b7; }
        .hp-warn { border-color: rgba(245,158,11,0.45); color: #fcd34d; }
        .hp-bad { border-color: rgba(239,68,68,0.5); color: #fca5a5; }
        .btn { display: inline-flex; align-items: center; justify-content: center; gap: 5px; padding: 8px 13px; border-radius: 9px; font-size: 12px; font-weight: 800; border: none; cursor: pointer; transition: .15s; white-space: nowrap; }
        .btn:hover { filter: brightness(1.08); }
        .btn-primary { background: var(--primary); color: #04121c; }
        .btn-danger { background: rgba(239,68,68,0.16); color: #f87171; border: 1px solid var(--danger); }
        .btn-outline { background: rgba(11,18,32,0.5); color: var(--text-main); border: 1px solid var(--border); }
        .btn-success { background: rgba(16,185,129,0.18); color: #34d399; border: 1px solid var(--success); }
        .btn-purple { background: rgba(139,92,246,0.18); color: #c4b5fd; border: 1px solid var(--purple); }
        .btn-sm { padding: 5px 9px; font-size: 11px; border-radius: 7px; }
        .row-actions { display: flex; gap: 5px; flex-wrap: wrap; align-items: center; }
        form.inline { display: inline; }
        label { display: block; font-size: 12px; font-weight: 700; color: var(--text-muted); margin-bottom: 5px; }
        input[type=text], input[type=number], input[type=password], select, textarea {
            width: 100%; background: var(--bg-panel); border: 1px solid var(--border); border-radius: 9px;
            padding: 9px 11px; color: #fff; font-size: 13px; margin-bottom: 12px;
        }
        input[type=checkbox] { width: 19px; height: 19px; accent-color: var(--success); cursor: pointer; flex-shrink: 0; }
        input:focus, select:focus, textarea:focus { outline: none; border-color: var(--primary); }
        .field-row { display: grid; grid-template-columns: repeat(2, 1fr); gap: 12px; }
        @media (max-width: 560px) { .field-row { grid-template-columns: 1fr; } }
        .switch-row { display: flex; align-items: center; justify-content: space-between; gap: 12px; padding: 10px 0; border-bottom: 1px solid rgba(43,60,87,0.55); font-size: 13px; }
        .switch-row:last-child { border-bottom: none; }
        .empty-state { text-align: center; padding: 36px 16px; color: var(--text-muted); font-size: 13px; }
        .toolbar { display: flex; justify-content: space-between; align-items: center; margin-bottom: 12px; flex-wrap: wrap; gap: 10px; }
        .mono { font-family: "JetBrains Mono", "Courier New", monospace; }
        .alert { padding: 11px 14px; border-radius: 10px; font-size: 13px; margin-bottom: 14px; font-weight: 700; }
        .alert-success { background: rgba(16,185,129,0.16); border: 1px solid var(--success); color: #6ee7b7; }
        .alert-danger { background: rgba(239,68,68,0.16); border: 1px solid var(--danger); color: #fca5a5; }
        .progress-wrap { display: flex; align-items: center; gap: 8px; }
        .progress-bar { flex: 1; height: 7px; background: #0f172a; border-radius: 999px; overflow: hidden; min-width: 80px; }
        .progress-fill { height: 100%; border-radius: 999px; }
        .net-list { display: flex; flex-direction: column; gap: 10px; }
        .net-item { display: flex; align-items: center; justify-content: space-between; gap: 12px; flex-wrap: wrap; background: var(--bg-panel); border: 1px solid var(--border); border-radius: 11px; padding: 12px 14px; }
        .net-item-active { border-color: rgba(16,185,129,0.65); background: rgba(16,185,129,0.06); }
        .net-title { display: flex; align-items: center; gap: 8px; font-size: 14px; }
        .net-meta { font-size: 11px; color: var(--text-muted); margin-top: 4px; }
        .net-connect-form { display: flex; align-items: center; gap: 6px; flex-wrap: wrap; }
        .term-input-row { display: flex; gap: 8px; flex-wrap: wrap; }
        .term-input-row input { flex: 1; min-width: 220px; }
        .term-list { display: flex; flex-direction: column; gap: 10px; }
        .term-entry { background: #090f1d; border: 1px solid var(--border); border-radius: 10px; padding: 11px 12px; }
        .term-head { display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 8px; margin-bottom: 6px; }
        .term-cmd { color: #38bdf8; font-weight: 700; font-size: 12px; word-break: break-all; }
        .term-meta { display: flex; align-items: center; gap: 6px; font-size: 11px; color: var(--text-muted); }
        .term-out, .term-err { margin-top: 6px; padding: 8px 10px; border-radius: 8px; font-family: "JetBrains Mono", "Courier New", monospace; font-size: 11.5px; line-height: 1.55; direction: ltr; text-align: left; white-space: pre-wrap; word-break: break-word; max-height: 260px; overflow-y: auto; }
        .term-out { background: #0f172a; color: #e2e8f0; border: 1px solid #1e293b; }
        .term-err { background: rgba(239,68,68,0.12); color: #fca5a5; border: 1px solid rgba(239,68,68,0.35); }
        .quick-link { display: block; background: var(--bg-panel); border: 1px solid var(--border); border-radius: 12px; padding: 13px 14px; transition: .15s; }
        .quick-link:hover { border-color: var(--primary); }
        .quick-link b { color: #fff; font-size: 13px; display: block; margin-bottom: 3px; }
        .quick-link span { color: var(--text-muted); font-size: 11px; }
        @media print { .topbar, .btn, form { display: none !important; } body { background: #fff; color: #000; } .card { border: 1px solid #999; background: #fff; } }
    """.trimIndent()

    fun renderLoginPage(companyName: String = "MikroTik HotSpot V4", errorMessage: String? = null): String {
        val errorHtml = if (!errorMessage.isNullOrBlank()) """<div class="alert alert-danger">${esc(errorMessage)}</div>""" else ""
        return """
<!DOCTYPE html>
<html lang="ar" dir="rtl"><head><meta charset="UTF-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>دخول الإدارة — ${esc(companyName)}</title>
<style>${sharedStyles()}
body{display:flex;align-items:center;justify-content:center;padding:16px}
.login-box{width:100%;max-width:410px;background:var(--surface);border:1px solid var(--border);border-radius:18px;overflow:hidden;box-shadow:0 22px 35px rgba(0,0,0,.45)}
.login-header{padding:28px 24px 20px;text-align:center;border-bottom:1px solid var(--border)}
.login-header .logo{width:52px;height:52px;border-radius:14px;background:linear-gradient(135deg,#00A3E0,#0284c7);display:flex;align-items:center;justify-content:center;font-weight:900;font-size:22px;color:#fff;margin:0 auto 12px}
.login-header h1{font-size:19px;font-weight:900}
.login-header p{font-size:12px;color:var(--text-muted);margin-top:6px;line-height:1.6}
.login-body{padding:22px}.btn-full{width:100%;padding:12px;font-size:14px}
</style></head><body>
<div class="login-box">
  <div class="login-header"><div class="logo">MT</div><h1>${esc(companyName)}</h1><p>لوحة تحكم V4 الكاملة — الشبكة، السيرفر، القسائم، العملاء، الطرفية والإعدادات الذكية</p></div>
  <div class="login-body">$errorHtml
    <form method="POST" action="/admin/login">
      <label>اسم المستخدم</label><input type="text" name="username" required autofocus autocomplete="username">
      <label>كلمة المرور</label><input type="password" name="password" required autocomplete="current-password">
      <button type="submit" class="btn btn-primary btn-full">تسجيل الدخول</button>
    </form>
  </div>
</div></body></html>
        """.trimIndent()
    }

    private fun shell(activePage: String, config: PortalConfig, isPortalRunning: Boolean, contentHtml: String): String {
        val tabs = listOf(
            "dashboard" to "الرئيسية",
            "network" to "الشبكة والسيرفر",
            "clients" to "العملاء",
            "vouchers" to "القسائم",
            "profiles" to "الباقات",
            "appearance" to "تخصيص الصفحة",
            "terminal" to "الطرفية",
            "settings" to "الإعدادات"
        )
        val navHtml = tabs.joinToString("\n") { (key, label) ->
            val cls = if (key == activePage) "active" else ""
            """<a class="$cls" href="/admin/$key">$label</a>"""
        }
        val dotColor = if (isPortalRunning) "#10b981" else "#ef4444"
        val toggleLabel = if (isPortalRunning) "إيقاف البوابة" else "تشغيل البوابة"
        val toggleCls = if (isPortalRunning) "btn-danger" else "btn-success"
        return """
<!DOCTYPE html>
<html lang="ar" dir="rtl">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>${esc(config.companyName)} — لوحة التحكم V4</title>
    <style>${sharedStyles()}</style>
</head>
<body>
    <header class="topbar">
        <div class="topbar-inner">
            <div class="brand">
                <div class="logo">MT</div>
                <div>
                    <div class="title">
                        <span class="status-dot" style="background:$dotColor"></span>
                        ${esc(config.companyName)}
                    </div>
                    <div class="sub">${esc(config.portalTitle)} • <span class="mono" dir="ltr">${esc(config.gatewayIp)}:${config.serverPort}</span></div>
                </div>
            </div>
            <nav class="navtabs">$navHtml</nav>
            <div class="topbar-actions">
                <form method="POST" action="/admin/portal/toggle" class="inline">
                    <input type="hidden" name="returnTo" value="/admin/$activePage">
                    <button type="submit" class="btn $toggleCls btn-sm">$toggleLabel</button>
                </form>
                <form method="POST" action="/admin/logout" class="inline">
                    <button type="submit" class="btn btn-outline btn-sm">خروج</button>
                </form>
            </div>
        </div>
    </header>
    <main class="wrap">$contentHtml</main>
</body>
</html>
        """.trimIndent()
    }

    fun renderDashboard(
        config: PortalConfig,
        vouchers: List<Voucher>,
        profiles: List<VoucherProfile>,
        sessions: List<ClientSession>,
        isPortalRunning: Boolean,
        health: SystemHealthSnapshot = SystemHealthSnapshot(),
        activeNet: ActiveNetworkStatus = ActiveNetworkStatus(),
        lastSetupReport: SmartSetupReport? = null,
        message: String? = null
    ): String {
        val msgHtml = if (!message.isNullOrBlank()) """<div class="alert alert-success">${esc(message)}</div>""" else ""
        val activeVouchers = vouchers.count { it.status == VoucherStatus.ACTIVE }
        val expiredVouchers = vouchers.count { it.status == VoucherStatus.EXPIRED }
        val unusedVouchers = vouchers.count { it.status == VoucherStatus.UNUSED }
        val totalBytes = vouchers.sumOf { it.totalUsedBytes }
        val authClients = sessions.count { it.isAuthenticated }
        val totalDown = sessions.sumOf { it.currentRateDownKbps }
        val totalUp = sessions.sumOf { it.currentRateUpKbps }

        val setupReportHtml = if (lastSetupReport != null && lastSetupReport.steps.isNotEmpty()) {
            val stepItems = lastSetupReport.steps.joinToString("") { """<li style="margin:3px 0;font-size:12px">${esc(it)}</li>""" }
            val borderCol = if (lastSetupReport.success) "rgba(16,185,129,0.5)" else "rgba(245,158,11,0.5)"
            """
            <div class="card" style="margin-top:16px;border-color:$borderCol">
                <div class="section-title">نتيجة آخر إعداد تلقائي ذكي</div>
                <p style="font-size:13px;margin-bottom:8px"><b>${esc(lastSetupReport.summary)}</b></p>
                <ul style="padding-inline-start:18px;color:var(--text-muted)">$stepItems</ul>
            </div>
            """.trimIndent()
        } else ""

        val recentRows = if (vouchers.isEmpty()) {
            """<tr><td colspan="5" class="empty-state" style="padding:18px">لا توجد قسائم مسجلة بعد.</td></tr>"""
        } else {
            vouchers.take(8).joinToString("\n") { v ->
                """
                <tr>
                    <td class="mono"><b>${esc(v.code)}</b></td>
                    <td>${esc(v.profileName)}</td>
                    <td><span class="pill ${AdminManagementTemplates.statusPillClass(v.status)}">${AdminManagementTemplates.voucherStatusAr(v.status)}</span></td>
                    <td class="mono" dir="ltr">${formatBytes(v.totalUsedBytes)}</td>
                    <td class="mono" dir="ltr">${esc(v.boundIp ?: "-")}</td>
                </tr>
                """.trimIndent()
            }
        }

        val healthStatusBadge = when {
            !isPortalRunning -> """<span class="pill pill-revoked">البوابة متوقفة</span>"""
            health.isHealthy -> """<span class="pill pill-active">الحماية سليمة 100%</span>"""
            else -> """<span class="pill pill-paused">تحتاج فحص / إصلاح</span>"""
        }

        val content = """
            $msgHtml
            <div class="hero-card">
                <div class="hero-main">
                    <div>
                        <div class="eyebrow">مركز التحكم الرئيسي — MikroTik HotSpot V4</div>
                        <div class="hero-title">
                            ${if (isPortalRunning) "النظام يعمل ويحمي الشبكة" else "النظام متوقف مؤقتاً"}
                            $healthStatusBadge
                        </div>
                        <div class="hero-sub">
                            الشبكة الحالية: <b>${esc(activeNet.connectedSsid.ifBlank { activeNet.transportLabel })}</b>
                            • الصلاحيات: <b>${esc(health.rootMethod)}</b>
                            • التشغيل: <span class="mono">${formatUptime(health.serviceUptimeSeconds)}</span>
                            • الإصلاح الذاتي: <span class="mono">${health.selfHealCount}</span>
                        </div>
                    </div>
                    <div class="hero-actions">
                        <form method="POST" action="/admin/portal/toggle" class="inline">
                            <input type="hidden" name="returnTo" value="/admin/dashboard">
                            <button type="submit" class="btn ${if (isPortalRunning) "btn-danger" else "btn-success"}">
                                ${if (isPortalRunning) "⏹ إيقاف البوابة" else "▶ تشغيل البوابة"}
                            </button>
                        </form>
                        <form method="POST" action="/admin/portal/smart-setup" class="inline">
                            <input type="hidden" name="returnTo" value="/admin/dashboard">
                            <button type="submit" class="btn btn-primary">✨ إعداد تلقائي ذكي</button>
                        </form>
                        <form method="POST" action="/admin/portal/heal" class="inline">
                            <input type="hidden" name="returnTo" value="/admin/dashboard">
                            <button type="submit" class="btn btn-purple">🛠 فحص وإصلاح ذاتي</button>
                        </form>
                    </div>
                </div>
                <div style="margin-top:14px">${hookPillsRow(health, config)}</div>
            </div>

            $setupReportHtml

            <div class="grid grid-4" style="margin-top:16px">
                <div class="card">
                    <div class="stat-label">الأجهزة المتصلة / المصرحة</div>
                    <div class="stat-val" style="color:#34d399">$authClients <span style="font-size:15px;color:var(--text-muted)">/ ${sessions.size}</span></div>
                    <div class="stat-sub mono" dir="ltr">⬇ ${"%.1f".format(Locale.US, totalDown)} / ⬆ ${"%.1f".format(Locale.US, totalUp)} Kbps</div>
                </div>
                <div class="card">
                    <div class="stat-label">إجمالي البيانات المستهلكة</div>
                    <div class="stat-val" style="color:#38bdf8">${formatBytes(totalBytes)}</div>
                    <div class="stat-sub">عدّاد نواة فعلي (MT_ACCT)</div>
                </div>
                <div class="card">
                    <div class="stat-label">القسائم (نشطة / متاحة / منتهية)</div>
                    <div class="stat-val">${vouchers.size}</div>
                    <div class="stat-sub">$activeVouchers نشطة • $unusedVouchers متاحة • $expiredVouchers منتهية</div>
                </div>
                <div class="card">
                    <div class="stat-label">موارد السيرفر</div>
                    <div class="stat-val" style="font-size:20px">${health.batteryPercent}% • ${"%.1f".format(Locale.US, health.batteryTempC)}°C</div>
                    <div class="stat-sub mono" dir="ltr">RAM: ${health.ramUsedMb} / ${health.ramTotalMb} MB • ${profiles.size} باقة</div>
                </div>
            </div>

            <div class="grid grid-4" style="margin-top:14px">
                <a class="quick-link" href="/admin/network"><b>الشبكة والسيرفر</b><span>عرض وتحديث الشبكات، تبديل Wi-Fi، إعادة الاتصال</span></a>
                <a class="quick-link" href="/admin/clients"><b>إدارة العملاء</b><span>مراقبة الحصص، السرعات، الحظر والقيود</span></a>
                <a class="quick-link" href="/admin/terminal"><b>الطرفية (Root Shell)</b><span>تنفيذ أوامر مباشرة وعرض السجل</span></a>
                <a class="quick-link" href="/admin/settings"><b>الإعدادات الذكية</b><span>HTTPS الذكي، IPv6، الإصلاح الذاتي والربط</span></a>
            </div>

            <div class="card" style="margin-top:16px">
                <div class="toolbar">
                    <div class="section-title" style="margin-bottom:0">أحدث القسائم</div>
                    <a class="btn btn-outline btn-sm" href="/admin/vouchers">إدارة كل القسائم</a>
                </div>
                <div style="overflow-x:auto">
                    <table>
                        <tr><th>الرمز</th><th>الباقة</th><th>الحالة</th><th>الاستهلاك</th><th>IP المرتبط</th></tr>
                        $recentRows
                    </table>
                </div>
            </div>
        """.trimIndent()

        return shell("dashboard", config, isPortalRunning, content)
    }

    fun renderNetwork(
        config: PortalConfig,
        activeNet: ActiveNetworkStatus,
        availableNetworks: List<WifiNetworkInfo>,
        health: SystemHealthSnapshot,
        isPortalRunning: Boolean,
        message: String? = null
    ): String = shell(
        "network", config, isPortalRunning,
        AdminV4Templates.renderNetworkContent(config, activeNet, availableNetworks, health, isPortalRunning, message)
    )

    fun renderTerminal(
        config: PortalConfig,
        logs: List<ShellLogEntry>,
        isRoot: Boolean,
        rootMethod: String,
        isPortalRunning: Boolean,
        message: String? = null
    ): String = shell(
        "terminal", config, isPortalRunning,
        AdminV4Templates.renderTerminalContent(logs, isRoot, rootMethod, message)
    )

    fun renderVouchers(
        config: PortalConfig,
        vouchers: List<Voucher>,
        profiles: List<VoucherProfile>,
        message: String? = null,
        isPortalRunning: Boolean = false
    ): String = shell("vouchers", config, isPortalRunning, AdminManagementTemplates.renderVouchersContent(vouchers, profiles, message))

    fun renderVoucherEdit(
        config: PortalConfig,
        voucher: Voucher,
        profiles: List<VoucherProfile>,
        isPortalRunning: Boolean = false
    ): String = shell("vouchers", config, isPortalRunning, AdminManagementTemplates.renderVoucherEditContent(voucher, profiles))

    fun renderProfiles(
        config: PortalConfig,
        profiles: List<VoucherProfile>,
        editing: VoucherProfile? = null,
        isPortalRunning: Boolean = false
    ): String = shell("profiles", config, isPortalRunning, AdminManagementTemplates.renderProfilesContent(profiles, editing))

    fun renderClients(
        config: PortalConfig,
        sessions: List<ClientSession>,
        statuses: Map<String, ClientStatus>,
        blockedRecords: List<BlockedClientRecord>,
        restrictions: List<ClientRestriction>,
        profiles: List<VoucherProfile>,
        vouchersByCode: Map<String, Voucher> = emptyMap(),
        isPortalRunning: Boolean = false
    ): String = shell(
        "clients", config, isPortalRunning,
        AdminManagementTemplates.renderClientsContent(sessions, statuses, blockedRecords, restrictions, profiles, vouchersByCode)
    )

    fun renderRestrictions(
        config: PortalConfig,
        clientKey: String,
        restrictions: List<ClientRestriction>,
        isPortalRunning: Boolean = false
    ): String = shell("clients", config, isPortalRunning, AdminManagementTemplates.renderRestrictionsContent(clientKey, restrictions))

    fun renderAppearance(
        config: PortalConfig,
        c: LoginCustomization,
        message: String? = null,
        isPortalRunning: Boolean = false
    ): String = shell("appearance", config, isPortalRunning, AdminManagementTemplates.renderAppearanceContent(c, message))

    fun renderSettings(
        config: PortalConfig,
        credentials: AdminCredentials,
        powerSave: Boolean,
        message: String? = null,
        isPortalRunning: Boolean = false
    ): String = shell("settings", config, isPortalRunning, AdminManagementTemplates.renderSettingsContent(config, credentials, powerSave, message))
}
