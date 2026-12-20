package com.arnix.animix

import android.annotation.SuppressLint
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.DisposableEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.media3.ui.AspectRatioFrameLayout
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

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
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("mix_ani_data", android.content.Context.MODE_PRIVATE) }
    var query by remember { mutableStateOf("") }
    var token by remember { mutableStateOf(tokenStore.getToken()) }
    var showSettings by remember { mutableStateOf(false) }
    var updateStatus by remember { mutableStateOf("Обновления проверяются через GitHub Releases.") }
    var updating by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf(loadAnimeCache(prefs)) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var searched by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf("home") }
    var selectedAnime by remember { mutableStateOf<KodikAnime?>(null) }
    var selectedUrl by remember { mutableStateOf<String?>(null) }
    var resolvingStream by remember { mutableStateOf(false) }
    var playerStatus by remember { mutableStateOf("") }
    var favorites by remember { mutableStateOf(loadSaved(prefs, "favorites")) }
    var history by remember { mutableStateOf(loadSaved(prefs, "history")) }
    val scope = rememberCoroutineScope()
    val api = remember { KodikApi() }

    fun openPlayer(url: String, episodeNumber: Int = 0) {
        if (url.isBlank()) { error = "Ссылка на серию отсутствует."; return }
        selectedUrl = null
        resolvingStream = true
        playerStatus = "Ищу прямой HLS / M3U8-поток..."
        page = "player"
        val anime = selectedAnime
        if (anime != null) {
            val updated = (listOf(anime.id) + history.filterNot { it == anime.id }).take(30)
            history = updated
            prefs.edit().putString("history", JSONArray(updated).toString()).apply()
        }
        scope.launch {
            try {
                selectedUrl = KodikStreamResolver().resolve(url, episodeNumber)
                playerStatus = ""
            } catch (e: Exception) {
                playerStatus = e.message ?: "Не удалось получить прямой поток."
            } finally {
                resolvingStream = false
            }
        }
    }

    fun runSearch(text: String) {
        
        if (text.isBlank()) { error = "Введите название аниме."; return }
        loading = true; error = ""; searched = true
        scope.launch {
            try {
                val (foundToken, foundResults) = api.searchAutomatically(text, token)
                if (token.isBlank() || foundToken != token) { tokenStore.saveToken(foundToken); token = foundToken }
                results = foundResults
                saveAnimeCache(prefs, results)
                if (results.isEmpty()) error = "Ничего не найдено."
            } catch (e: Exception) {
                error = e.message ?: "Не удалось выполнить поиск."
                results = emptyList()
            } finally { loading = false }
        }
    }

    BackHandler(enabled = page != "home") {
        when (page) {
            "player" -> page = "details"
            "details" -> { page = "home"; selectedAnime = null }
            else -> page = "home"
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Bg, surface = Panel, onBackground = Color.White, onSurface = Color.White)) {
        Scaffold(containerColor = Bg, topBar = {
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                if (page != "home") IconButton(onClick = {
                    when (page) { "player" -> page = "details"; else -> { page = "home"; selectedAnime = null } }
                }) { Icon(Icons.Default.ArrowBack, "Назад") }
                Column(Modifier.weight(1f)) {
                    Text("MIX-ANI", color = Accent, fontSize = 27.sp, fontWeight = FontWeight.Black)
                    Text(when(page) { "details" -> "Информация об аниме"; "player" -> "Просмотр"; "favorites" -> "Избранное"; "history" -> "История"; else -> "Ваш мир аниме" }, color = Color.LightGray, fontSize = 12.sp)
                }
                IconButton(onClick = { showSettings = true }) { Icon(Icons.Default.Settings, "Настройки") }
            }
        }, bottomBar = {
            if (page == "home" || page == "favorites" || page == "history") {
                NavigationBar(containerColor = Panel) {
                    NavigationBarItem(selected = page == "home", onClick = { page = "home" }, icon = { Icon(Icons.Default.Home, null) }, label = { Text("Главная") })
                    NavigationBarItem(selected = page == "favorites", onClick = { page = "favorites" }, icon = { Icon(Icons.Default.Favorite, null) }, label = { Text("Избранное") })
                    NavigationBarItem(selected = page == "history", onClick = { page = "history" }, icon = { Icon(Icons.Default.Search, null) }, label = { Text("История") })
                }
            }
        }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
                when (page) {
                    "player" -> {
                        when {
                            resolvingStream -> Box(Modifier.fillMaxWidth().padding(36.dp), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    CircularProgressIndicator(color = Accent)
                                    Text(playerStatus, color = Color.LightGray)
                                }
                            }
                            selectedUrl != null -> MixAniVideoPlayer(selectedUrl!!)
                            playerStatus.isNotBlank() -> Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Не удалось открыть поток", color = Color(0xFFFFB74D), fontWeight = FontWeight.Bold)
                                Text(playerStatus, color = Color.LightGray)
                                Text("Плеер воспроизводит прямые HLS / M3U8-ссылки. Если сайт не раскрывает адрес потока в HTML, потребуется поддержка его отдельного API.", color = Color.Gray, fontSize = 12.sp)
                            }
                        }
                    }
                    "details" -> selectedAnime?.let { anime ->
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            item {
                                if (anime.screenshot.isNotBlank()) AsyncImage(model = anime.screenshot, contentDescription = null, modifier = Modifier.fillMaxWidth().height(190.dp))
                                Text(anime.title, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                                Text(listOf(anime.originalTitle, anime.year, anime.translation, anime.episodesCount.takeIf { it.isNotBlank() }?.let { "$it серий" }).filterNotNull().filter { it.isNotBlank() }.joinToString(" • "), color = Accent)
                                Text("Тип: ${anime.type}", color = Color.LightGray)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = {
                                        val updated = if (anime.id in favorites) favorites - anime.id else favorites + anime.id
                                        favorites = updated
                                        prefs.edit().putString("favorites", JSONArray(updated).toString()).apply()
                                    }, colors = ButtonDefaults.buttonColors(containerColor = Accent)) {
                                        Icon(if (anime.id in favorites) Icons.Default.Favorite else Icons.Default.FavoriteBorder, null)
                                        Spacer(Modifier.width(6.dp)); Text(if (anime.id in favorites) "В избранном" else "В избранное")
                                    }
                                    OutlinedButton(onClick = { openPlayer(anime.link) }) { Text("Открыть плеер") }
                                }
                                Text("Озвучка: ${anime.translation.ifBlank { "не указана" }}", fontWeight = FontWeight.SemiBold)
                                Text("Сезоны и серии", fontSize = 19.sp, fontWeight = FontWeight.Bold)
                            }
                            if (anime.seasons.isEmpty()) item {
                                Text("Список серий Kodik не вернул. Можно открыть страницу плеера целиком.", color = Color.LightGray)
                            }
                            items(anime.seasons) { season ->
                                Text("Сезон ${season.number}", color = Accent, fontWeight = FontWeight.Bold)
                                if (season.episodes.isEmpty()) {
                                    TextButton(onClick = { openPlayer(season.link.ifBlank { anime.link }) }) { Text("Открыть сезон") }
                                } else {
                                    season.episodes.forEach { episode ->
                                        Row(Modifier.fillMaxWidth().clickable { openPlayer(episode.link, episode.number.toIntOrNull() ?: 0) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) {
                                                Text("Серия ${episode.number}", fontWeight = FontWeight.SemiBold)
                                                if (episode.title != "Серия ${episode.number}") Text(episode.title, color = Color.LightGray, fontSize = 12.sp)
                                            }
                                            Text("Смотреть  ›", color = Accent)
                                        }
                                        HorizontalDivider(color = Color.DarkGray)
                                    }
                                }
                            }
                        }
                    }
                    "favorites", "history" -> {
                        val ids = if (page == "favorites") favorites else history
                        val saved = results.filter { it.id in ids }
                        if (saved.isEmpty()) Text(if (page == "favorites") "Избранное пока пусто. Найдите аниме и добавьте его сюда." else "История просмотра пока пуста.", color = Color.LightGray)
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(saved) { anime -> AnimeCard(anime) { selectedAnime = anime; page = "details" } }
                        }
                    }
                    else -> {
                        OutlinedTextField(value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Название аниме...") }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true, shape = RoundedCornerShape(16.dp))
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = { runSearch(query) }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Accent)) { Text("Найти аниме") }
                        Spacer(Modifier.height(16.dp))
                        Text(if (searched) "Результаты поиска" else "Каталог и поиск", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        if (loading) Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Accent) }
                        if (error.isNotBlank()) Text(error, color = Color(0xFFFF8A80), modifier = Modifier.padding(vertical = 8.dp))
                        if (!searched) Text("Введите название. Для поиска добавьте личный API-токен Kodik в настройках.", color = Color.LightGray)
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(results) { anime -> AnimeCard(anime) { selectedAnime = anime; page = "details" } }
                        }
                    }
                }
            }
        }

        if (showSettings) {
            var editedToken by remember { mutableStateOf(token) }
            AlertDialog(onDismissRequest = { showSettings = false }, title = { Text("Настройки Kodik") }, text = {
                Column {
                    Text("Личный API-токен сохраняется локально в зашифрованном хранилище.")
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(value = editedToken, onValueChange = { editedToken = it }, label = { Text("API-токен") }, singleLine = true)
                    Spacer(Modifier.height(14.dp))
                    TextButton(enabled = !updating, onClick = {
                        updating = true
                        updateStatus = "Проверяю обновления..."
                        scope.launch {
                            try {
                                val updater = AppUpdater()
                                val update = updater.findUpdate(context)
                                if (update == null) updateStatus = "У Вас установлена последняя версия."
                                else {
                                    updateStatus = "Найдена версия ${update.tag}. Загружаю APK..."
                                    updater.downloadAndInstall(context, update)
                                    updateStatus = "APK загружен. Подтвердите установку Android."
                                }
                            } catch (e: Exception) { updateStatus = e.message ?: "Не удалось проверить обновления." }
                            finally { updating = false }
                        }
                    }) { if (updating) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Проверить обновления") }
                    Text(updateStatus, color = Color.LightGray, fontSize = 12.sp)
                }
            }, confirmButton = { TextButton(onClick = { tokenStore.saveToken(editedToken); token = editedToken.trim(); showSettings = false }) { Text("Сохранить") } },
                dismissButton = { TextButton(onClick = { showSettings = false }) { Text("Отмена") } })
        }
    }
}

