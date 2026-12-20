package com.arnix.animix

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Resolves only stream URLs explicitly exposed by the provider page.
 * It does not execute page JavaScript or bypass DRM/access controls.
 */
class KodikStreamResolver {
    private val client = OkHttpClient.Builder()
        .followRedirects(true)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    suspend fun resolve(pageUrl: String): String = withContext(Dispatchers.IO) {
        val normalized = normalize(pageUrl)
        if (normalized.contains(".m3u8", ignoreCase = true)) return@withContext normalized

        val request = Request.Builder()
            .url(normalized)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36")
            .header("Accept", "text/html,application/xhtml+xml,application/json,*/*")
            .header("Referer", "https://kodik.info/")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Сайт источника вернул HTTP ${response.code}.")
            }
            val body = response.body?.string().orEmpty()
            val contentType = response.header("Content-Type").orEmpty()
            if (contentType.contains("mpegurl", true) || body.trimStart().startsWith("#EXTM3U")) {
                return@withContext response.request.url.toString()
            }

            val decoded = body
                .replace("\\\\/", "/")
                .replace("\\u0026", "&", ignoreCase = true)
                .replace("&amp;", "&")
                .replace("\\/", "/")

            val patterns = listOf(
                Regex("""(?i)https?:\\?/\\?/[^"'\\s<>]+?\\.m3u8(?:\\?[^"'\\s<>]*)?"""),
                Regex("""(?i)(?:src|file|hls|url)\\s*["']?\\s*[:=]\\s*["']([^"']+?\\.m3u8(?:\\?[^"']*)?)["']"""),
                Regex("""(?i)["']([^"'\\s<>]+?\\.m3u8(?:\\?[^"'\\s<>]*)?)["']""")
            )

            val candidate = patterns.asSequence()
                .flatMap { it.findAll(decoded).asSequence() }
                .map { it.groupValues.last() }
                .mapNotNull { raw ->
                    try {
                        val value = raw.trim().trim('"', '\'').replace("\\\\/", "/")
                        response.request.url.resolve(value)?.toString()
                    } catch (_: Exception) { null }
                }
                .firstOrNull { it.startsWith("http") && it.contains(".m3u8", true) }

            candidate ?: throw IllegalStateException(
                "На странице не найден открытый M3U8-адрес. Возможно, источник загружает видео через JavaScript или требует отдельной авторизации."
            )
        }
    }

    private fun normalize(value: String): String {
        val trimmed = value.trim()
        return when {
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            else -> throw IllegalArgumentException("Некорректная ссылка источника.")
        }
    }
}
