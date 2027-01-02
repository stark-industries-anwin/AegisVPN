package com.aegisvpn.app.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.aegisvpn.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class ReleaseInfo(
    val version: String,
    val tagName: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val apkDownloadUrl: String,
    val apkFileName: String,
    val apkSizeBytes: Long,
    val expectedSha256: String? = null
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val currentVersion: String) : UpdateState
    data class Available(val release: ReleaseInfo) : UpdateState
    data class Downloading(
        val release: ReleaseInfo,
        val bytesDownloaded: Long,
        val totalBytes: Long
    ) : UpdateState {
        val progress: Float
            get() = if (totalBytes > 0L) {
                (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
    }
    data class ReadyToInstall(val release: ReleaseInfo, val apkFile: File) : UpdateState
    data class Error(val message: String) : UpdateState
}

/**
 * Checks GitHub Releases for newer ANWIN VPN builds, downloads the APK into
 * app cache storage (no storage permission needed), verifies SHA-256 when provided,
 * and launches the system package installer via FileProvider.
 */
class AppUpdater(private val context: Context) {

    companion object {
        const val GITHUB_OWNER = "stark-industries-anwin"
        const val GITHUB_REPO = "ANWIN-VPN"
        private const val LATEST_RELEASE_API =
            "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
        private const val UPDATES_DIR = "updates"

        /**
         * Returns true if [remoteVersion] is strictly newer than [currentVersion].
         * Supports optional leading 'v'/'V' and pre-release/build suffixes (e.g. "v1.2.0").
         */
        fun isNewerVersion(remoteVersion: String, currentVersion: String): Boolean {
            val remote = parseVersionParts(remoteVersion)
            val current = parseVersionParts(currentVersion)
            val maxLen = maxOf(remote.size, current.size)
            for (i in 0 until maxLen) {
                val r = remote.getOrElse(i) { 0 }
                val c = current.getOrElse(i) { 0 }
                if (r != c) return r > c
            }
            return false
        }

        private fun parseVersionParts(version: String): List<Int> {
            val cleaned = version.trim()
                .removePrefix("v")
                .removePrefix("V")
                .substringBefore("-")
                .substringBefore("+")
            return cleaned.split(".")
                .map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
                .ifEmpty { listOf(0) }
        }

        /**
         * Parses a GitHub Releases API JSON response into [ReleaseInfo] if an APK asset is present.
         */
        fun parseLatestReleaseJson(jsonText: String): ReleaseInfo? {
            val root = JSONObject(jsonText)
            val tagName = root.optString("tag_name").trim()
            if (tagName.isBlank()) return null

            val assets = root.optJSONArray("assets") ?: return null
            var apkAsset: JSONObject? = null
            for (i in 0 until assets.length()) {
                val asset = assets.getJSONObject(i)
                val name = asset.optString("name")
                if (name.endsWith(".apk", ignoreCase = true)) {
                    apkAsset = asset
                    break
                }
            }
            if (apkAsset == null) return null

            val downloadUrl = apkAsset.optString("browser_download_url").trim()
            if (downloadUrl.isBlank()) return null

            val rawDigest = apkAsset.optString("digest").trim()
            val sha256 = if (rawDigest.startsWith("sha256:", ignoreCase = true)) {
                rawDigest.substringAfter(":").lowercase()
            } else {
                null
            }

            return ReleaseInfo(
                version = tagName.removePrefix("v").removePrefix("V"),
                tagName = tagName,
                releaseNotes = root.optString("body").trim().ifBlank { "Bug fixes and improvements." },
                htmlUrl = root.optString("html_url").trim(),
                apkDownloadUrl = downloadUrl,
                apkFileName = apkAsset.optString("name", "ANWIN-VPN-$tagName.apk"),
                apkSizeBytes = apkAsset.optLong("size", 0L),
                expectedSha256 = sha256
            )
        }
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    suspend fun checkForUpdates(
        silentIfUpToDate: Boolean = false,
        currentVersion: String = BuildConfig.VERSION_NAME
    ): ReleaseInfo? = withContext(Dispatchers.IO) {
        if (!silentIfUpToDate) {
            _state.value = UpdateState.Checking
        }

        try {
            val request = Request.Builder()
                .url(LATEST_RELEASE_API)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "ANWIN-VPN/$currentVersion")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    if (!silentIfUpToDate) {
                        _state.value = if (response.code == 404) {
                            UpdateState.UpToDate(currentVersion)
                        } else {
                            UpdateState.Error("Update check failed (HTTP ${response.code})")
                        }
                    }
                    return@withContext null
                }

                val body = response.body?.string().orEmpty()
                val release = parseLatestReleaseJson(body)
                if (release == null) {
                    if (!silentIfUpToDate) {
                        _state.value = UpdateState.UpToDate(currentVersion)
                    }
                    return@withContext null
                }

                if (isNewerVersion(release.tagName, currentVersion)) {
                    _state.value = UpdateState.Available(release)
                    return@withContext release
                } else {
                    if (!silentIfUpToDate) {
                        _state.value = UpdateState.UpToDate(currentVersion)
                    }
                    return@withContext null
                }
            }
        } catch (e: Exception) {
            if (!silentIfUpToDate) {
                _state.value = UpdateState.Error(e.message ?: "Unable to check for updates")
            }
            null
        }
    }

    suspend fun downloadUpdate(release: ReleaseInfo): File? = withContext(Dispatchers.IO) {
        _state.value = UpdateState.Downloading(release, 0L, release.apkSizeBytes)
        try {
            val dir = File(context.cacheDir, UPDATES_DIR).apply {
                mkdirs()
                // Clean up older downloaded APKs
                listFiles()?.forEach { it.delete() }
            }
            val safeName = release.apkFileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val targetFile = File(dir, safeName)

            val request = Request.Builder()
                .url(release.apkDownloadUrl)
                .header("User-Agent", "ANWIN-VPN/${BuildConfig.VERSION_NAME}")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    _state.value = UpdateState.Error("Download failed (HTTP ${response.code})")
                    return@withContext null
                }
                val body = response.body ?: run {
                    _state.value = UpdateState.Error("Empty download response")
                    return@withContext null
                }
                val total = if (body.contentLength() > 0L) body.contentLength() else release.apkSizeBytes
                val digest = MessageDigest.getInstance("SHA-256")
                var bytesReadTotal = 0L
                var lastEmitTime = 0L

                body.byteStream().use { input ->
                    FileOutputStream(targetFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            bytesReadTotal += read

                            val now = System.currentTimeMillis()
                            if (now - lastEmitTime >= 120L || bytesReadTotal == total) {
                                lastEmitTime = now
                                _state.value = UpdateState.Downloading(release, bytesReadTotal, total)
                            }
                        }
                    }
                }

                // Verify SHA-256 digest when provided by GitHub API
                if (!release.expectedSha256.isNullOrBlank()) {
                    val actualSha256 = digest.digest().joinToString("") { "%02x".format(it) }
                    if (!actualSha256.equals(release.expectedSha256, ignoreCase = true)) {
                        targetFile.delete()
                        _state.value = UpdateState.Error("APK checksum mismatch — download rejected for safety")
                        return@withContext null
                    }
                }
            }

            _state.value = UpdateState.ReadyToInstall(release, targetFile)
            targetFile
        } catch (e: Exception) {
            _state.value = UpdateState.Error(e.message ?: "Failed to download update")
            null
        }
    }

    fun canInstallPackages(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun buildInstallSettingsIntent(): Intent {
        return Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun buildInstallApkIntent(apkFile: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun dismiss() {
        _state.value = UpdateState.Idle
    }
}
