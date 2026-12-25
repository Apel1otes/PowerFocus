package dev.powerfocus.update

import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Checks PowerFocus's own official GitHub Releases (`/releases/latest`) by comparing `versionCode`.
 * Strictly ignores drafts and prereleases; never crashes or blocks startup when offline.
 */
object GitHubReleaseUpdateClient {

    fun checkLatestOfficialRelease(
        config: UpdateConfig,
        currentVersionCode: Int,
        connectTimeoutMs: Int = 8_000,
        readTimeoutMs: Int = 10_000
    ): UpdateCheckResult {
        val urlStr = UpdateConfig.resolveLatestReleaseUrl(config.repoSpec)
        val conn = try {
            (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "PowerFocus-Android/$currentVersionCode")
            }
        } catch (err: Exception) {
            return UpdateCheckResult.OfflineOrFailed("更新地址无效：${err.message}", isNetworkError = false)
        }

        return try {
            val code = conn.responseCode
            if (code == 404) {
                // Repository currently has no official non-prerelease release yet
                return UpdateCheckResult.UpToDate(currentVersionCode = currentVersionCode, latestVersionCode = null)
            }
            if (code !in 200..299) {
                return UpdateCheckResult.OfflineOrFailed("更新检查失败（HTTP $code）", isNetworkError = true)
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            evaluateReleaseJson(body, currentVersionCode)
        } catch (err: IOException) {
            UpdateCheckResult.OfflineOrFailed("网络不可用：${err.message ?: err.javaClass.simpleName}", isNetworkError = true)
        } catch (err: Exception) {
            UpdateCheckResult.OfflineOrFailed("检查更新异常：${err.message ?: err.javaClass.simpleName}", isNetworkError = false)
        } finally {
            conn.disconnect()
        }
    }

