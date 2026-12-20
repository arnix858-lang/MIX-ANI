package com.arnix.animix

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import android.util.Base64
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

class KodikTokenProvider {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .build()

    suspend fun loadCandidates(): List<String> = withContext(Dispatchers.IO) {
        val url = "https://raw.githubusercontent.com/YaNesyTortiK/AnimeParsers/main/kdk_tokns/tokens.json"
        val request = Request.Builder().url(url).header("Accept", "application/json").build()
        val raw = try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IllegalStateException("Не удалось получить список токенов (HTTP ${response.code}).")
                response.body?.string().orEmpty()
            }
        } catch (e: UnknownHostException) {
            throw IllegalStateException("Не удалось подключиться к GitHub для получения списка токенов. Проверьте интернет и DNS.")
        }
        val json = JSONObject(raw)
        val result = mutableListOf<String>()
        listOf("stable", "unstable").forEach { group ->
            val array = json.optJSONArray(group) ?: return@forEach
            for (i in 0 until array.length()) {
                val encrypted = array.optJSONObject(i)?.optString("tokn").orEmpty()
                if (encrypted.isNotBlank()) {
                    try { result += decrypt(encrypted) } catch (_: Exception) { }
                }
            }
        }
        result.distinct()
    }

    private fun decrypt(value: String): String {
        require(value.length % 2 == 0)
        val half = value.length / 2
        val first = value.substring(0, half).reversed()
        val second = value.substring(half).reversed()
        val p1 = String(Base64.decode(first, Base64.DEFAULT), Charsets.UTF_8)
        val p2 = String(Base64.decode(second, Base64.DEFAULT), Charsets.UTF_8)
        return p2 + p1
    }
}
