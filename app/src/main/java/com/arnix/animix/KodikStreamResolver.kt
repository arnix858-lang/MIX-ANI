package com.arnix.animix

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.jsoup.Jsoup
import android.util.Base64
import java.util.concurrent.TimeUnit

/** Kotlin adaptation of the Kodik flow used by YaNesyTortiK/AnimeParsers. */
class KodikStreamResolver {
    private val client = OkHttpClient.Builder()
        .followRedirects(true)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun resolve(pageUrl: String, episodeNumber: Int = 0, quality: Int = 720): String =
        withContext(Dispatchers.IO) {
            require(quality in listOf(360, 480, 720)) { "Поддерживаемое качество: 360p, 480p или 720p." }
            val sourceUrl = normalize(pageUrl)
            val sourceHtml = getText(sourceUrl, "https://kodik.info/")
            var playerUrl = findPlayerUrl(sourceHtml, sourceUrl)
            var playerHtml = getText(playerUrl, sourceUrl)
            val playerDoc = Jsoup.parse(playerHtml, playerUrl)

            val options = playerDoc.select(".serial-translations-box option, .movie-translations-box option")
            if (options.isNotEmpty()) {
                val option = options.first()
                val mediaId = option.attr("data-media-id")
                val mediaHash = option.attr("data-media-hash")
                if (mediaId.isNotBlank() && mediaHash.isNotBlank()) {
                    val serial = playerUrl.contains("/serial/", true) ||
                        playerDoc.select(".serial-series-box").isNotEmpty()
                    val kind = if (serial) "serial" else "video"
                    val ep = if (serial) episodeNumber.coerceAtLeast(1) else 0
                    val translatedUrl = "https://kodikplayer.com/$kind/$mediaId/$mediaHash/720p" +
                        "?min_age=16&first_url=false&season=1&episode=$ep"
                    playerHtml = getText(translatedUrl, playerUrl)
                    playerUrl = translatedUrl
                }
            }
            resolveFromPlayerHtml(playerHtml, playerUrl, quality)
        }

