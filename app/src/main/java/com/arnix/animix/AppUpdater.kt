package com.arnix.animix

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

class AppUpdater {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    data class UpdateInfo(val tag: String, val downloadUrl: String, val versionCode: Int)

    suspend fun findUpdate(context: Context): UpdateInfo? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://api.github.com/repos/arnix858-lang/MIX-ANI/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .build()
        val json = client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("GitHub вернул HTTP ${response.code}")
            JSONObject(response.body?.string().orEmpty())
        }
        val tag = json.optString("tag_name")
        val assets = json.optJSONArray("assets") ?: return@withContext null
        var apkUrl = ""
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            if (asset.optString("name").endsWith(".apk", true)) {
                apkUrl = asset.optString("browser_download_url")
                break
            }
        }
        val code = tag.substringAfterLast(".").toIntOrNull()
            ?: tag.substringAfterLast("-").toIntOrNull() ?: 0
        val current = context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode.toInt()
        if (apkUrl.isBlank() || code <= current) null else UpdateInfo(tag, apkUrl, code)
    }

    suspend fun downloadAndInstall(context: Context, update: UpdateInfo) = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(update.downloadUrl).build()
        val file = File(context.cacheDir, "mix-ani-update.apk")
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("Не удалось скачать обновление: HTTP ${response.code}")
            val body = response.body ?: throw IllegalStateException("GitHub не вернул APK.")
            body.byteStream().use { input -> file.outputStream().use { output -> input.copyTo(output) } }
        }
        if (file.length() < 100_000) throw IllegalStateException("Скачанный APK слишком маленький или повреждён.")
        withContext(Dispatchers.Main) {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
        }
    }
}
