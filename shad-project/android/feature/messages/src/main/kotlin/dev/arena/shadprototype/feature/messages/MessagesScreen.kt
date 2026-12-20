package dev.arena.shadprototype.feature.messages

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.arena.shadprototype.designsystem.ShadTokens
import dev.arena.shadprototype.domain.LearningRepository
import kotlinx.coroutines.launch

class MessagesViewModel(private val repository: LearningRepository) : ViewModel() {
    val messages = repository.messages
    fun send(text: String) { viewModelScope.launch { repository.sendMessage(text) } }
}

private data class Conversation(val id: String, val name: String, val preview: String, val time: String, val type: String, val avatar: String)

private val demoConversations = listOf(
    Conversation("sport", "هماهنگی زیبا از ورزش", "شرکت در مسابقات استانی", "۱۰:۴۹", "کانال", "و"),
    Conversation("mohsen", "محسن محمدی", "سلام خوبی؟ درس چند امتحان داریم؟", "۱۰:۴۹", "شخصی", "م"),
    Conversation("sadeghi", "محمدرضا صادقی", "تمرین‌های ریاضی، فصل نهم", "۱۰:۰۰", "شخصی", "ص"),
    Conversation("persian", "کلاس ادبیات فارسی", "خلاصه درس جدید", "۰۹:۴۳", "گروه", "ا"),
    Conversation("live", "پخش زنده", "در حال پخش…", "۰۹:۴۲", "کانال", "ز"),
    Conversation("films", "فیلم و سریال شاد", "باب اسفنجی جدید", "۰۸:۳۳", "کانال", "ف"),
    Conversation("ashkan", "اشکان نوذری", "لینک مسابقه را به من بده", "۰۸:۳۲", "شخصی", "ن"),
)

@Composable
fun MessagesScreen(viewModel: MessagesViewModel, onBack: () -> Unit) {
    val messages by viewModel.messages.collectAsState()
    var text by rememberSaveable { mutableStateOf("") }
    var selectedChatId by rememberSaveable { mutableStateOf<String?>(null) }
    var filter by rememberSaveable { mutableStateOf("همه") }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val selectedChat = demoConversations.firstOrNull { it.id == selectedChatId }

    if (selectedChat == null) {
        Column(Modifier.fillMaxSize().background(Color.White).padding(horizontal = 10.dp).testTag("message-inbox")) {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                IconButton(onClick = onBack) { Icon(Icons.Outlined.ArrowBack, contentDescription = "بازگشت") }
                Text("۲ داستان", color = ShadTokens.text, style = MaterialTheme.typography.titleSmall)
                Row {
                    listOf("م", "آ").forEach { initial ->
                        androidx.compose.material3.Surface(modifier = Modifier.padding(start = 4.dp).size(32.dp), shape = CircleShape, color = ShadTokens.mint) {
                            androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) { Text(initial, color = ShadTokens.accent, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
                IconButton(onClick = { searchOpen = !searchOpen; query = "" }) { Icon(Icons.Outlined.Search, contentDescription = "جست‌وجوی گفتگو") }
            }
            if (searchOpen) TextField(value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(), label = { Text("جست‌وجو در گفتگوها") }, singleLine = true)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("همه", "شخصی", "گروه", "کانال").forEach { item ->
                    FilterChip(selected = filter == item, onClick = { filter = item }, label = { Text(item) })
                }
            }
            val filtered = demoConversations.filter { (filter == "همه" || it.type == filter) && it.name.contains(query.trim()) }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(filtered, key = { it.id }) { conversation ->
                    Row(
                        Modifier.fillMaxWidth().clickable { selectedChatId = conversation.id }.padding(vertical = 7.dp, horizontal = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        androidx.compose.material3.Surface(modifier = Modifier.size(44.dp), shape = CircleShape, color = Color(0xFFE7F5F2)) {
                            androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) { Text(conversation.avatar, color = ShadTokens.accent, fontWeight = FontWeight.Bold) }
                        }
                        Column(Modifier.weight(1f)) {
                            Text(conversation.name, color = ShadTokens.text, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                            Text(conversation.preview, color = ShadTokens.secondaryText, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        }
                        Text(conversation.time, color = ShadTokens.secondaryText, style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (filtered.isEmpty()) item { Text("گفتگویی پیدا نشد.", modifier = Modifier.padding(20.dp), color = ShadTokens.secondaryText) }
            }
            Text("پیام‌ها فقط در حافظهٔ این پیش‌نمایش ثبت می‌شوند.", modifier = Modifier.padding(vertical = 6.dp), color = ShadTokens.secondaryText, style = MaterialTheme.typography.labelSmall)
        }
    } else {
        Column(Modifier.fillMaxSize().background(Color.White).padding(horizontal = 10.dp, vertical = 6.dp).testTag("message-chat")) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { selectedChatId = null }) { Icon(Icons.Outlined.ArrowBack, contentDescription = "بازگشت به گفتگوها") }
                Column(Modifier.weight(1f)) {
                    Text(selectedChat.name, color = ShadTokens.text, style = MaterialTheme.typography.titleSmall)
                    Text("پیش‌نمایش محلی · بدون سرور", color = ShadTokens.secondaryText, style = MaterialTheme.typography.labelSmall)
                }
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), reverseLayout = true) {
                items(messages.reversed(), key = { it.id }) { message ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (message.own) Arrangement.Start else Arrangement.End) {
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = if (message.own) ShadTokens.outgoingStart else ShadTokens.incomingMessage)
                        ) {
                            Text(message.text, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), color = if (message.own) Color.White else ShadTokens.text)
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextField(value = text, onValueChange = { text = it }, modifier = Modifier.weight(1f).testTag("message-input"), label = { Text("پیام") }, singleLine = true)
                Button(onClick = { viewModel.send(text); text = "" }, enabled = text.isNotBlank()) { Text("ارسال") }
            }
        }
    }
}