    private fun resolveFromPlayerHtml(html: String, pageUrl: String, quality: Int): String {
        val doc = Jsoup.parse(html, pageUrl)
        val scripts = doc.select("script")
        val scriptUrl = scripts.getOrNull(1)?.attr("src").orEmpty()
        if (scriptUrl.isBlank()) throw IllegalStateException("Kodik: не найден скрипт плеера.")
        val scriptAbsolute = if (scriptUrl.startsWith("http")) scriptUrl else
            "https://kodikplayer.com" + if (scriptUrl.startsWith("/")) scriptUrl else "/$scriptUrl"

        val paramsStart = html.indexOf("urlParams")
        if (paramsStart < 0) throw IllegalStateException("Kodik: не найдены подписанные параметры urlParams.")
        val jsonStart = html.indexOf('{', paramsStart)
        val jsonEnd = html.indexOf("};", jsonStart)
        if (jsonStart < 0 || jsonEnd < 0) throw IllegalStateException("Kodik: параметры плеера имеют неизвестный формат.")
        val urlParams = JSONObject(html.substring(jsonStart, jsonEnd + 1))

        val hashScript = scripts.getOrNull(4)?.data().orEmpty().ifBlank {
            scripts.getOrNull(4)?.html().orEmpty()
        }
        val type = extractJsValue(hashScript, "type")
        val hash = extractJsValue(hashScript, "hash")
        val id = extractJsValue(hashScript, "id")
        if (type.isBlank() || hash.isBlank() || id.isBlank()) {
            throw IllegalStateException("Kodik: не удалось прочитать идентификаторы видеопотока.")
        }

        val postPath = extractPostPath(getText(scriptAbsolute, pageUrl))
        val form = FormBody.Builder()
            .add("hash", hash).add("id", id).add("type", type)
            .add("d", urlParams.optString("d"))
            .add("d_sign", urlParams.optString("d_sign"))
            .add("pd", urlParams.optString("pd"))
            .add("pd_sign", urlParams.optString("pd_sign"))
            .add("ref", "").add("ref_sign", urlParams.optString("ref_sign"))
            .add("bad_user", "true").add("cdn_is_working", "true").build()
        val request = Request.Builder().url("https://kodikplayer.com$postPath")
            .header("Referer", pageUrl).header("Origin", "https://kodikplayer.com")
            .post(form).build()
        val responseText = client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IllegalStateException("Kodik player HTTP ${response.code}.")
            body
        }
        val data = JSONObject(responseText)
        if (data.has("error")) throw IllegalStateException("Kodik: " + data.optString("error"))
        val links = data.optJSONObject("links") ?: throw IllegalStateException("Kodik не вернул варианты качества.")
        val qualities = links.keys().asSequence().mapNotNull { it.toIntOrNull() }.sorted().toList()
        if (qualities.isEmpty()) throw IllegalStateException("Kodik не вернул доступное качество.")
        val selected = qualities.filter { it <= quality }.lastOrNull() ?: qualities.first()
        val firstLink = links.optJSONArray(selected.toString())?.optJSONObject(0)?.optString("src").orEmpty()
        if (firstLink.isBlank()) throw IllegalStateException("Kodik не вернул адрес HLS.")
        val decoded = if (firstLink.contains("mp4:hls:manifest")) firstLink else decodeKodikUrl(firstLink)
        val base = decoded.removePrefix("https:").removePrefix("http:").substringBeforeLast("/") + "/"
        return "https:$base${selected}.mp4:hls:manifest.m3u8"
    }

    private fun findPlayerUrl(html: String, originalUrl: String): String {
        val current = normalize(originalUrl)
        if (current.contains("kodikplayer.com/")) return current
        val iframe = Jsoup.parse(html, current).selectFirst("iframe[src]")?.absUrl("src").orEmpty()
        if (iframe.contains("kodikplayer.com/")) return iframe
        if (current.contains("/video/") || current.contains("/serial/")) return current
        throw IllegalStateException("Не удалось получить страницу плеера Kodik из embed-ссылки.")
    }

    private fun extractJsValue(script: String, key: String): String =
        Regex("""\.${key}\s*=\s*['"]([^'"]+)['"]""").find(script)?.groupValues?.getOrNull(1).orEmpty()

    private fun extractPostPath(script: String): String {
        val marker = script.indexOf("$.ajax")
        val end = script.indexOf("cache:!1", marker.coerceAtLeast(0))
        if (marker < 0 || end < 0) throw IllegalStateException("Kodik: не найден адрес запроса видеопотока в JS.")
        // Keep the same extraction offsets as the reference AnimeParsers implementation:
        // the endpoint is the base64 value immediately after $.ajax.
        val encodedStart = marker + 30
        val encodedEnd = end - 3
        if (encodedStart < 0 || encodedEnd <= encodedStart || encodedEnd > script.length) {
            throw IllegalStateException("Kodik: некорректный фрагмент адреса API в JS.")
        }
        val encoded = script.substring(encodedStart, encodedEnd).trim().trim('"', '\\'', ' ')
        return try {
            String(Base64.decode(encoded, Base64.DEFAULT), Charsets.UTF_8)
        } catch (_: Exception) {
            throw IllegalStateException("Kodik: адрес API имеет неизвестную кодировку.")
        }
    }

    private fun decodeKodikUrl(value: String): String {
        for (rot in 0..25) {
            val shifted = value.map { ch ->
                val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
                val index = alphabet.indexOf(ch.uppercaseChar())
                if (index < 0) ch else {
                    val decoded = alphabet[(index + rot) % 26]
                    if (ch.isLowerCase()) decoded.lowercaseChar() else decoded
                }
            }.joinToString("")
            val padded = shifted + "=".repeat((4 - shifted.length % 4) % 4)
            try {
                val decoded = String(Base64.getDecoder().decode(padded))
                if (decoded.contains("mp4:hls:manifest")) return decoded
            } catch (_: Exception) { }
        }
        throw IllegalStateException("Kodik: не удалось расшифровать адрес HLS.")
    }

    private fun getText(url: String, referer: String): String {
        val request = Request.Builder().url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36")
            .header("Accept", "text/html,application/json,*/*")
            .header("Referer", referer).build()
        return client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IllegalStateException("Kodik вернул HTTP ${response.code}.")
            body
        }
    }

    private fun normalize(value: String): String {
        val trimmed = value.trim()
        return when {
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            else -> throw IllegalArgumentException("Некорректная ссылка Kodik.")
        }
    }
}