@Composable
fun AnimeCard(anime: KodikAnime, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
        if (anime.screenshot.isNotBlank()) AsyncImage(model = anime.screenshot, contentDescription = anime.title, modifier = Modifier.size(88.dp, 116.dp))
        else Box(Modifier.size(88.dp, 116.dp).background(Color(0xFF302747), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) { Text("ANI", color = Accent, fontWeight = FontWeight.Black, fontSize = 20.sp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(anime.title, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            if (anime.originalTitle.isNotBlank()) Text(anime.originalTitle, color = Color.LightGray, fontSize = 12.sp)
            Spacer(Modifier.height(5.dp))
            Text(listOf(anime.year, anime.translation, anime.episodesCount.takeIf { it.isNotBlank() }?.let { "$it серий" }).filterNotNull().filter { it.isNotBlank() }.joinToString(" • "), color = Accent, fontSize = 12.sp)
            Text(anime.type, color = Color.Gray, fontSize = 11.sp)
            Text("Подробнее  ›", color = Accent, fontSize = 12.sp)
        }
    }
}

private fun String.looksLikeHls(): Boolean {
    val clean = substringBefore("#")
    return clean.contains(".m3u8", ignoreCase = true)
}

@Composable
fun MixAniVideoPlayer(url: String) {
    val context = LocalContext.current
    var playbackError by remember(url) { mutableStateOf<String?>(null) }
    val player = remember(url) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(url))
            playWhenReady = true
            prepare()
            addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    playbackError = when (error.errorCode) {
                        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "Проблема с интернет-соединением."
                        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED -> "Формат потока не поддерживается."
                        else -> "Не удалось воспроизвести поток: " + error.errorCodeName
                    }
                }
            })
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    Column(Modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx -> PlayerView(ctx).apply {
                this.player = player
                useController = true
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
            } },
            update = { it.player = player },
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)
        )
        playbackError?.let { Text(it, color = Color(0xFFFF8A80), modifier = Modifier.padding(12.dp)) }
        Text("Видеоплеер MIX-ANI • HLS / M3U8", color = Color.LightGray, fontSize = 12.sp, modifier = Modifier.padding(12.dp))
    }
}

