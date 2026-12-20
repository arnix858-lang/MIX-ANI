package com.arnix.animix

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class KodikAnime(
    val id: String,
    val title: String,
    val originalTitle: String,
    val type: String,
    val link: String,
    val year: String,
    val translation: String,
    val episodesCount: String,
    val screenshot: String
)

class KodikApi {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun search(token: String, title: String): List<KodikAnime> =
        withContext(Dispatchers.IO) {
            require(token.isNotBlank()) { "Введите токен Kodik в настройках." }
            require(title.isNotBlank()) { "Введите название аниме." }

            val body = FormBody.Builder()
                .add("token", token.trim())
                .add("title", title.trim())
                .add("limit", "30")
                .add("with_episodes", "true")
                .add("with_material_data", "true")
                .build()

            val request = Request.Builder()
                .url("https://kodik-api.com/search")
                .post(body)
                .header("Accept", "application/json")
                .build()

            client.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IllegalStateException("Kodik вернул HTTP ${response.code}. Проверьте токен и попробуйте позже.")
                }

                val json = JSONObject(raw)
                if (json.has("error")) {
                    throw IllegalStateException(json.optString("error", "Ошибка Kodik API"))
                }

                val array = json.optJSONArray("results")
                    ?: throw IllegalStateException("Kodik вернул неожиданный ответ.")
                buildList {
                    for (i in 0 until array.length()) {
                        val item = array.optJSONObject(i) ?: continue
                        val translation = item.optJSONObject("translation")
                        val screenshots = item.optJSONArray("screenshots")
                        val material = item.optJSONObject("material_data")
                        add(
                            KodikAnime(
                                id = item.optString("id"),
                                title = item.optString("title", "Без названия"),
                                originalTitle = item.optString("title_orig"),
                                type = item.optString("type"),
                                link = item.optString("link"),
                                year = item.optString("year").ifBlank {
                                    material?.optString("year").orEmpty()
                                },
                                translation = translation?.optString("title").orEmpty(),
                                episodesCount = item.optString("episodes_count"),
                                screenshot = screenshots?.optString(0).orEmpty()
                            )
                        )
                    }
                }
            }
        }
}
