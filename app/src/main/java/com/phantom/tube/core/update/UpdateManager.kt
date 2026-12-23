package com.phantom.tube.core.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.phantom.tube.core.config.PhantomConfig
import com.phantom.tube.core.network.HttpRequest
import com.phantom.tube.core.network.PhantomHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URI

data class AppUpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val downloadUrl: String,
    val changelog: String,
    val minVersionCode: Int = 0,
    val isForceUpdate: Boolean = false
)

sealed class UpdateCheckResult {
    data class UpdateAvailable(val info: AppUpdateInfo) : UpdateCheckResult()
    object UpToDate : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

class UpdateManager(
    private val context: Context,
    private val httpClient: PhantomHttpClient
) {

    fun getCurrentVersionName(): String {
        return try {
            val pInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            pInfo.versionName ?: "2.0.0"
        } catch (e: Exception) {
            "2.0.0"
        }
    }

    fun getCurrentVersionCode(): Long {
        return try {
            val pInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pInfo.versionCode.toLong()
            }
        } catch (e: Exception) {
            2L
        }
    }

    suspend fun checkForUpdate(): UpdateCheckResult = withContext(Dispatchers.IO) {
        try {
            val updateUrl = PhantomConfig.getUpdateEndpoint()
            val request = HttpRequest.Builder()
                .url(updateUrl)
                .header("User-Agent", "Phantom-Updater/${getCurrentVersionName()}")
                .build()

            val body = httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext UpdateCheckResult.Error("HTTP ${response.code}")
                }
                response.body?.string() ?: return@withContext UpdateCheckResult.Error("Empty response")
            }
            val json = JSONObject(body)

            val serverVersionCode = json.optInt("versionCode", 0)
            val serverVersionName = json.optString("versionName", "")
            val downloadUrl = json.optString("downloadUrl", "").trim()
            val changelog = json.optString("changelog", "")
            val minVersionCode = json.optInt("minVersionCode", 0)
            val forceUpdate = json.optBoolean("forceUpdate", false)

            val currentCode = getCurrentVersionCode().toInt()

            // Apply remote version lock policy
            PhantomConfig.applyVersionPolicy(currentCode, minVersionCode, forceUpdate)

            val isForce = forceUpdate || (minVersionCode > 0 && currentCode < minVersionCode)
            val isUpdateAvailable = (serverVersionCode > currentCode) || isForce

            if (isUpdateAvailable && downloadUrl.isNotBlank()) {
                if (!isSafeReleaseUrl(downloadUrl)) {
                    return@withContext UpdateCheckResult.Error("Invalid release URL")
                }
                UpdateCheckResult.UpdateAvailable(
                    AppUpdateInfo(
                        versionCode = serverVersionCode,
                        versionName = serverVersionName,
                        downloadUrl = downloadUrl,
                        changelog = changelog,
                        minVersionCode = minVersionCode,
                        isForceUpdate = isForce
                    )
                )
            } else {
                UpdateCheckResult.UpToDate
            }
        } catch (e: Exception) {
            UpdateCheckResult.Error(e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName)
        }
    }

    fun openReleasePage(url: String): Boolean {
        val trimmed = url.trim()
        if (!isSafeReleaseUrl(trimmed)) return false
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(trimmed)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        internal fun isSafeReleaseUrl(url: String): Boolean {
            val trimmed = url.trim()
            if (trimmed.isBlank()) return false
            return try {
                val uri = URI(trimmed)
                uri.scheme.equals("https", ignoreCase = true) &&
                    !uri.host.isNullOrBlank() &&
                    uri.userInfo == null
            } catch (_: Exception) {
                false
            }
        }
    }
}