private fun loadSaved(prefs: android.content.SharedPreferences, key: String): List<String> = try {
    val array = JSONArray(prefs.getString(key, "[]"))
    List(array.length()) { array.getString(it) }
} catch (_: Exception) { emptyList() }

private fun saveAnimeCache(prefs: android.content.SharedPreferences, items: List<KodikAnime>) {
    val array = JSONArray()
    items.forEach { anime ->
        val seasons = JSONArray()
        anime.seasons.forEach { season ->
            val episodes = JSONArray()
            season.episodes.forEach { ep ->
                episodes.put(JSONObject().put("number", ep.number).put("title", ep.title).put("link", ep.link).put("screenshot", ep.screenshot))
            }
            seasons.put(JSONObject().put("number", season.number).put("link", season.link).put("episodes", episodes))
        }
        array.put(JSONObject().put("id", anime.id).put("title", anime.title).put("originalTitle", anime.originalTitle)
            .put("type", anime.type).put("link", anime.link).put("year", anime.year).put("translation", anime.translation)
            .put("episodesCount", anime.episodesCount).put("screenshot", anime.screenshot).put("seasons", seasons))
    }
    prefs.edit().putString("anime_cache", array.toString()).apply()
}

private fun loadAnimeCache(prefs: android.content.SharedPreferences): List<KodikAnime> = try {
    val array = JSONArray(prefs.getString("anime_cache", "[]"))
    buildList {
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            val seasonsJson = obj.optJSONArray("seasons") ?: JSONArray()
            val seasons = buildList {
                for (s in 0 until seasonsJson.length()) {
                    val so = seasonsJson.getJSONObject(s)
                    val eps = so.optJSONArray("episodes") ?: JSONArray()
                    val episodes = buildList {
                        for (e in 0 until eps.length()) {
                            val ep = eps.getJSONObject(e)
                            add(KodikEpisode(ep.optString("number"), ep.optString("title"), ep.optString("link"), ep.optString("screenshot")))
                        }
                    }
                    add(KodikSeason(so.optString("number"), so.optString("link"), episodes))
                }
            }
            add(KodikAnime(obj.optString("id"), obj.optString("title"), obj.optString("originalTitle"), obj.optString("type"),
                obj.optString("link"), obj.optString("year"), obj.optString("translation"), obj.optString("episodesCount"),
                obj.optString("screenshot"), seasons))
        }
    }
} catch (_: Exception) { emptyList() }
