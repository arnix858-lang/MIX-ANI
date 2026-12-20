package com.arnix.animix

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class KodikEpisode(val number: String, val title: String, val link: String, val screenshot: String)
data class KodikSeason(val number: String, val link: String, val episodes: List<KodikEpisode>)
data class KodikAnime(
    val id: String,
    val title: String,
    val originalTitle: String,
    val type: String,
    val link: String,
    val year: String,
    val translation: String,
    val episodesCount: String,
    val screenshot: String,
    val seasons: List<KodikSeason> = emptyList()
)

class KodikApi {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    suspend fun searchAutomatically(title: String, savedToken: String = ""): Pair<String, List<KodikAnime>> {
        if (savedToken.isNotBlank()) {
            try { return savedToken to search(savedToken, title) } catch (_: Exception) { }
        }
        val candidates = KodikTokenProvider().loadCandidates()
        if (candidates.isEmpty()) throw IllegalStateException("В публичном списке не найдено токенов Kodik.")
        var lastError: Exception? = null
        for (candidate in candidates) {
            try { return candidate to search(candidate, title) }
            catch (e: Exception) {
                val message = e.message.orEmpty()
                if (message.contains("DNS", true) || message.contains("resolve host", true) ||
                    message.contains("Unable to resolve", true) || e is java.net.UnknownHostException) throw e
                lastError = e
            }
        }
        throw IllegalStateException(lastError?.message ?: "Не найден рабочий токен Kodik.")
    }

    suspend fun search(token: String, title: String): List<KodikAnime> =
        withContext(Dispatchers.IO) {
            require(token.isNotBlank()) { "Введите токен Kodik в настройках." }
            require(title.isNotBlank()) { "Введите название аниме." }
            val body = FormBody.Builder()
                .add("token", token.trim())
                .add("title", title.trim())
                .add("limit", "30")
                .add("with_episodes_data", "true")
                .add("with_material_data", "true")
                .build()
            val request = Request.Builder().url("https://kodik-api.com/search").post(body)
                .header("Accept", "application/json").build()
            val call = try { client.newCall(request).execute() } catch (e: java.net.UnknownHostException) {
                throw IllegalStateException("Не удаётся найти сервер kodik-api.com. Это ошибка DNS/сети, а не токена.")
            }
            call.use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) throw IllegalStateException("Kodik вернул HTTP ${response.code}. Проверьте токен.")
                val json = JSONObject(raw)
                if (json.has("error")) throw IllegalStateException(json.optString("error", "Ошибка Kodik API"))
                val array = json.optJSONArray("results") ?: throw IllegalStateException("Неожиданный ответ Kodik.")
                buildList {
                    for (i in 0 until array.length()) {
                        val item = array.optJSONObject(i) ?: continue
                        val material = item.optJSONObject("material_data")
                        val translation = item.optJSONObject("translation")
                        val shots = item.optJSONArray("screenshots")
                        val seasonsJson = item.optJSONObject("seasons")
                        val seasons = mutableListOf<KodikSeason>()
                        if (seasonsJson != null) {
                            val keys = seasonsJson.keys()
                            while (keys.hasNext()) {
                                val seasonNo = keys.next()
                                val seasonObj = seasonsJson.optJSONObject(seasonNo) ?: continue
                                val episodesObj = seasonObj.optJSONObject("episodes")
                                val episodes = mutableListOf<KodikEpisode>()
                                if (episodesObj != null) {
                                    val episodeKeys = episodesObj.keys()
                                    while (episodeKeys.hasNext()) {
                                        val episodeNo = episodeKeys.next()
                                        val ep = episodesObj.optJSONObject(episodeNo)
                                        if (ep != null) episodes += KodikEpisode(
                                            episodeNo, ep.optString("title").ifBlank { "Серия $episodeNo" },
                                            ep.optString("link"), ep.optJSONArray("screenshots")?.optString(0).orEmpty()
                                        ) else {
                                            val link = episodesObj.optString(episodeNo)
                                            if (link.isNotBlank()) episodes += KodikEpisode(episodeNo, "Серия $episodeNo", link, "")
                                        }
                                    }
                                }
                                seasons += KodikSeason(seasonNo, seasonObj.optString("link"), episodes.sortedBy { it.number.toIntOrNull() ?: 0 })
                            }
                        }
                        add(KodikAnime(
                            id = item.optString("id"), title = item.optString("title", "Без названия"),
                            originalTitle = item.optString("title_orig"), type = item.optString("type"),
                            link = item.optString("link"), year = item.optString("year").ifBlank { material?.optString("year").orEmpty() },
                            translation = translation?.optString("title").orEmpty(),
                            episodesCount = item.optString("episodes_count"), screenshot = shots?.optString(0).orEmpty(),
                            seasons = seasons.sortedBy { it.number.toIntOrNull() ?: 0 }
                        ))
                    }
                }
            }
        }
}