    /** Pure JSON evaluation for deterministic unit testing of new-version / up-to-date / prerelease cases. */
    fun evaluateReleaseJson(jsonBody: String, currentVersionCode: Int): UpdateCheckResult {
        val obj = runCatching { JSONObject(jsonBody) }.getOrElse {
            return UpdateCheckResult.OfflineOrFailed("更新响应解析失败", isNetworkError = false)
        }
        val isDraft = obj.optBoolean("draft", false)
        val isPrerelease = obj.optBoolean("prerelease", false)
        if (isDraft || isPrerelease) {
            // Only official stable releases trigger auto-update
            return UpdateCheckResult.UpToDate(currentVersionCode = currentVersionCode, latestVersionCode = null)
        }

        val tagName = obj.optString("tag_name").trim()
        val versionName = tagName.removePrefix("v").removePrefix("V").ifBlank { obj.optString("name").trim() }
        val notes = obj.optString("body").trim()
        val htmlUrl = obj.optString("html_url").trim()

        val assets = obj.optJSONArray("assets")
        val apkAssets = mutableListOf<Triple<String, String, Long>>()
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val a = assets.optJSONObject(i) ?: continue
                val name = a.optString("name").trim()
                val dl = a.optString("browser_download_url").trim()
                val size = a.optLong("size", 0L)
                if (name.endsWith(".apk", ignoreCase = true) && dl.isNotBlank()) {
                    apkAssets += Triple(name, dl, size)
                }
            }
        }
        // Prefer official signed release APK over debug APK when multiple APK assets exist
        val chosenAsset = apkAssets.firstOrNull { !it.first.contains("debug", ignoreCase = true) }
            ?: apkAssets.firstOrNull()

        val remoteVersionCode = parseVersionCode(
            tagName = tagName,
            releaseBody = notes,
            apkFileName = chosenAsset?.first.orEmpty()
        ) ?: return UpdateCheckResult.OfflineOrFailed("正式版本缺少有效 versionCode", isNetworkError = false)

        if (remoteVersionCode <= currentVersionCode) {
            return UpdateCheckResult.UpToDate(
                currentVersionCode = currentVersionCode,
                latestVersionCode = remoteVersionCode
            )
        }
        if (chosenAsset == null) {
            return UpdateCheckResult.OfflineOrFailed("新版 $tagName 未附带可下载的 APK 安装包", isNetworkError = false)
        }

        val release = ReleaseInfo(
            tagName = tagName,
            versionName = versionName,
            versionCode = remoteVersionCode,
            releaseNotes = notes.ifBlank { "包含功能改进与问题修复。" },
            apkDownloadUrl = chosenAsset.second,
            apkFileName = chosenAsset.first,
            apkSizeBytes = chosenAsset.third,
            htmlUrl = htmlUrl,
            isPrerelease = false,
            isDraft = false
        )
        return UpdateCheckResult.UpdateAvailable(release = release, currentVersionCode = currentVersionCode)
    }

    /**
     * Resolves integer `versionCode` from release metadata:
     * 1. Explicit `versionCode: 1200` / `versionCode=1200` in release body.
     * 2. Explicit `vc1200` suffix in APK filename.
     * 3. Deterministic SemVer mapping `vM.m.p -> M * 1000 + m * 100 + p` (matches `v1.0.0 -> 1000`).
     */
    fun parseVersionCode(tagName: String, releaseBody: String = "", apkFileName: String = ""): Int? {
        val bodyMatch = Regex("versionCode\\s*[:=]\\s*(\\d+)", RegexOption.IGNORE_CASE).find(releaseBody)
        bodyMatch?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it > 0 }?.let { return it }

        val assetMatch = Regex("(?:vc|versionCode)[_-]?(\\d+)", RegexOption.IGNORE_CASE).find(apkFileName)
        assetMatch?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it > 0 }?.let { return it }

        val semver = Regex("v?(\\d+)\\.(\\d+)\\.(\\d+)").find(tagName) ?: return null
        val major = semver.groupValues[1].toIntOrNull() ?: return null
        val minor = semver.groupValues[2].toIntOrNull() ?: return null
        val patch = semver.groupValues[3].toIntOrNull() ?: return null
        return major * 1000 + minor * 100 + patch
    }

    /** Downloads APK to [destFile] atomically via `.part` temp file and reports progress `0f..1f`. */
    fun downloadApk(
        downloadUrl: String,
        destFile: File,
        onProgress: (Float) -> Unit = {},
        connectTimeoutMs: Int = 15_000,
        readTimeoutMs: Int = 45_000
    ): Result<File> = runCatching {
        destFile.parentFile?.mkdirs()
        val tempFile = File(destFile.parentFile, "${destFile.name}.part")
        var currentUrl = URL(downloadUrl)
        var activeConn: HttpURLConnection? = null
        try {
            val maxRedirects = 5
            var hop = 0
            while (true) {
                val conn = (currentUrl.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = false
                    connectTimeout = connectTimeoutMs
                    readTimeout = readTimeoutMs
                    setRequestProperty("User-Agent", "PowerFocus-Android-Updater")
                }
                val code = conn.responseCode
                if (code in setOf(301, 302, 303, 307, 308)) {
                    val location = conn.getHeaderField("Location").orEmpty().trim()
                    conn.disconnect()
                    require(location.isNotBlank()) { "APK 下载重定向缺少目标地址（HTTP $code）" }
                    require(hop < maxRedirects) { "APK 下载重定向次数过多" }
                    val nextUrl = URL(currentUrl, location)
                    if (currentUrl.protocol.equals("https", ignoreCase = true) &&
                        !nextUrl.protocol.equals("https", ignoreCase = true) &&
                        nextUrl.host != "127.0.0.1" && nextUrl.host != "localhost"
                    ) {
                        error("已拒绝不安全的 HTTPS → HTTP 下载降级重定向")
                    }
                    currentUrl = nextUrl
                    hop++
                    continue
                }
                activeConn = conn
                require(code in 200..299) { "APK 下载失败（HTTP $code）" }
                break
            }

            val conn = activeConn ?: error("无法建立 APK 下载连接")
            val total = conn.contentLengthLong
            var readTotal = 0L
            conn.inputStream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        readTotal += n
                        if (total > 0L) {
                            onProgress((readTotal.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                    output.flush()
                }
            }
            require(readTotal > 0L) { "下载的 APK 文件为空" }
            if (destFile.exists()) destFile.delete()
            check(tempFile.renameTo(destFile)) { "无法保存已下载的 APK 文件" }
            onProgress(1f)
            destFile
        } catch (err: Exception) {
            tempFile.delete()
            throw err
        } finally {
            activeConn?.disconnect()
        }
    }
}
