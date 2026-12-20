package dev.arena.shadprototype.feature.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.arena.shadprototype.designsystem.ShadTokens
import dev.arena.shadprototype.domain.LearningRepository
import dev.arena.shadprototype.model.Assignment
import dev.arena.shadprototype.model.Lesson
import dev.arena.shadprototype.model.UiState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class HomeUiState(val lessons: List<Lesson>, val assignments: List<Assignment>)

class HomeViewModel(repository: LearningRepository) : ViewModel() {
    val state: StateFlow<UiState<HomeUiState>> = combine(repository.lessons, repository.assignments) { lessons, assignments ->
        if (lessons.isEmpty() && assignments.isEmpty()) UiState.Empty else UiState.Ready(HomeUiState(lessons, assignments))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UiState.Loading)
}

private data class HomeImageCard(val title: String, val imageId: Int)

@Composable
fun HomeScreen(viewModel: HomeViewModel) {
    val state by viewModel.state.collectAsState()
    var selectedCard by rememberSaveable { mutableStateOf<String?>(null) }
    val subjects = listOf(
        HomeImageCard("ریاضیات", R.drawable.education_math),
        HomeImageCard("فیزیک", R.drawable.education_physics),
        HomeImageCard("تاریخ", R.drawable.education_history),
        HomeImageCard("جامعه", R.drawable.education_community),
    )
    val events = listOf(
        HomeImageCard("رویدادها", R.drawable.event_one),
        HomeImageCard("شاد بازی", R.drawable.event_two),
        HomeImageCard("مسابقه", R.drawable.event_three),
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(Color.White).testTag("home-feed"),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        item {
            Image(painterResource(R.drawable.banner_event), contentDescription = "رویداد دانش‌آموزی", modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { selectedCard = "رویداد دانش‌آموزی کی برد" }, contentScale = ContentScale.Crop)
        }
        item {
            Image(painterResource(R.drawable.banner_orange), contentDescription = "رویدادهای دانش‌آموزی", modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).clickable { selectedCard = "رویدادهای دانش‌آموزی" }, contentScale = ContentScale.Crop)
        }
        item { HomeSectionTitle("آموزش", "مشاهده همه") { selectedCard = "همهٔ آموزش‌ها" } }
        item { ImageCardRow(subjects) { selectedCard = it } }
        item { HomeSectionTitle("رویداد", "مشاهده همه") { selectedCard = "همهٔ رویدادها" } }
        item { ImageCardRow(events) { selectedCard = it } }
        item { HomeSectionTitle("درس‌های من", "نمونهٔ محلی") { selectedCard = "درس‌های من" } }
        when (val current = state) {
            UiState.Loading -> item { Text("در حال آماده‌سازی…", color = ShadTokens.secondaryText, modifier = Modifier.padding(8.dp)) }
            UiState.Empty -> item { Text("موردی وجود ندارد.", color = ShadTokens.secondaryText, modifier = Modifier.padding(8.dp)) }
            is UiState.Error -> item { Text(current.message, color = ShadTokens.secondaryText, modifier = Modifier.padding(8.dp)) }
            is UiState.Ready -> items(current.value.lessons, key = { it.id }) { lesson ->
                Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(11.dp)) {
                    Column(Modifier.fillMaxWidth().clickable { selectedCard = lesson.title }.padding(12.dp)) {
                        Text(lesson.title, color = ShadTokens.text, style = MaterialTheme.typography.titleSmall)
                        Text("${lesson.teacher} • ${lesson.time}", color = ShadTokens.secondaryText, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }

    selectedCard?.let { title ->
        AlertDialog(
            onDismissRequest = { selectedCard = null },
            title = { Text(title) },
            text = { Text("این بخش در نمونهٔ مستقل فقط به‌صورت محلی نمایش داده می‌شود؛ هیچ درخواستی به سرور شاد ارسال نمی‌شود.") },
            confirmButton = { TextButton(onClick = { selectedCard = null }) { Text("باشه") } }
        )
    }
}

@Composable
private fun HomeSectionTitle(title: String, action: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(title, color = ShadTokens.text, style = MaterialTheme.typography.titleSmall)
        Text(action, color = ShadTokens.secondaryText, style = MaterialTheme.typography.labelSmall, modifier = Modifier.clickable(onClick = onClick))
    }
}

@Composable
private fun ImageCardRow(cards: List<HomeImageCard>, onClick: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        cards.forEach { card ->
            Image(
                painter = painterResource(card.imageId),
                contentDescription = card.title,
                modifier = Modifier.width(88.dp).height(108.dp).clip(RoundedCornerShape(10.dp)).clickable { onClick(card.title) },
                contentScale = ContentScale.Crop
            )
        }
        Spacer(Modifier.size(1.dp))
    }
}
