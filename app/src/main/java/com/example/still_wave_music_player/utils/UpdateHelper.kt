package com.example.still_wave_music_player.utils

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.FileProvider
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

object UpdateHelper {
    private const val GITHUB_API_URL = "https://api.github.com/repos/Andikafirdaus/Still-Wave/releases/latest"
    private val client = OkHttpClient()

    private const val PREFS_NAME = "update_prefs"
    private const val KEY_TARGET_VERSION = "target_version"
    private const val KEY_RELEASE_NOTES = "release_notes"

    data class UpdateInfo(
        val version: String,
        val downloadUrl: String,
        val releaseNotes: String
    )

    fun checkForUpdate(onResult: (UpdateInfo?) -> Unit) {
        Thread {
            try {
                val request = Request.Builder().url(GITHUB_API_URL).build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        Handler(Looper.getMainLooper()).post { onResult(null) }
                        return@Thread
                    }
                    val json = JSONObject(response.body?.string() ?: "")
                    val tagName = json.getString("tag_name").replace("v", "")
                    val notes = json.optString("body", "")
                    val assets = json.getJSONArray("assets")

                    var downloadUrl = ""
                    for (i in 0 until assets.length()) {
                        val asset = assets.getJSONObject(i)
                        if (asset.getString("name").endsWith(".apk")) {
                            downloadUrl = asset.getString("browser_download_url")
                            break
                        }
                    }

                    val info = if (downloadUrl.isNotEmpty()) UpdateInfo(tagName, downloadUrl, notes) else null
                    Handler(Looper.getMainLooper()).post { onResult(info) }
                }
            } catch (e: Exception) {
                Handler(Looper.getMainLooper()).post { onResult(null) }
            }
        }.start()
    }

    fun downloadApk(context: Context, url: String, onProgress: (Float) -> Unit, onComplete: (File?) -> Unit) {
        Thread {
            try {
                val request = Request.Builder().url(url).build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        Handler(Looper.getMainLooper()).post { onComplete(null) }
                        return@Thread
                    }

                    val body = response.body ?: run {
                        Handler(Looper.getMainLooper()).post { onComplete(null) }
                        return@Thread
                    }

                    val contentLength = body.contentLength()
                    val file = File(context.cacheDir, "update.apk")
                    val input = body.byteStream()
                    val output = FileOutputStream(file)
                    val buffer = ByteArray(8192)
                    var bytesRead: Int
                    var totalRead = 0L

                    while (input.read(buffer).also { bytesRead = it } != -1) {
                        totalRead += bytesRead
                        output.write(buffer, 0, bytesRead)
                        if (contentLength > 0) {
                            Handler(Looper.getMainLooper()).post { onProgress(totalRead.toFloat() / contentLength) }
                        }
                    }
                    output.flush()
                    output.close()
                    input.close()
                    Handler(Looper.getMainLooper()).post { onComplete(file) }
                }
            } catch (e: Exception) {
                Handler(Looper.getMainLooper()).post { onComplete(null) }
            }
        }.start()
    }

    fun installApk(context: Context, file: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (!context.packageManager.canRequestPackageInstalls()) {
                val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                android.widget.Toast.makeText(context, "Izinkan pemasangan aplikasi, lalu klik Update lagi.", android.widget.Toast.LENGTH_LONG).show()
                return
            }
        }

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun savePendingUpdate(context: Context, version: String, releaseNotes: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().apply {
            putString(KEY_TARGET_VERSION, version)
            putString(KEY_RELEASE_NOTES, releaseNotes)
            apply()
        }
    }

    fun checkUpdateSuccess(context: Context): Pair<String, String>? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val targetVersion = prefs.getString(KEY_TARGET_VERSION, null) ?: return null
        val releaseNotes = prefs.getString(KEY_RELEASE_NOTES, "") ?: ""

        val currentVersion = try {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
        } catch (_: Exception) {
            ""
        }

        return if (currentVersion == targetVersion) {
            Pair(targetVersion, releaseNotes)
        } else {
            null
        }
    }

    fun clearPendingUpdate(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().apply()
    }
}
