package com.agon.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.ConfirmationNumber
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.agon.app.model.VoucherStatus
import com.agon.app.ui.screens.ClientsScreen
import com.agon.app.ui.screens.DashboardScreen
import com.agon.app.ui.screens.NetworkScreen
import com.agon.app.ui.screens.PortalPreviewScreen
import com.agon.app.ui.screens.ProfilesScreen
import com.agon.app.ui.screens.SettingsScreen
import com.agon.app.ui.screens.TerminalScreen
import com.agon.app.ui.screens.VouchersScreen
import com.agon.app.ui.theme.AgonAppTheme
import com.agon.app.ui.theme.MikroTikAmber
import com.agon.app.ui.theme.MikroTikCyan
import com.agon.app.ui.theme.MikroTikGreen
import com.agon.app.ui.theme.MikroTikPurple
import com.agon.app.ui.theme.MikroTikRed
import com.agon.app.ui.theme.RouterOsNavyCard
import com.agon.app.ui.theme.RouterOsNavyDark
import com.agon.app.ui.theme.RouterOsNavySurface
import com.agon.app.viewmodel.MainViewModel

class MainActivity : ComponentActivity() {

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.NEARBY_WIFI_DEVICES) != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.NEARBY_WIFI_DEVICES)
        }
        if (needed.isNotEmpty()) requestPermissionLauncher.launch(needed.toTypedArray())

        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                AgonAppTheme {
                    MainApp()
                }
            }
        }
    }
}

data class NavItem(
    val title: String,
    val icon: ImageVector,
    val index: Int
)

