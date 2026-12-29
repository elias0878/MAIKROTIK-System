package com.example

import com.agon.app.model.ActiveNetworkStatus
import com.agon.app.model.AdminCredentials
import com.agon.app.model.NetworkInterfaceInfo
import com.agon.app.model.PortalConfig
import com.agon.app.model.ShellLogEntry
import com.agon.app.model.SmartSetupReport
import com.agon.app.model.SystemHealthSnapshot
import com.agon.app.model.Voucher
import com.agon.app.model.VoucherProfile
import com.agon.app.model.VoucherStatus
import com.agon.app.model.WifiNetworkInfo
import com.agon.app.server.AdminTemplateEngine
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdminWebPanelTest {

    private val config = PortalConfig(
        portalTitle = "بوابة الاختبار",
        companyName = "MikroTik V4",
        gatewayIp = "192.168.43.1",
        hotspotInterface = "ap0",
        upstreamInterface = "wlan0",
        smartHttpsMode = true,
        enableIpv6Guard = true,
        blockQuicAndDot = true,
        strictMacBinding = true,
        enableAutoHeal = true,
        autoStartOnBoot = true,
        enableNatMasquerade = true,
        watchdogIntervalSeconds = 15
    )

    @Test
    fun dashboardIncludesV4ControlsAndReport() {
        val report = SmartSetupReport(
            success = true,
            summary = "تم الإعداد الذكي بنجاح",
            steps = listOf("تفعيل ip_forward", "إضافة قواعد MT_ACCT")
        )
        val html = AdminTemplateEngine.renderDashboard(
            config = config,
            vouchers = listOf(Voucher(code = "MT-100", status = VoucherStatus.ACTIVE, usedBytesDown = 2_097_152L)),
            profiles = VoucherProfile.DEFAULT_PROFILES,
            sessions = emptyList(),
            isPortalRunning = true,
            health = SystemHealthSnapshot(
                isRootAvailable = true,
                rootMethod = "Magisk Root",
                httpServerAlive = true,
                natHookActive = true,
                fwdHookActive = true,
                acctHookActive = true,
                ipForwardEnabled = true,
                selfHealCount = 3
            ),
            activeNet = ActiveNetworkStatus(transportLabel = "Wi-Fi", connectedSsid = "OfficeNet"),
            lastSetupReport = report
        )
        assertTrue(html.contains("/admin/network"))
        assertTrue(html.contains("/admin/terminal"))
        assertTrue(html.contains("/admin/portal/smart-setup"))
        assertTrue(html.contains("/admin/portal/heal"))
        assertTrue(html.contains("OfficeNet"))
        assertTrue(html.contains("تم الإعداد الذكي بنجاح"))
        assertTrue(html.contains("SSL ذكي آمن"))
    }

    @Test
    fun networkAndTerminalEscapeUntrustedMarkup() {
        val xssSsid = """<script>alert(1)</script>"""
        val networkHtml = AdminTemplateEngine.renderNetwork(
            config = config,
            activeNet = ActiveNetworkStatus(
                transportLabel = "Wi-Fi",
                isConnected = true,
                isInternetValidated = true,
                connectedSsid = xssSsid,
                availableInterfaces = listOf(
                    NetworkInterfaceInfo(name = "ap0", displayName = "AP", ipAddress = "192.168.43.1", isHotspotCandidate = true)
                )
            ),
            availableNetworks = listOf(
                WifiNetworkInfo(ssid = xssSsid, bssid = "AA:BB:CC:DD:EE:FF", signalDbm = -55, signalLevel = 4, frequencyMhz = 2437, security = "WPA2")
            ),
            health = SystemHealthSnapshot(isRootAvailable = true, rootMethod = "KernelSU", ramUsedMb = 2000, ramTotalMb = 4000, batteryPercent = 82, batteryTempC = 34.5f),
            isPortalRunning = true
        )
        assertFalse(networkHtml.contains(xssSsid))
        assertTrue(networkHtml.contains("&lt;script&gt;alert(1)&lt;/script&gt;"))
        assertTrue(networkHtml.contains("/admin/network/connect"))
        assertTrue(networkHtml.contains("/admin/network/scan"))
        assertTrue(networkHtml.contains("/admin/network/reconnect"))

        val termHtml = AdminTemplateEngine.renderTerminal(
            config = config,
            logs = listOf(ShellLogEntry(command = "echo <b>hi</b>", exitCode = 0, stdout = "<img src=x onerror=alert(2)>", stderr = "", isRoot = true)),
            isRoot = true,
            rootMethod = "Magisk Root",
            isPortalRunning = true
        )
        assertFalse(termHtml.contains("<img src=x onerror=alert(2)>"))
        assertTrue(termHtml.contains("&lt;img src=x onerror=alert(2)&gt;"))
        assertTrue(termHtml.contains("/admin/terminal/exec"))
    }

    @Test
    fun settingsMirrorsAllV4FieldsWithoutExposingPassword() {
        val html = AdminTemplateEngine.renderSettings(
            config = config,
            credentials = AdminCredentials("admin", "SuperSecretPass99!"),
            powerSave = true,
            isPortalRunning = true
        )
        listOf(
            "name=\"smartHttpsMode\"",
            "name=\"enableIpv6Guard\"",
            "name=\"blockQuicAndDot\"",
            "name=\"strictMacBinding\"",
            "name=\"enableAutoHeal\"",
            "name=\"autoStartOnBoot\"",
            "name=\"enableNatMasquerade\"",
            "name=\"watchdogIntervalSeconds\"",
            "name=\"upstreamInterface\"",
            "name=\"hotspotInterface\"",
            "name=\"powerSaveMode\""
        ).forEach { expected ->
            assertTrue("Missing setting field: $expected", html.contains(expected))
        }
        assertFalse("Admin password must never be rendered in HTML", html.contains("SuperSecretPass99!"))
    }
}
