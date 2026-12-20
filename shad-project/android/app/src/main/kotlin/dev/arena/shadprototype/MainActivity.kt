package dev.arena.shadprototype

import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.arena.shadprototype.data.DemoLearningRepository
import dev.arena.shadprototype.designsystem.ShadTheme
import dev.arena.shadprototype.designsystem.ShadTokens
import dev.arena.shadprototype.domain.LearningRepository
import dev.arena.shadprototype.feature.home.HomeScreen
import dev.arena.shadprototype.feature.home.HomeViewModel
import dev.arena.shadprototype.feature.messages.MessagesScreen
import dev.arena.shadprototype.feature.messages.MessagesViewModel
import dev.arena.shadprototype.model.FeatureFlags

class DemoViewModelFactory(private val repository: LearningRepository) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = when {
        modelClass.isAssignableFrom(HomeViewModel::class.java) -> HomeViewModel(repository) as T
        modelClass.isAssignableFrom(MessagesViewModel::class.java) -> MessagesViewModel(repository) as T
        else -> throw IllegalArgumentException("Unknown ViewModel: ${modelClass.name}")
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = AndroidColor.WHITE
        window.navigationBarColor = AndroidColor.WHITE
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                ShadTheme {
                    val repository = remember { DemoLearningRepository() }
                    val factory = remember(repository) { DemoViewModelFactory(repository) }
                    val flags = remember { FeatureFlags(services = true) }
                    val home: HomeViewModel = viewModel(factory = factory)
                    val messages: MessagesViewModel = viewModel(factory = factory)
                    ShadApp(home, messages, flags)
                }
            }
        }
    }
}

@Composable
private fun ShadApp(home: HomeViewModel, messages: MessagesViewModel, flags: FeatureFlags) {
    var destination by rememberSaveable { mutableStateOf("home") }
    var selectedService by rememberSaveable { mutableStateOf("home") }

    fun openService(id: String) {
        selectedService = id
        destination = when (id) {
            "home" -> "home"
            "messages" -> if (flags.messaging) "messages" else "home"
            "watch", "films", "services" -> "services"
            else -> "home"
        }
    }

    Scaffold(
        containerColor = ShadTokens.surface,
        bottomBar = {
            AppBottomNavigation(destination) { id ->
                destination = id
                selectedService = when (id) {
                    "home" -> "home"
                    "messages" -> "messages"
                    "services" -> "services"
                    else -> id
                }
            }
        }
    ) { contentPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(contentPadding).background(ShadTokens.surface).testTag("app-content")
        ) {
            ServiceTabs(selectedService, ::openService)
            when (destination) {
                "home" -> HomeScreen(home)
                "messages" -> if (flags.messaging) MessagesScreen(messages) {
                    destination = "home"
                    selectedService = "home"
                }
                "settings" -> SettingsScreen()
                "services" -> ServicesScreen(selectedService, ::openService)
                else -> HomeScreen(home)
            }
        }
    }
}

private data class ServiceItem(val id: String, val title: String, val icon: Int, val badge: String? = null)

