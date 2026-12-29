package com.agon.app.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agon.app.model.AdminCredentials
import com.agon.app.ui.theme.MikroTikCyan
import com.agon.app.ui.theme.MikroTikGreen
import com.agon.app.ui.theme.RouterOsNavyCard
import com.agon.app.ui.theme.RouterOsNavyDark
import com.agon.app.viewmodel.MainViewModel

@Composable
fun SettingsScreen(viewModel: MainViewModel) {
    val context = LocalContext.current
    val currentConfig by viewModel.portalConfig.collectAsState()
    val currentCredentials by viewModel.adminCredentials.collectAsState()
    val powerSave by viewModel.powerSave.collectAsState()

    var portalTitle by remember(currentConfig) { mutableStateOf(currentConfig.portalTitle) }
    var companyName by remember(currentConfig) { mutableStateOf(currentConfig.companyName) }
    var welcomeMsg by remember(currentConfig) { mutableStateOf(currentConfig.welcomeMessage) }
    var supportContact by remember(currentConfig) { mutableStateOf(currentConfig.supportContact) }
    var serverPort by remember(currentConfig) { mutableStateOf(currentConfig.serverPort.toString()) }
    var gatewayIp by remember(currentConfig) { mutableStateOf(currentConfig.gatewayIp) }
    var hotspotIface by remember(currentConfig) { mutableStateOf(currentConfig.hotspotInterface) }
    var upstreamIface by remember(currentConfig) { mutableStateOf(currentConfig.upstreamInterface) }
    var checkInterval by remember(currentConfig) { mutableStateOf(currentConfig.sessionCheckIntervalSeconds.toString()) }

    var smartHttps by remember(currentConfig) { mutableStateOf(currentConfig.smartHttpsMode) }
    var ipv6Guard by remember(currentConfig) { mutableStateOf(currentConfig.enableIpv6Guard) }
    var blockQuic by remember(currentConfig) { mutableStateOf(currentConfig.blockQuicAndDot) }
    var strictMac by remember(currentConfig) { mutableStateOf(currentConfig.strictMacBinding) }
    var autoHeal by remember(currentConfig) { mutableStateOf(currentConfig.enableAutoHeal) }
    var autoStartBoot by remember(currentConfig) { mutableStateOf(currentConfig.autoStartOnBoot) }
    var natMasq by remember(currentConfig) { mutableStateOf(currentConfig.enableNatMasquerade) }
    var enableDnsmasq by remember(currentConfig) { mutableStateOf(currentConfig.enableDnsmasqSpoofing) }
    var enableTc by remember(currentConfig) { mutableStateOf(currentConfig.enableTcThrottling) }
    var enableAutoDrop by remember(currentConfig) { mutableStateOf(currentConfig.enableAutoDropUnauth) }
    var simulateDemo by remember(currentConfig) { mutableStateOf(currentConfig.simulateTrafficInDemo) }

    var adminUser by remember(currentCredentials) { mutableStateOf(currentCredentials.username) }
    var adminPass by remember(currentCredentials) { mutableStateOf(currentCredentials.password) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(RouterOsNavyDark),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Settings, null, tint = MikroTikCyan, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text("الإعدادات الذكية والأمان", fontSize = 17.sp, fontWeight = FontWeight.Black, color = Color.White)
                        Text("تحكم كامل بالبوابة، SSL الآمن، الإصلاح الذاتي والخلفي", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Button(
                    onClick = {
                        viewModel.updatePortalConfig(
                            currentConfig.copy(
                                portalTitle = portalTitle,
                                companyName = companyName,
                                welcomeMessage = welcomeMsg,
                                supportContact = supportContact,
                                serverPort = serverPort.toIntOrNull()?.coerceIn(1, 65535) ?: currentConfig.serverPort,
                                gatewayIp = gatewayIp.trim().ifBlank { currentConfig.gatewayIp },
                                hotspotInterface = hotspotIface.trim().ifBlank { currentConfig.hotspotInterface },
                                upstreamInterface = upstreamIface.trim().ifBlank { currentConfig.upstreamInterface },
                                sessionCheckIntervalSeconds = checkInterval.toIntOrNull()?.coerceIn(3, 120) ?: 5,
                                smartHttpsMode = smartHttps,
                                enableIpv6Guard = ipv6Guard,
                                blockQuicAndDot = blockQuic,
                                strictMacBinding = strictMac,
                                enableAutoHeal = autoHeal,
                                autoStartOnBoot = autoStartBoot,
                                enableNatMasquerade = natMasq,
                                enableDnsmasqSpoofing = enableDnsmasq,
                                enableTcThrottling = enableTc,
                                enableAutoDropUnauth = enableAutoDrop,
                                simulateTrafficInDemo = simulateDemo
                            )
                        )
                        Toast.makeText(context, "تم حفظ الإعدادات وتطبيقها فوراً", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MikroTikGreen),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("save_settings_button")
                ) {
                    Icon(Icons.Rounded.Save, null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("حفظ", fontWeight = FontWeight.Bold)
                }
            }
        }

        // Quick Smart Actions
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { viewModel.runSmartAutoSetup(context) },
                    colors = ButtonDefaults.buttonColors(containerColor = MikroTikCyan),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.AutoFixHigh, null, tint = Color(0xFF04121C), modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("إعداد تلقائي ذكي", color = Color(0xFF04121C), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = { viewModel.requestBatteryOptimizationExemption(context) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.BatteryChargingFull, null, tint = MikroTikGreen, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("عدم إغلاق التطبيق", color = Color.White, fontSize = 12.sp)
                }
            }
        }

        // ---- V4 Security & Reliability Card ----
        item {
            SettingsCard("الحماية الذكية ومكافحة تجاوز الدخول (V4)") {
                SettingToggleRow(
                    title = "وضع HTTPS الذكي (إصلاح تحذير اتصال غير آمن)",
                    subtitle = "يرفض 443 لغير المسجلين بـ TCP-RST بدلاً من شهادة وهمية — بدون أي أخطاء SSL",
                    checked = smartHttps,
                    onCheckedChange = { smartHttps = it }
                )
                SettingToggleRow(
                    title = "حماية IPv6 (ip6tables)",
                    subtitle = "يمنع الهواتف الحديثة من تجاوز صفحة الدخول عبر IPv6",
                    checked = ipv6Guard,
                    onCheckedChange = { ipv6Guard = it }
                )
                SettingToggleRow(
                    title = "حظر QUIC (UDP 443) و DoT (TCP 853)",
                    subtitle = "يمنع الوصول للإنترنت عبر HTTP/3 قبل تسجيل الدخول",
                    checked = blockQuic,
                    onCheckedChange = { blockQuic = it }
                )
                SettingToggleRow(
                    title = "ربط صارم IP + MAC",
                    subtitle = "منع انتحال IP بعد تسجيل الدخول",
                    checked = strictMac,
                    onCheckedChange = { strictMac = it }
                )
                SettingToggleRow(
                    title = "حجب فوري لغير المصرح لهم",
                    subtitle = "إسقاط جميع حزم العملاء غير المسجلين أو المنتهي رصيدهم",
                    checked = enableAutoDrop,
                    onCheckedChange = { enableAutoDrop = it }
                )
            }
        }

        // ---- Self-Healing & Background Persistence ----
        item {
            SettingsCard("العمل المستمر والإصلاح الذاتي") {
                SettingToggleRow(
                    title = "الإصلاح الذاتي التلقائي (Watchdog)",
                    subtitle = "يراقب الخادم وقواعد الجدار الناري والعدادات ويعيد بناءها عند أي خلل",
                    checked = autoHeal,
                    onCheckedChange = { autoHeal = it }
                )
                SettingToggleRow(
                    title = "التشغيل التلقائي عند إعادة التشغيل / الإغلاق",
                    subtitle = "يستمر النظام بالعمل وحساب الاستهلاك حتى عند إغلاق التطبيق",
                    checked = autoStartBoot,
                    onCheckedChange = { autoStartBoot = it }
                )
                SettingToggleRow(
                    title = "تفعيل NAT Masquerade تلقائياً",
                    subtitle = "يضمن تمرير الإنترنت للعملاء المسجلين عبر واجهة الإنترنت",
                    checked = natMasq,
                    onCheckedChange = { natMasq = it }
                )
                SettingToggleRow(
                    title = "توفير البطارية والحرارة",
                    subtitle = "يقلل وتيرة الفحص لتقليل استهلاك الطاقة",
                    checked = powerSave,
                    onCheckedChange = { viewModel.setPowerSave(it) }
                )
                SettingToggleRow(
                    title = "تقييد السرعة لكل عميل (tc)",
                    subtitle = "تطبيق حدود سرعة التنزيل والرفع لكل مستخدم",
                    checked = enableTc,
                    onCheckedChange = { enableTc = it }
                )
                SettingToggleRow(
                    title = "توجيه DNS لبوابة الدخول (dnsmasq)",
                    subtitle = "فتح صفحة الدخول تلقائياً عند الاتصال بالشبكة",
                    checked = enableDnsmasq,
                    onCheckedChange = { enableDnsmasq = it }
                )
                SettingToggleRow(
                    title = "محاكاة استهلاك (وضع العرض بدون Root)",
                    subtitle = "فقط للتجربة على أجهزة بدون Root",
                    checked = simulateDemo,
                    onCheckedChange = { simulateDemo = it }
                )
            }
        }

        // ---- Network & Server Params ----
        item {
            SettingsCard("إعدادات الشبكة والبوابة") {
                OutlinedTextField(value = gatewayIp, onValueChange = { gatewayIp = it }, label = { Text("عنوان البوابة (Gateway IP)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = hotspotIface, onValueChange = { hotspotIface = it }, label = { Text("واجهة الهوتسبوت") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = upstreamIface, onValueChange = { upstreamIface = it }, label = { Text("واجهة الإنترنت") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = serverPort, onValueChange = { serverPort = it }, label = { Text("منفذ HTTP") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = checkInterval, onValueChange = { checkInterval = it }, label = { Text("فحص (ثانية)") }, singleLine = true, modifier = Modifier.weight(1f))
                }
            }
        }

        // ---- Portal Branding ----
        item {
            SettingsCard("هوية صفحة الدخول") {
                OutlinedTextField(value = portalTitle, onValueChange = { portalTitle = it }, label = { Text("عنوان البوابة") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(value = companyName, onValueChange = { companyName = it }, label = { Text("اسم الشبكة / الجهة") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(value = welcomeMsg, onValueChange = { welcomeMsg = it }, label = { Text("رسالة الترحيب") }, modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(value = supportContact, onValueChange = { supportContact = it }, label = { Text("بيانات الدعم الفني") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        }

        // ---- Admin Credentials ----
        item {
            SettingsCard("بيانات دخول لوحة الإدارة (/admin)") {
                OutlinedTextField(value = adminUser, onValueChange = { adminUser = it }, label = { Text("اسم المستخدم") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = adminPass,
                    onValueChange = { adminPass = it },
                    label = { Text("كلمة المرور") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = {
                        if (adminUser.isNotBlank() && adminPass.isNotBlank()) {
                            viewModel.updateAdminCredentials(AdminCredentials(adminUser.trim(), adminPass))
                            Toast.makeText(context, "تم تحديث بيانات المدير", Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MikroTikCyan),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Security, null, tint = Color(0xFF04121C), modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("تحديث بيانات الإدارة", color = Color(0xFF04121C), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = RouterOsNavyCard)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, color = MikroTikCyan, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, lineHeight = 16.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = MikroTikGreen
            )
        )
    }
}