@Composable
fun MainApp(viewModel: MainViewModel = viewModel()) {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) }
    var activeSubScreen by remember { mutableStateOf<String?>(null) }

    val isRunning by viewModel.isPortalRunning.collectAsState()
    val activeSessions by viewModel.activeSessions.collectAsState()
    val vouchers by viewModel.vouchers.collectAsState()
    val portalConfig by viewModel.portalConfig.collectAsState()

    // Proper system Back handling for sub-screens
    BackHandler(enabled = activeSubScreen != null) {
        activeSubScreen = null
    }

    val navItems = listOf(
        NavItem("الرئيسية", Icons.Rounded.Dashboard, 0),
        NavItem("الشبكة", Icons.Rounded.Wifi, 1),
        NavItem("العملاء", Icons.Rounded.Devices, 2),
        NavItem("القسائم", Icons.Rounded.ConfirmationNumber, 3),
        NavItem("المزيد", Icons.Rounded.Menu, 4)
    )

    val subScreenTitle = when (activeSubScreen) {
        "profiles" -> "باقات السرعة والوقت"
        "portal" -> "معاينة صفحة الدخول"
        "terminal" -> "الطرفية والأوامر (Root)"
        "settings" -> "الإعدادات الذكية والأمان"
        "admin" -> "لوحة الويب العربية"
        else -> null
    }

    Scaffold(
        topBar = {
            Surface(
                color = RouterOsNavySurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (activeSubScreen != null) {
                            IconButton(
                                onClick = { activeSubScreen = null },
                                modifier = Modifier.testTag("top_back_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "رجوع",
                                    tint = Color.White
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MikroTikCyan),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WifiTethering,
                                    contentDescription = null,
                                    tint = Color(0xFF04121C),
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                        }

                        Column {
                            Text(
                                text = subScreenTitle ?: "MikroTik HotSpot V4",
                                fontWeight = FontWeight.Black,
                                fontSize = 16.sp,
                                color = Color.White
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(if (isRunning) MikroTikGreen else MikroTikRed)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = if (isRunning) "يعمل (${portalConfig.serverPort}) • حماية فعّالة" else "متوقف",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isRunning) MikroTikGreen else Color(0xFF94A3B8)
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = { viewModel.togglePortal(context) },
                        modifier = Modifier.testTag("top_power_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(if (isRunning) MikroTikRed.copy(alpha = 0.2f) else MikroTikGreen.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PowerSettingsNew,
                                contentDescription = "تشغيل / إيقاف البوابة",
                                tint = if (isRunning) MikroTikRed else MikroTikGreen,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        },
        bottomBar = {
            NavigationBar(
                containerColor = RouterOsNavySurface,
                contentColor = Color.White,
                tonalElevation = 8.dp
            ) {
                navItems.forEach { item ->
                    val isSelected = activeSubScreen == null && selectedTab == item.index
                    val badgeCount = when (item.index) {
                        2 -> activeSessions.size
                        3 -> vouchers.count { it.status == VoucherStatus.UNUSED }
                        else -> 0
                    }

                    NavigationBarItem(
                        icon = {
                            if (badgeCount > 0 && !isSelected) {
                                BadgedBox(badge = {
                                    Badge(containerColor = MikroTikCyan) {
                                        Text("$badgeCount", fontSize = 10.sp, color = Color(0xFF04121C), fontWeight = FontWeight.Bold)
                                    }
                                }) {
                                    Icon(item.icon, contentDescription = item.title)
                                }
                            } else {
                                Icon(item.icon, contentDescription = item.title)
                            }
                        },
                        label = {
                            Text(
                                text = item.title,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        selected = isSelected,
                        onClick = {
                            activeSubScreen = null
                            selectedTab = item.index
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MikroTikCyan,
                            selectedTextColor = MikroTikCyan,
                            unselectedIconColor = Color(0xFF94A3B8),
                            unselectedTextColor = Color(0xFF94A3B8),
                            indicatorColor = MikroTikCyan.copy(alpha = 0.16f)
                        )
                    )
                }
            }
        },
        containerColor = RouterOsNavyDark
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val target = activeSubScreen ?: "tab_$selectedTab"
            Crossfade(targetState = target, label = "screen_transition") { current ->
                when (current) {
                    "tab_0" -> DashboardScreen(
                        viewModel = viewModel,
                        onNavigateToTab = { selectedTab = it; activeSubScreen = null },
                        onOpenSubScreen = { activeSubScreen = it }
                    )
                    "tab_1" -> NetworkScreen(viewModel = viewModel)
                    "tab_2" -> ClientsScreen(viewModel = viewModel)
                    "tab_3" -> VouchersScreen(viewModel = viewModel)
                    "tab_4" -> MoreHubScreen(onOpenSubScreen = { activeSubScreen = it })
                    "profiles" -> ProfilesScreen(viewModel = viewModel)
                    "portal" -> PortalPreviewScreen(viewModel = viewModel)
                    "terminal" -> TerminalScreen(viewModel = viewModel)
                    "settings" -> SettingsScreen(viewModel = viewModel)
                    "admin" -> AdminPanelScreen("http://${portalConfig.gatewayIp}:${portalConfig.serverPort}/admin")
                    else -> DashboardScreen(
                        viewModel = viewModel,
                        onNavigateToTab = { selectedTab = it; activeSubScreen = null },
                        onOpenSubScreen = { activeSubScreen = it }
                    )
                }
            }
        }
    }
}

@Composable
private fun MoreHubScreen(onOpenSubScreen: (String) -> Unit) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(RouterOsNavyDark),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "أدوات وإعدادات متقدمة",
                color = Color.White,
                fontWeight = FontWeight.Black,
                fontSize = 18.sp,
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }
        item {
            MoreMenuRow("الإعدادات الذكية والأمان", "HTTPS الآمن، IPv6، الإصلاح الذاتي، التشغيل التلقائي", Icons.Rounded.Settings, MikroTikCyan) {
                onOpenSubScreen("settings")
            }
        }
        item {
            MoreMenuRow("باقات السرعة والوقت", "إنشاء وتعديل الباقات والسرعات والأسعار", Icons.Rounded.Speed, MikroTikGreen) {
                onOpenSubScreen("profiles")
            }
        }
        item {
            MoreMenuRow("لوحة الإدارة عبر الويب (RTL)", "إدارة القيود، الحظر، وتخصيص صفحة الدخول", Icons.Rounded.AdminPanelSettings, MikroTikPurple) {
                onOpenSubScreen("admin")
            }
        }
        item {
            MoreMenuRow("معاينة صفحة دخول العملاء", "عرض مباشر لصفحة تسجيل الدخول", Icons.Rounded.Language, MikroTikCyan) {
                onOpenSubScreen("portal")
            }
        }
        item {
            MoreMenuRow("الطرفية (Root Shell Terminal)", "تنفيذ أوامر الشبكة ومتابعة سجلات النظام", Icons.Rounded.Terminal, MikroTikAmber) {
                onOpenSubScreen("terminal")
            }
        }
    }
}

@Composable
private fun MoreMenuRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    color: Color,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = RouterOsNavyCard)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(color.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(24.dp))
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AdminPanelScreen(url: String) {
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.cacheMode = WebSettings.LOAD_NO_CACHE
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = true
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false
                }
                loadUrl(url)
            }
        },
        update = { view ->
            if (view.url == null || !view.url!!.startsWith(url.substringBefore("/admin"))) {
                view.loadUrl(url)
            }
        }
    )
}