@Composable
private fun ServiceTabs(active: String, onSelect: (String) -> Unit) {
    val items = listOf(
        ServiceItem("home", "شادینو", R.drawable.shad_logo_current_apk),
        ServiceItem("messages", "پیام‌رسان", R.drawable.service_messages, "۴"),
        ServiceItem("watch", "تماشا", R.drawable.service_watch),
        ServiceItem("films", "فیلم و سریال", R.drawable.service_film, "جدید"),
    )
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 7.dp, vertical = 5.dp).testTag("service-tabs"),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items.forEach { item ->
            val selected = active == item.id
            Card(
                modifier = Modifier.width(82.dp).height(80.dp).clickable { onSelect(item.id) }.testTag("top-service-${item.id}"),
                shape = RoundedCornerShape(13.dp),
                border = BorderStroke(1.dp, if (selected) ShadTokens.accent else ShadTokens.divider),
                colors = CardDefaults.cardColors(containerColor = if (selected) Color(0xFFEFFFFB) else Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Box(Modifier.fillMaxSize().padding(5.dp)) {
                    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Image(painterResource(item.icon), contentDescription = null, modifier = Modifier.size(36.dp))
                        Text(item.title, style = MaterialTheme.typography.labelSmall, color = ShadTokens.text, maxLines = 1)
                    }
                    item.badge?.let { badge ->
                        Surface(
                            modifier = Modifier.align(Alignment.TopStart),
                            shape = RoundedCornerShape(10.dp),
                            color = if (badge == "جدید") Color(0xFFD92722) else Color(0xFF148FC4)
                        ) { Text(badge, modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp), color = Color.White, style = MaterialTheme.typography.labelSmall) }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppBottomNavigation(destination: String, onSelect: (String) -> Unit) {
    val items = listOf(
        Triple("settings", "تنظیمات", Icons.Outlined.Settings),
        Triple("home", "شادینو", Icons.Outlined.Home),
        Triple("messages", "پیام‌رسان", Icons.Outlined.ChatBubbleOutline),
        Triple("services", "سرویس‌ها", Icons.Outlined.Apps),
    )
    Row(
        modifier = Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 14.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.Center
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(Color.White)
                .border(1.dp, ShadTokens.divider, RoundedCornerShape(30.dp)).padding(4.dp)
                .testTag("bottom-navigation"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { (id, label, icon) ->
                val selected = destination == id
                Column(
                    modifier = Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(24.dp))
                        .background(if (selected) ShadTokens.mint else Color.Transparent)
                        .clickable { onSelect(id) }.testTag("bottom-destination-$id"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    if (id == "home") Image(painterResource(R.drawable.shad_logo_current_apk), contentDescription = null, modifier = Modifier.size(21.dp))
                    else androidx.compose.material3.Icon(icon, contentDescription = null, modifier = Modifier.size(19.dp), tint = if (selected) ShadTokens.accent else ShadTokens.secondaryText)
                    Text(label, color = if (selected) ShadTokens.accent else ShadTokens.secondaryText, fontSize = 8.sp, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun SettingsScreen() {
    var notifications by rememberSaveable { mutableStateOf(true) }
    var useLightAppearance by rememberSaveable { mutableStateOf(true) }
    Column(Modifier.fillMaxSize().background(Color.White).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("تنظیمات", style = MaterialTheme.typography.headlineSmall, color = ShadTokens.text)
        Text("تنظیمات نمایشی این پیش‌نمایش", style = MaterialTheme.typography.bodySmall, color = ShadTokens.secondaryText)
        SettingRow("حساب کاربری", "محسن احمدی · نمایشی")
        SettingSwitchRow("اعلان‌ها", "تنظیم اعلان‌های برنامه", notifications, "setting-notifications") { notifications = it }
        SettingSwitchRow("ظاهر روشن", "تم این نمونه مستقل از تنظیم دستگاه است", useLightAppearance, "setting-light-theme") { useLightAppearance = it }
        Spacer(Modifier.height(6.dp))
        Text("صفحهٔ تنظیمات و تغییرها فقط در همین نمونهٔ محلی اثر دارند؛ هیچ اتصال به سرور شاد برقرار نیست.", style = MaterialTheme.typography.bodySmall, color = ShadTokens.secondaryText)
    }
}

@Composable
private fun SettingRow(title: String, subtitle: String) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color.White), border = BorderStroke(1.dp, ShadTokens.divider)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(title, color = ShadTokens.text); Text(subtitle, style = MaterialTheme.typography.bodySmall, color = ShadTokens.secondaryText) }
            androidx.compose.material3.Icon(Icons.Outlined.ChevronLeft, contentDescription = null, tint = ShadTokens.secondaryText)
        }
    }
}

@Composable
private fun SettingSwitchRow(title: String, subtitle: String, checked: Boolean, tag: String, onChecked: (Boolean) -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color.White), border = BorderStroke(1.dp, ShadTokens.divider)) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(title, color = ShadTokens.text); Text(subtitle, style = MaterialTheme.typography.bodySmall, color = ShadTokens.secondaryText) }
            androidx.compose.material3.Switch(checked = checked, onCheckedChange = onChecked, modifier = Modifier.testTag(tag))
        }
    }
}

@Composable
private fun ServicesScreen(activeService: String, onSelect: (String) -> Unit) {
    val serviceIds = listOf("home", "messages", "watch", "films")
    val labels = mapOf("home" to "شادینو", "messages" to "پیام‌رسان", "watch" to "تماشا", "films" to "فیلم و سریال")
    if (activeService == "watch" || activeService == "films") {
        Column(Modifier.fillMaxSize().padding(18.dp).testTag("service-detail-$activeService"), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(labels[activeService].orEmpty(), style = MaterialTheme.typography.headlineSmall, color = ShadTokens.text)
            Text("این بخش در پیش‌نمایش، نمای محلی دارد.", color = ShadTokens.secondaryText)
            Text("بازگشت به همهٔ سرویس‌ها", modifier = Modifier.clickable { onSelect("services") }.padding(10.dp), color = ShadTokens.accent)
        }
    } else {
        Column(Modifier.fillMaxSize().padding(16.dp).testTag("services-grid"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("سرویس‌های شاد", style = MaterialTheme.typography.titleLarge, color = ShadTokens.text)
            Text("برای باز کردن هر بخش انتخاب کنید", style = MaterialTheme.typography.bodySmall, color = ShadTokens.secondaryText)
            serviceIds.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { id ->
                        Card(
                            modifier = Modifier.weight(1f).height(106.dp).clickable { onSelect(id) }.testTag("service-card-$id"),
                            shape = RoundedCornerShape(13.dp),
                            border = BorderStroke(1.dp, ShadTokens.divider),
                            colors = CardDefaults.cardColors(containerColor = Color.White)
                        ) {
                            Row(Modifier.fillMaxSize().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Image(painterResource(serviceImage(id)), contentDescription = null, modifier = Modifier.size(38.dp))
                                Text(labels[id].orEmpty(), style = MaterialTheme.typography.labelLarge, color = ShadTokens.text)
                            }
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

private fun serviceImage(id: String): Int = when (id) {
    "messages" -> R.drawable.service_messages
    "watch" -> R.drawable.service_watch
    "films" -> R.drawable.service_film
    else -> R.drawable.shad_logo_current_apk
}
