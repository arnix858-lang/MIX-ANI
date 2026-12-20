package com.arnix.animix

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Bg = Color(0xFF0B0D14)
private val Panel = Color(0xFF171B28)
private val Accent = Color(0xFF9B6BFF)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MixAniApp() }
    }
}

@Composable
fun MixAniApp() {
    var query by remember { mutableStateOf("") }
    var selectedTab by remember { mutableIntStateOf(0) }
    val demo = listOf(
        Anime("Поднятие уровня в одиночку", "Экшен • Фэнтези", "Новый сезон"),
        Anime("Атака титанов", "Экшен • Драма", "Завершено"),
        Anime("Магическая битва", "Экшен • Сёнэн", "Популярное"),
        Anime("Клинок, рассекающий демонов", "Приключения • Фэнтези", "Популярное"),
        Anime("Фрирен, провожающая в последний путь", "Приключения • Фэнтези", "Рекомендуем")
    )
    val shown = demo.filter { it.title.contains(query, ignoreCase = true) }
    MaterialTheme(colorScheme = darkColorScheme(
        primary = Accent, background = Bg, surface = Panel,
        onBackground = Color.White, onSurface = Color.White
    )) {
        Scaffold(
            containerColor = Bg,
            bottomBar = {
                NavigationBar(containerColor = Panel) {
                    NavigationBarItem(selected = selectedTab == 0, onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Default.Home, null) }, label = { Text("Главная") })
                    NavigationBarItem(selected = selectedTab == 1, onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Default.Search, null) }, label = { Text("Каталог") })
                    NavigationBarItem(selected = selectedTab == 2, onClick = { selectedTab = 2 },
                        icon = { Icon(Icons.Default.Favorite, null) }, label = { Text("Избранное") })
                }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp)) {
                Spacer(Modifier.height(22.dp))
                Text("MIX-ANI", color = Accent, fontSize = 28.sp, fontWeight = FontWeight.Black)
                Text("Ваш мир аниме", color = Color.LightGray, fontSize = 13.sp)
                Spacer(Modifier.height(20.dp))
                OutlinedTextField(
                    value = query, onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Найти аниме...") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Accent,
                        unfocusedBorderColor = Color.DarkGray
                    )
                )
                Spacer(Modifier.height(22.dp))
                Text(if (selectedTab == 1) "Каталог" else if (selectedTab == 2) "Избранное" else "Популярное аниме",
                    fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(shown) { anime ->
                        AnimeCard(anime)
                    }
                }
            }
        }
    }
}

data class Anime(val title: String, val genres: String, val tag: String)

@Composable
fun AnimeCard(anime: Anime) {
    Row(
        Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp))
            .clickable { }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(width = 82.dp, height = 112.dp)
                .background(Color(0xFF302747), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) { Text("ANI", color = Accent, fontWeight = FontWeight.Black, fontSize = 19.sp) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(anime.title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Spacer(Modifier.height(6.dp))
            Text(anime.genres, color = Color.LightGray, fontSize = 12.sp)
            Spacer(Modifier.height(10.dp))
            Text(anime.tag, color = Accent, fontSize = 12.sp)
        }
    }
}
