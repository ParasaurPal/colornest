package com.colornest.app.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

object ColorNestUpdater {
    private const val RELEASE_API =
        "https://api.github.com/repos/ParasaurPal/colornest/releases/latest"
    private const val APK_MIME = "application/vnd.android.package-archive"

    private val client = OkHttpClient.Builder()
        .callTimeout(3, TimeUnit.MINUTES)
        .build()

    suspend fun checkAndInstall(context: Context): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(RELEASE_API)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .build()

        val releaseJson = client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("GitHub returned HTTP ${response.code}")
            }
            JSONObject(response.body?.string() ?: error("GitHub returned an empty response"))
        }

        if (releaseJson.optBoolean("draft", false) || releaseJson.optBoolean("prerelease", false)) {
            return@withContext "No stable update is available."
        }

        val tag = releaseJson.optString("tag_name")
        val versionName = tag.removePrefix("v")
        val versionCode = Regex("""versionCode=(\d+)""")
            .find(releaseJson.optString("body"))
            ?.groupValues?.get(1)?.toLongOrNull()
            ?: return@withContext "The latest release is missing version information."

        val packageInfo = if (Build.VERSION.SDK_INT >= 33) {
            context.packageManager.getPackageInfo(
                context.packageName,
                android.content.pm.PackageManager.PackageInfoFlags.of(0)
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
        val installedVersion = if (Build.VERSION.SDK_INT >= 28) {
            packageInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            packageInfo.versionCode.toLong()
        }

        if (versionCode <= installedVersion) {
            return@withContext "ColorNest is up to date (version ${packageInfo.versionName})."
        }

        val assets = releaseJson.getJSONArray("assets")
        var apkUrl: String? = null
        var apkName: String? = null
        for (index in 0 until assets.length()) {
            val asset = assets.getJSONObject(index)
            val name = asset.optString("name")
            if (name.startsWith("ColorNest-") && name.endsWith(".apk")) {
                apkName = name
                apkUrl = asset.optString("browser_download_url")
                break
            }
        }
        val downloadUrl = apkUrl ?: return@withContext "The new release has no APK attached."
        val fileName = apkName ?: "ColorNest-$versionName.apk"

        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            withContext(Dispatchers.Main) {
                val settingsIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(settingsIntent)
            }
            return@withContext "Allow ColorNest to install updates, then tap Check for Updates again."
        }

        val updateDirectory = File(context.cacheDir, "updates").apply { mkdirs() }
        val apkFile = File(updateDirectory, fileName)
        val downloadRequest = Request.Builder().url(downloadUrl).build()
        client.newCall(downloadRequest).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("APK download failed (HTTP ${response.code})")
            }
            val body = response.body ?: error("GitHub returned an empty APK")
            body.byteStream().use { input ->
                apkFile.outputStream().use { output -> input.copyTo(output) }
            }
        }
        if (!apkFile.isFile || apkFile.length() < 1024) {
            apkFile.delete()
            throw IllegalStateException("Downloaded APK is incomplete.")
        }

        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, APK_MIME)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        withContext(Dispatchers.Main) {
            context.startActivity(installIntent)
        }
        "ColorNest ${versionName} downloaded. Confirm installation in Android."
    }
}
