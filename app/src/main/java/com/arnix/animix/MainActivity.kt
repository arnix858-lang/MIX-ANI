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
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

private val Bg = Color(0xFF0B0D14)
private val Panel = Color(0xFF171B28)
private val Accent = Color(0xFF9B6BFF)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val tokenStore = TokenStore(this)
        setContent { MixAniApp(tokenStore) }
    }
}

@Composable
fun MixAniApp(tokenStore: TokenStore) {
    var query by remember { mutableStateOf("") }
    var token by remember { mutableStateOf(tokenStore.getToken()) }
    var showSettings by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<KodikAnime>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var searched by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val api = remember { KodikApi() }

    MaterialTheme(colorScheme = darkColorScheme(
        primary = Accent, background = Bg, surface = Panel,
        onBackground = Color.White, onSurface = Color.White
    )) {
        Scaffold(
            containerColor = Bg,
            topBar = {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("MIX-ANI", color = Accent, fontSize = 28.sp, fontWeight = FontWeight.Black)
                        Text("Ваш мир аниме", color = Color.LightGray, fontSize = 13.sp)
                    }
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Default.Settings, contentDescription = "Настройки")
                    }
                }
            },
            bottomBar = {
                NavigationBar(containerColor = Panel) {
                    NavigationBarItem(selected = true, onClick = { }, icon = { Icon(Icons.Default.Home, null) }, label = { Text("Главная") })
                    NavigationBarItem(selected = false, onClick = { }, icon = { Icon(Icons.Default.Search, null) }, label = { Text("Поиск") })
                    NavigationBarItem(selected = false, onClick = { }, icon = { Icon(Icons.Default.Favorite, null) }, label = { Text("Избранное") })
                }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Название аниме...") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Accent, unfocusedBorderColor = Color.DarkGray)
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        if (token.isBlank()) {
                            showSettings = true
                        } else {
                            loading = true
                            error = ""
                            searched = true
                            scope.launch {
                                try {
                                    results = api.search(token, query)
                                    if (results.isEmpty()) error = "Ничего не найдено."
                                } catch (e: Exception) {
                                    error = e.message ?: "Не удалось выполнить поиск."
                                    results = emptyList()
                                } finally {
                                    loading = false
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Accent)
                ) { Text("Найти аниме") }

                Spacer(Modifier.height(18.dp))
                Text(if (searched) "Результаты поиска" else "Поиск аниме в Kodik", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                if (loading) {
                    Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Accent)
                    }
                } else if (error.isNotBlank()) {
                    Text(error, color = Color(0xFFFF8A80), modifier = Modifier.padding(vertical = 12.dp))
                } else if (!searched) {
                    Text("Введите название аниме. Для поиска сначала добавьте свой токен Kodik в настройках.", color = Color.LightGray)
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(results) { anime -> AnimeCard(anime) }
                }
            }
        }

        if (showSettings) {
            var editedToken by remember { mutableStateOf(token) }
            AlertDialog(
                onDismissRequest = { showSettings = false },
                title = { Text("Настройки Kodik") },
                text = {
                    Column {
                        Text("Введите свой API-токен Kodik. Он будет сохранён в зашифрованном локальном хранилище и не попадёт в GitHub.")
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = editedToken,
                            onValueChange = { editedToken = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("API-токен") },
                            singleLine = true
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        tokenStore.saveToken(editedToken)
                        token = editedToken.trim()
                        showSettings = false
                    }) { Text("Сохранить") }
                },
                dismissButton = {
                    TextButton(onClick = { showSettings = false }) { Text("Отмена") }
                }
            )
        }
    }
}

@Composable
fun AnimeCard(anime: KodikAnime) {
    Row(
        Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (anime.screenshot.isNotBlank()) {
            AsyncImage(
                model = anime.screenshot,
                contentDescription = anime.title,
                modifier = Modifier.size(width = 88.dp, height = 116.dp)
            )
        } else {
            Box(Modifier.size(width = 88.dp, height = 116.dp).background(Color(0xFF302747), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                Text("ANI", color = Accent, fontWeight = FontWeight.Black, fontSize = 20.sp)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(anime.title, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            if (anime.originalTitle.isNotBlank()) Text(anime.originalTitle, color = Color.LightGray, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            Text(listOf(anime.year, anime.translation, anime.episodesCount.takeIf { it.isNotBlank() }?.let { "$it серий" }).filterNotNull().filter { it.isNotBlank() }.joinToString(" • "), color = Accent, fontSize = 12.sp)
            Text(anime.type, color = Color.Gray, fontSize = 11.sp)
        }
    }
}
