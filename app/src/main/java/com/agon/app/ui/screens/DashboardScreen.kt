package com.agon.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ConfirmationNumber
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Healing
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agon.app.ui.theme.JetBrainsMonoFamily
import com.agon.app.ui.theme.MikroTikAmber
import com.agon.app.ui.theme.MikroTikCyan
import com.agon.app.ui.theme.MikroTikGreen
import com.agon.app.ui.theme.MikroTikPurple
import com.agon.app.ui.theme.MikroTikRed
import com.agon.app.ui.theme.RouterOsNavyCard
import com.agon.app.ui.theme.RouterOsNavyDark
import com.agon.app.viewmodel.MainViewModel

@Composable
fun DashboardScreen(
    viewModel: MainViewModel,
    onNavigateToTab: (Int) -> Unit,
    onOpenSubScreen: (String) -> Unit
) {
    val context = LocalContext.current
    val stats by viewModel.systemStats.collectAsState()
    val isRunning by viewModel.isPortalRunning.collectAsState()
    val isRoot by viewModel.isRootAvailable.collectAsState()
    val portalConfig by viewModel.portalConfig.collectAsState()
    val health by viewModel.healthSnapshot.collectAsState()
    val activeNet by viewModel.activeNetwork.collectAsState()
    val isSettingUp by viewModel.isRunningSmartSetup.collectAsState()
    val setupReport by viewModel.lastSetupReport.collectAsState()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(RouterOsNavyDark),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 96.dp)
    ) {
        // Root warning banner if missing
        if (!isRoot) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MikroTikAmber.copy(alpha = 0.14f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Warning, null, tint = MikroTikAmber, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "لم يتم اكتشاف صلاحيات Root: صفحة الدخول واللوحة تعملان، لكن الحجب الفعلي وعدادات الاستهلاك والسرعة تتطلب Root.",
                            fontSize = 12.sp,
                            color = Color(0xFFFDE68A),
                            lineHeight = 18.sp
                        )
                    }
                }
            }
        }

        // ---- HERO GATEWAY CONTROL CARD ----
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = RouterOsNavyCard)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    if (isRunning) MikroTikGreen.copy(alpha = 0.22f) else MikroTikCyan.copy(alpha = 0.14f),
                                    Color.Transparent
                                )
                            )
                        )
                        .padding(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(if (isRunning) MikroTikGreen else MikroTikRed)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (isRunning) "بوابة الهوتسبوت نشطة ومحمية" else "البوابة متوقفة",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Black,
                                        color = Color.White
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "http://${portalConfig.gatewayIp}:${portalConfig.serverPort}/login",
                                    fontSize = 12.sp,
                                    color = MikroTikCyan,
                                    fontFamily = JetBrainsMonoFamily
                                )
                                Text(
                                    text = "الواجهة: ${portalConfig.hotspotInterface} • ${if (portalConfig.smartHttpsMode) "HTTPS ذكي (بلا تحذيرات)" else "توجيه 8443"}",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Button(
                                onClick = { viewModel.togglePortal(context) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isRunning) MikroTikRed else MikroTikGreen
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.testTag("hero_toggle_portal_button")
                            ) {
                                Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isRunning) "إيقاف" else "تشغيل", fontWeight = FontWeight.Bold)
                            }
                        }

                        // Primary V4 Smart Auto-Setup & Self-Heal buttons
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = { viewModel.runSmartAutoSetup(context) },
                                enabled = !isSettingUp,
                                colors = ButtonDefaults.buttonColors(containerColor = MikroTikCyan),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1.3f)
                                    .testTag("smart_auto_setup_button")
                            ) {
                                if (isSettingUp) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color(0xFF04121C), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, tint = Color(0xFF04121C), modifier = Modifier.size(18.dp))
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("إعداد تلقائي ذكي", color = Color(0xFF04121C), fontWeight = FontWeight.Black, fontSize = 12.sp)
                            }

                            Button(
                                onClick = { viewModel.triggerSelfHealNow(context) },
                                colors = ButtonDefaults.buttonColors(containerColor = MikroTikGreen.copy(alpha = 0.2f)),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("dashboard_heal_button")
                            ) {
                                Icon(Icons.Rounded.Healing, contentDescription = null, tint = MikroTikGreen, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("إصلاح ذاتي", color = MikroTikGreen, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        // Smart Auto-Setup Report card if executed
        setupReport?.let { report ->
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MikroTikGreen.copy(alpha = 0.1f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(report.summary, color = MikroTikGreen, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        report.steps.forEach { step ->
                            Text("• $step", color = Color(0xFFE2E8F0), fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        // ---- SELF-HEALING & SECURITY WATCHDOG STRIP ----
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = RouterOsNavyCard)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Security, null, tint = MikroTikCyan, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("حالة الحماية والمراقبة الذاتية", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                        Text(
                            text = "إصلاحات: ${health.selfHealCount}",
                            color = MikroTikCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MiniStatusChip("HTTP", health.httpServerAlive || isRunning, Modifier.weight(1f))
                        MiniStatusChip("العدادات", !isRoot || health.acctHookActive, Modifier.weight(1f))
                        MiniStatusChip("SSL آمن", portalConfig.smartHttpsMode, Modifier.weight(1f))
                        MiniStatusChip("IPv6", !isRoot || !portalConfig.enableIpv6Guard || health.ipv6HookActive, Modifier.weight(1f))
                    }
                }
            }
        }

        // ---- CONNECTED NETWORK GLANCE ----
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onNavigateToTab(1) }
                    .testTag("dashboard_network_card"),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = RouterOsNavyCard)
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
                                .clip(RoundedCornerShape(10.dp))
                                .background(MikroTikCyan.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Wifi, null, tint = MikroTikCyan, modifier = Modifier.size(22.dp))
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text("الشبكة المتصلة حالياً", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                            Text(
                                text = activeNet.connectedSsid.ifBlank { activeNet.transportLabel },
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = "IP: ${activeNet.localIp.ifBlank { "—" }} • اضغط للتحديث أو التبديل",
                                color = MikroTikCyan,
                                fontSize = 11.sp
                            )
                        }
                    }
                    Icon(Icons.Rounded.Router, null, tint = Color(0xFF94A3B8))
                }
            }
        }

        // ---- LIVE METRICS 2x2 GRID ----
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricTile("عملاء متصلون", "${stats.activeClientsCount}", MikroTikGreen, Icons.Rounded.Devices, Modifier.weight(1f)) { onNavigateToTab(2) }
                MetricTile("بانتظار الدخول", "${stats.unauthClientsCount}", MikroTikAmber, Icons.Rounded.Warning, Modifier.weight(1f)) { onNavigateToTab(2) }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricTile("القسائم النشطة", "${stats.activeVouchersCount} / ${stats.totalVouchersCount}", MikroTikCyan, Icons.Rounded.ConfirmationNumber, Modifier.weight(1f)) { onNavigateToTab(3) }
                MetricTile("إجمالي الاستهلاك", formatBytesAr(stats.totalBytesServed), MikroTikPurple, Icons.Rounded.Speed, Modifier.weight(1f)) { onNavigateToTab(2) }
            }
        }

        // ---- QUICK ACCESS SHORTCUTS ----
        item {
            Text(
                text = "وصول سريع",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickActionTile("الباقات", Icons.Rounded.Speed, MikroTikCyan, Modifier.weight(1f)) { onOpenSubScreen("profiles") }
                QuickActionTile("معاينة البوابة", Icons.Rounded.Language, MikroTikGreen, Modifier.weight(1f)) { onOpenSubScreen("portal") }
                QuickActionTile("الطرفية", Icons.Rounded.Terminal, MikroTikAmber, Modifier.weight(1f)) { onOpenSubScreen("terminal") }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickActionTile("لوحة الويب", Icons.Rounded.Language, MikroTikPurple, Modifier.weight(1f)) { onOpenSubScreen("admin") }
                QuickActionTile("الإعدادات الذكية", Icons.Rounded.Security, MikroTikCyan, Modifier.weight(1f)) { onOpenSubScreen("settings") }
            }
        }
    }
}

@Composable
private fun MiniStatusChip(label: String, ok: Boolean, modifier: Modifier = Modifier) {
    val c = if (ok) MikroTikGreen else MikroTikRed
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = c.copy(alpha = 0.14f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = c,
                modifier = Modifier.size(12.dp)
            )
            Spacer(modifier = Modifier.width(3.dp))
            Text(label, color = c, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun MetricTile(
    title: String,
    value: String,
    color: Color,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = RouterOsNavyCard)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))
            Text(value, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black, fontFamily = JetBrainsMonoFamily)
            Text(title, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
        }
    }
}

@Composable
private fun QuickActionTile(
    title: String,
    icon: ImageVector,
    color: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = RouterOsNavyCard)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, null, tint = color, modifier = Modifier.size(22.dp))
            Text(title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

private fun formatBytesAr(bytes: Long): String {
    return when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${"%.1f".format(bytes / 1024.0)} KB"
        bytes < 1024L * 1024L * 1024L -> "${"%.2f".format(bytes / (1024.0 * 1024.0))} MB"
        else -> "${"%.2f".format(bytes / (1024.0 * 1024.0 * 1024.0))} GB"
    }
}
