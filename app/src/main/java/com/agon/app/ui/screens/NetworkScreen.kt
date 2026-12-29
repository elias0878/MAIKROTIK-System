package com.agon.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Healing
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agon.app.model.NetworkInterfaceInfo
import com.agon.app.model.WifiNetworkInfo
import com.agon.app.ui.theme.JetBrainsMonoFamily
import com.agon.app.ui.theme.MikroTikAmber
import com.agon.app.ui.theme.MikroTikCyan
import com.agon.app.ui.theme.MikroTikGreen
import com.agon.app.ui.theme.MikroTikPurple
import com.agon.app.ui.theme.MikroTikRed
import com.agon.app.ui.theme.RouterOsBorder
import com.agon.app.ui.theme.RouterOsNavyCard
import com.agon.app.ui.theme.RouterOsNavyDark
import com.agon.app.ui.theme.RouterOsNavySurface
import com.agon.app.viewmodel.MainViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun NetworkScreen(viewModel: MainViewModel) {
    val context = LocalContext.current
    val activeNet by viewModel.activeNetwork.collectAsState()
    val availableNetworks by viewModel.availableNetworks.collectAsState()
    val isScanning by viewModel.isScanningNetworks.collectAsState()
    val actionMsg by viewModel.networkActionMessage.collectAsState()
    val health by viewModel.healthSnapshot.collectAsState()
    val portalConfig by viewModel.portalConfig.collectAsState()
    val isRoot by viewModel.isRootAvailable.collectAsState()
    val rootMethod by viewModel.rootMethod.collectAsState()

    var selectedWifiToConnect by remember { mutableStateOf<WifiNetworkInfo?>(null) }
    var wifiPassword by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        viewModel.refreshInterfaces()
        viewModel.scanAvailableNetworks()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(RouterOsNavyDark),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // ---- ACTION FEEDBACK BANNER ----
        if (!actionMsg.isNullOrBlank()) {
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MikroTikCyan.copy(alpha = 0.14f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = actionMsg.orEmpty(),
                            color = MikroTikCyan,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { viewModel.clearNetworkMessage() }) {
                            Text("حسناً", color = Color.White, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // ---- 1. ACTIVE CONNECTION & QUICK RECONNECT ----
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = RouterOsNavyCard)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    if (activeNet.isConnected) MikroTikCyan.copy(alpha = 0.16f) else MikroTikRed.copy(alpha = 0.12f),
                                    Color.Transparent
                                )
                            )
                        )
                        .padding(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            if (activeNet.isConnected) MikroTikCyan.copy(alpha = 0.2f)
                                            else MikroTikRed.copy(alpha = 0.2f)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Wifi,
                                        contentDescription = "الشبكة المتصلة",
                                        tint = if (activeNet.isConnected) MikroTikCyan else MikroTikRed,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "الشبكة المتصلة حالياً",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = activeNet.connectedSsid.ifBlank { activeNet.transportLabel },
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Black,
                                        color = Color.White
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = (if (activeNet.isInternetValidated) MikroTikGreen else MikroTikAmber).copy(alpha = 0.18f)
                            ) {
                                Text(
                                    text = if (activeNet.isInternetValidated) "متصل بالإنترنت" else if (activeNet.isConnected) "متصل محلياً" else "غير متصل",
                                    color = if (activeNet.isInternetValidated) MikroTikGreen else MikroTikAmber,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }

                        // Connection metrics grid
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(RouterOsNavyDark.copy(alpha = 0.65f))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SpecRow("نوع الاتصال", activeNet.transportLabel)
                            SpecRow("عنوان IP المحلي", activeNet.localIp.ifBlank { "—" }, mono = true)
                            SpecRow("البوابة (Upstream GW)", activeNet.gatewayIp.ifBlank { "—" }, mono = true)
                            SpecRow("خوادم DNS", activeNet.dnsServers.joinToString(", ").ifBlank { "—" }, mono = true)
                            if (activeNet.linkSpeedMbps > 0) {
                                SpecRow("سرعة الربط / التردد", "${activeNet.linkSpeedMbps} Mbps • ${activeNet.frequencyMhz} MHz", mono = true)
                            }
                            if (activeNet.signalDbm > -120) {
                                SpecRow("قوة الإشارة", "${activeNet.signalDbm} dBm (${activeNet.signalLevel + 1}/5)", mono = true)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { viewModel.reconnectWifi() },
                                colors = ButtonDefaults.buttonColors(containerColor = MikroTikCyan),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("reconnect_wifi_button")
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("إعادة الاتصال", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = { viewModel.openWifiPanel() },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("open_wifi_panel_button")
                            ) {
                                Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp), tint = Color.White)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("تبديل من النظام", color = Color.White, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        // ---- 2. SYSTEM, SERVER & SELF-HEALING HEALTH ----
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = RouterOsNavyCard)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Shield, null, tint = MikroTikGreen, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("خصائص النظام والسيرفر والحماية", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        }
                        IconButton(
                            onClick = { viewModel.triggerSelfHealNow(context) },
                            modifier = Modifier.testTag("heal_now_button")
                        ) {
                            Icon(Icons.Rounded.Healing, contentDescription = "فحص وإصلاح ذاتي", tint = MikroTikCyan)
                        }
                    }

                    // Hook status chips
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        HealthPill("HTTP", health.httpServerAlive, Modifier.weight(1f))
                        HealthPill("NAT", !isRoot || health.natHookActive, Modifier.weight(1f))
                        HealthPill("FWD", !isRoot || health.fwdHookActive, Modifier.weight(1f))
                        HealthPill("العدادات", !isRoot || health.acctHookActive, Modifier.weight(1f))
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(RouterOsNavyDark.copy(alpha = 0.65f))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SpecRow("الجهاز / النظام", "${health.deviceModel.ifBlank { android.os.Build.MODEL }} • Android ${android.os.Build.VERSION.RELEASE}")
                        SpecRow("صلاحيات Root", if (isRoot) rootMethod else "غير متوفر (وضع عرض)", valueColor = if (isRoot) MikroTikGreen else MikroTikAmber)
                        SpecRow("بوابة الهوتسبوت", "http://${portalConfig.gatewayIp}:${portalConfig.serverPort}", mono = true)
                        SpecRow("الواجهة / الإنترنت", "${portalConfig.hotspotInterface} → ${portalConfig.upstreamInterface}", mono = true)
                        SpecRow("محرك الجدار الناري", health.iptablesVariant, mono = true)
                        SpecRow("وضع SSL الآمن", if (portalConfig.smartHttpsMode) "ذكي (بدون تحذيرات أمان)" else "توجيه 8443", valueColor = if (portalConfig.smartHttpsMode) MikroTikGreen else MikroTikAmber)
                        SpecRow("حماية IPv6 / QUIC", "${if (portalConfig.enableIpv6Guard) "مفعّل" else "معطّل"} / ${if (portalConfig.blockQuicAndDot) "مفعّل" else "معطّل"}")
                        SpecRow("الذاكرة (RAM)", "${health.ramUsedMb} / ${health.ramTotalMb} MB", mono = true)
                        SpecRow("البطارية / الحرارة", "${health.batteryPercent}% • ${"%.1f".format(health.batteryTempC)}°C", mono = true)
                        SpecRow("عمليات الإصلاح الذاتي", "${health.selfHealCount} مرة", valueColor = if (health.selfHealCount > 0) MikroTikCyan else Color.White)
                        if (health.lastHealReason.isNotBlank()) {
                            val t = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(health.lastHealTimestamp))
                            SpecRow("آخر إصلاح ($t)", health.lastHealReason, valueColor = MikroTikCyan)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { viewModel.openHotspotSettings(context) },
                            colors = ButtonDefaults.buttonColors(containerColor = RouterOsNavySurface),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.WifiTethering, null, tint = MikroTikCyan, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("إعدادات الهوتسبوت", color = Color.White, fontSize = 12.sp)
                        }
                        Button(
                            onClick = { viewModel.triggerSelfHealNow(context) },
                            colors = ButtonDefaults.buttonColors(containerColor = MikroTikGreen.copy(alpha = 0.22f)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Healing, null, tint = MikroTikGreen, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("فحص وإصلاح", color = MikroTikGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // ---- 3. AVAILABLE WI-FI NETWORKS SCANNER & SWITCHER ----
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.NetworkCheck, null, tint = MikroTikCyan, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "الشبكات المتوفرة (${availableNetworks.size})",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
                Button(
                    onClick = { viewModel.scanAvailableNetworks() },
                    enabled = !isScanning,
                    colors = ButtonDefaults.buttonColors(containerColor = MikroTikCyan.copy(alpha = 0.2f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("scan_wifi_button")
                ) {
                    if (isScanning) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), color = MikroTikCyan, strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.Refresh, null, tint = MikroTikCyan, modifier = Modifier.size(16.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("تحديث", color = MikroTikCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        if (availableNetworks.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = RouterOsNavyCard)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Wifi, null, tint = Color(0xFF64748B), modifier = Modifier.size(40.dp))
                        Text("لا توجد نتائج مسح حالياً", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(
                            text = "تأكد من تفعيل Wi-Fi ومنح صلاحية الموقع/الأجهزة القريبة ثم اضغط تحديث.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        } else {
            items(availableNetworks, key = { it.bssid.ifBlank { it.ssid } }) { net ->
                WifiNetworkRow(
                    network = net,
                    onClick = {
                        if (net.isConnected) {
                            viewModel.reconnectWifi()
                        } else {
                            wifiPassword = ""
                            selectedWifiToConnect = net
                        }
                    }
                )
            }
        }

        // ---- 4. LOCAL NETWORK INTERFACES (BIND HOTSPOT GATEWAY) ----
        if (activeNet.availableInterfaces.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Router, null, tint = MikroTikPurple, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("واجهات الشبكة المحلية (اختر واجهة الهوتسبوت)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
            items(activeNet.availableInterfaces, key = { "${it.name}_${it.ipAddress}" }) { iface ->
                InterfaceRow(
                    iface = iface,
                    isSelected = iface.name == portalConfig.hotspotInterface,
                    onSelect = { viewModel.selectHotspotInterface(iface.name, iface.ipAddress) }
                )
            }
        }
    }

    // Password / Connect Dialog for switching Wi-Fi network
    selectedWifiToConnect?.let { target ->
        AlertDialog(
            onDismissRequest = { selectedWifiToConnect = null },
            containerColor = RouterOsNavySurface,
            title = {
                Text("تبديل الاتصال إلى ${target.ssid}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "الحماية: ${target.security} • التردد: ${target.bandLabel} • الإشارة: ${target.signalDbm} dBm",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                    if (target.isSecured) {
                        OutlinedTextField(
                            value = wifiPassword,
                            onValueChange = { wifiPassword = it },
                            label = { Text("كلمة مرور الشبكة") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("wifi_password_input")
                        )
                    } else {
                        Text("شبكة مفتوحة — لا تتطلب كلمة مرور.", color = MikroTikGreen, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.connectToWifi(target.ssid, wifiPassword, target.security)
                        selectedWifiToConnect = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MikroTikCyan),
                    modifier = Modifier.testTag("confirm_switch_wifi_button")
                ) {
                    Text("اتصال الآن", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedWifiToConnect = null }) {
                    Text("إلغاء", color = Color(0xFF94A3B8))
                }
            }
        )
    }
}

@Composable
private fun SpecRow(label: String, value: String, mono: Boolean = false, valueColor: Color = Color.White) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            color = valueColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = if (mono) JetBrainsMonoFamily else null
        )
    }
}

@Composable
private fun HealthPill(label: String, ok: Boolean, modifier: Modifier = Modifier) {
    val c = if (ok) MikroTikGreen else MikroTikRed
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = c.copy(alpha = 0.14f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = c,
                modifier = Modifier.size(13.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(text = label, color = c, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun WifiNetworkRow(network: WifiNetworkInfo, onClick: () -> Unit) {
    val accent = when {
        network.isConnected -> MikroTikGreen
        network.signalLevel >= 3 -> MikroTikCyan
        network.signalLevel >= 2 -> MikroTikAmber
        else -> MikroTikRed
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("wifi_network_row_${network.ssid}"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (network.isConnected) MikroTikGreen.copy(alpha = 0.1f) else RouterOsNavyCard
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Wifi, null, tint = accent, modifier = Modifier.size(20.dp))
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = network.ssid,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Text(
                        text = "${network.bandLabel} • ${network.security} • ${network.signalDbm} dBm",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp,
                        fontFamily = JetBrainsMonoFamily
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (network.isSecured) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                    contentDescription = null,
                    tint = Color(0xFF94A3B8),
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = accent.copy(alpha = 0.2f)
                ) {
                    Text(
                        text = if (network.isConnected) "إعادة" else "تبديل",
                        color = accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun InterfaceRow(iface: NetworkInterfaceInfo, isSelected: Boolean, onSelect: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isSelected) Modifier.border(1.dp, MikroTikCyan, RoundedCornerShape(14.dp))
                else Modifier
            )
            .clickable(onClick = onSelect),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = RouterOsNavyCard)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "${iface.name} ${if (iface.isHotspotCandidate) "(نقطة اتصال)" else if (iface.isUpstreamCandidate) "(إنترنت)" else ""}",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                Text(
                    text = iface.ipAddress,
                    color = MikroTikCyan,
                    fontSize = 12.sp,
                    fontFamily = JetBrainsMonoFamily
                )
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (isSelected) MikroTikCyan.copy(alpha = 0.2f) else RouterOsBorder.copy(alpha = 0.3f)
            ) {
                Text(
                    text = if (isSelected) "البوابة الحالية" else "تعيين كبوابة",
                    color = if (isSelected) MikroTikCyan else Color(0xFFCBD5E1),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}
