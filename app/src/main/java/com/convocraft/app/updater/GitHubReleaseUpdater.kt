package com.convocraft.app.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import com.convocraft.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

@Serializable
data class GitHubRelease(
    @SerialName("tag_name")
    val tagName: String = "",
    @SerialName("name")
    val name: String = "",
    @SerialName("body")
    val body: String = "",
    @SerialName("html_url")
    val htmlUrl: String = "",
    @SerialName("published_at")
    val publishedAt: String = "",
    @SerialName("assets")
    val assets: List<GitHubAsset> = emptyList(),
    @SerialName("draft")
    val draft: Boolean = false,
    @SerialName("prerelease")
    val prerelease: Boolean = false,
)

@Serializable
data class GitHubAsset(
    @SerialName("name")
    val name: String = "",
    @SerialName("browser_download_url")
    val browserDownloadUrl: String = "",
    @SerialName("size")
    val size: Long = 0L,
    @SerialName("content_type")
    val contentType: String = "",
)

data class ReleaseInfo(
    val versionName: String,
    val tagName: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val apkAsset: GitHubAsset?,
    val publishedAt: String,
)

sealed class UpdateCheckResult {
    data class UpdateAvailable(val release: ReleaseInfo) : UpdateCheckResult()
    data class UpToDate(val currentVersion: String) : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

sealed class DownloadState {
    data class Progress(val bytesDownloaded: Long, val totalBytes: Long) : DownloadState() {
        val fraction: Float
            get() = if (totalBytes > 0) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    }
    data class Completed(val apkFile: File) : DownloadState()
    data class Failed(val message: String) : DownloadState()
}

class GitHubReleaseUpdater(
    private val context: Context,
    private val owner: String = BuildConfig.GITHUB_OWNER,
    private val repo: String = BuildConfig.GITHUB_REPO,
) {
    private val appContext = context.applicationContext

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    fun isConfigured(): Boolean {
        return owner.isNotBlank() &&
            repo.isNotBlank() &&
            !owner.equals("YOUR_GITHUB_USERNAME", ignoreCase = true)
    }

    suspend fun checkForUpdate(currentVersionName: String = BuildConfig.VERSION_NAME): UpdateCheckResult {
        return withContext(Dispatchers.IO) {
            try {
                val release = fetchLatestRelease() ?: return@withContext UpdateCheckResult.Error("No release found.")
                if (release.draft) return@withContext UpdateCheckResult.UpToDate(currentVersionName)

                val latestVersion = normalizeVersion(release.tagName)
                val currentVersion = normalizeVersion(currentVersionName)
                val isNewer = compareSemVer(latestVersion, currentVersion) > 0

                if (!isNewer) {
                    return@withContext UpdateCheckResult.UpToDate(currentVersionName)
                }

                val apk = selectBestApkAsset(release.assets)
                val info = ReleaseInfo(
                    versionName = latestVersion,
                    tagName = release.tagName,
                    releaseNotes = release.body.take(4000),
                    htmlUrl = release.htmlUrl,
                    apkAsset = apk,
                    publishedAt = release.publishedAt,
                )
                UpdateCheckResult.UpdateAvailable(info)
            } catch (e: IOException) {
                UpdateCheckResult.Error("Couldn't reach GitHub. Check your connection.")
            } catch (e: Exception) {
                if (e is IllegalStateException) {
                    UpdateCheckResult.Error(e.message ?: "Update checks aren't configured.")
                } else {
                    UpdateCheckResult.Error(e.message?.take(160) ?: "Couldn't check for updates.")
                }
            }
        }
    }

    private fun fetchLatestRelease(): GitHubRelease? {
        if (!isConfigured()) {
            throw IllegalStateException(
                "Update checks aren't configured. Set githubOwner/githubRepo in gradle.properties or build with the GitHub Actions workflow."
            )
        }

        val url = "https://api.github.com/repos/$owner/$repo/releases/latest"
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "ConvoCraft/${BuildConfig.VERSION_NAME}")
            .build()

        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (response.code == 404) {
                return fetchLatestStableFromList()
            }
            if (!response.isSuccessful) {
                throw IOException("GitHub API error ${response.code}")
            }
            return json.decodeFromString(GitHubRelease.serializer(), body)
        }
    }

    private fun fetchLatestStableFromList(): GitHubRelease? {
        val url = "https://api.github.com/repos/$owner/$repo/releases?per_page=10"
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "ConvoCraft/${BuildConfig.VERSION_NAME}")
            .build()

        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (response.code == 404) return null
            if (!response.isSuccessful) {
                throw IOException("GitHub API error ${response.code}")
            }
            val releases = json.decodeFromString(ListSerializer(GitHubRelease.serializer()), body)
            val stable = releases.filter { !it.draft && !it.prerelease }
            return stable.firstOrNull { selectBestApkAsset(it.assets) != null }
                ?: stable.firstOrNull()
        }
    }

    fun downloadApk(asset: GitHubAsset): Flow<DownloadState> = flow {
        val updatesDir = File(appContext.cacheDir, "updates").apply { mkdirs() }
        // Clean old APKs.
        updatesDir.listFiles()?.forEach { it.delete() }

        val safeName = asset.name.ifBlank { "convocraft-update.apk" }
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
        val target = File(updatesDir, safeName)
        val temp = File(updatesDir, "$safeName.part")

        emit(DownloadState.Progress(0L, asset.size))

        try {
            val request = Request.Builder()
                .url(asset.browserDownloadUrl)
                .header("User-Agent", "ConvoCraft/${BuildConfig.VERSION_NAME}")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    emit(DownloadState.Failed("Download failed (HTTP ${response.code})."))
                    return@flow
                }
                val body = response.body ?: run {
                    emit(DownloadState.Failed("Download failed: empty response."))
                    return@flow
                }

                val total = body.contentLength().takeIf { it > 0 } ?: asset.size
                var downloaded = 0L
                var lastEmitTimeMs = 0L

                temp.outputStream().use { out ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            out.write(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmitTimeMs >= 120L || (total > 0 && downloaded >= total)) {
                                lastEmitTimeMs = now
                                emit(DownloadState.Progress(downloaded, total))
                            }
                        }
                        out.flush()
                    }
                }
            }

            if (!temp.exists() || temp.length() <= 0L) {
                temp.delete()
                emit(DownloadState.Failed("Downloaded APK is empty. Please try again."))
                return@flow
            }

            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            emit(DownloadState.Completed(target))
        } catch (e: Exception) {
            temp.delete()
            emit(DownloadState.Failed(e.message?.take(160) ?: "Download failed."))
        }
    }.flowOn(Dispatchers.IO)

    fun canInstallPackages(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            appContext.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun unknownAppSourcesIntent(): Intent {
        return Intent(
            android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${appContext.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun installApk(apkFile: File): Intent {
        val authority = "${appContext.packageName}.fileprovider"
        val uri: Uri = FileProvider.getUriForFile(appContext, authority, apkFile)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun openUrlIntent(url: String): Intent {
        return Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun releasesPageUrl(): String = "https://github.com/$owner/$repo/releases"

    fun websiteUrl(): String = "https://$owner.github.io/$repo/"

    fun selectBestApkAsset(assets: List<GitHubAsset>): GitHubAsset? {
        val apks = assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
        if (apks.isEmpty()) return null

        val abis = Build.SUPPORTED_ABIS.map { it.lowercase() }
        // Prefer exact ABI match for the device.
        for (abi in abis) {
            val match = apks.firstOrNull { it.name.lowercase().contains(abi) }
            if (match != null) return match
        }

        // Fall back to universal.
        val universal = apks.firstOrNull { it.name.lowercase().contains("universal") }
        if (universal != null) return universal

        // Last resort: largest APK (usually universal).
        return apks.maxByOrNull { it.size }
    }

    companion object {
        fun normalizeVersion(raw: String): String {
            return raw.trim().removePrefix("v").removePrefix("V").trim()
        }

        /**
         * Returns >0 if a > b, 0 if equal, <0 if a < b.
         * Supports basic SemVer (major.minor.patch with optional suffix).
         */
        fun compareSemVer(a: String, b: String): Int {
            val (aCore, aPre) = splitVersion(a)
            val (bCore, bPre) = splitVersion(b)

            val max = maxOf(aCore.size, bCore.size)
            for (i in 0 until max) {
                val ai = aCore.getOrElse(i) { 0 }
                val bi = bCore.getOrElse(i) { 0 }
                if (ai != bi) return ai.compareTo(bi)
            }

            // No prerelease > prerelease (1.0.0 > 1.0.0-beta).
            return when {
                aPre.isBlank() && bPre.isBlank() -> 0
                aPre.isBlank() -> 1
                bPre.isBlank() -> -1
                else -> aPre.compareTo(bPre)
            }
        }

        private fun splitVersion(v: String): Pair<List<Int>, String> {
            val clean = normalizeVersion(v)
            val parts = clean.split("-", limit = 2)
            val core = parts[0].split(".").map { token ->
                token.filter { it.isDigit() }.toIntOrNull() ?: 0
            }
            val pre = parts.getOrElse(1) { "" }
            return core to pre
        }
    }
}
