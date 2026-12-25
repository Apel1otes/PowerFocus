package dev.powerfocus.update

import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.net.UnknownHostException

/**
 * Checks PowerFocus's own official GitHub Releases (`/releases/latest`) by comparing `versionCode`.
 * Automatically falls back to the rate-limit-free GitHub Web Releases channel when `api.github.com`
 * returns HTTP 403 / 429 (common on shared Wi-Fi, campus NAT, or proxy exit nodes).
 * Strictly ignores drafts and prereleases; never crashes or blocks startup when offline.
 */
object GitHubReleaseUpdateClient {

    private const val DEFAULT_GITHUB_WEB_BASE = "https://github.com"

    fun checkLatestOfficialRelease(
        config: UpdateConfig,
        currentVersionCode: Int,
        connectTimeoutMs: Int = 10_000,
        readTimeoutMs: Int = 12_000,
        webBaseUrl: String = DEFAULT_GITHUB_WEB_BASE,
        webFallbackOwnerRepo: String? = null
    ): UpdateCheckResult {
        val urlStr = UpdateConfig.resolveLatestReleaseUrl(config.repoSpec)
        val fallbackOwnerRepo = webFallbackOwnerRepo ?: UpdateConfig.resolveGitHubOwnerRepo(config.repoSpec)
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
            if (code == 403 || code == 429) {
                conn.disconnect()
                if (!fallbackOwnerRepo.isNullOrBlank()) {
                    val webResult = checkLatestViaGitHubWeb(
                        webBaseUrl = webBaseUrl,
                        ownerRepo = fallbackOwnerRepo,
                        currentVersionCode = currentVersionCode,
                        connectTimeoutMs = connectTimeoutMs,
                        readTimeoutMs = readTimeoutMs
                    )
                    if (webResult !is UpdateCheckResult.OfflineOrFailed) {
                        return webResult
                    }
                    return UpdateCheckResult.OfflineOrFailed(
                        "GitHub API 匿名限流（HTTP $code），网页通道暂不可达：${webResult.message}",
                        isNetworkError = true
                    )
                }
                return UpdateCheckResult.OfflineOrFailed(
                    "GitHub API 匿名限流（HTTP $code，当前出口 IP 本小时额度已用尽）",
                    isNetworkError = true
                )
            }
            if (code !in 200..299) {
                return UpdateCheckResult.OfflineOrFailed("更新检查失败（HTTP $code）", isNetworkError = true)
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            evaluateReleaseJson(body, currentVersionCode)
        } catch (err: SocketTimeoutException) {
            UpdateCheckResult.OfflineOrFailed("连接 GitHub 超时，请检查当前网络或代理设置", isNetworkError = true)
        } catch (err: UnknownHostException) {
            UpdateCheckResult.OfflineOrFailed("无法解析更新服务器域名，请检查网络连接", isNetworkError = true)
        } catch (err: IOException) {
            UpdateCheckResult.OfflineOrFailed("无法连接更新服务器：${err.message ?: err.javaClass.simpleName}", isNetworkError = true)
        } catch (err: Exception) {
            UpdateCheckResult.OfflineOrFailed("检查更新异常：${err.message ?: err.javaClass.simpleName}", isNetworkError = false)
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Rate-limit-free fallback using GitHub's official web release endpoints:
     * 1. `GET <webBase>/<owner>/<repo>/releases/latest` (302 -> `/releases/tag/<tag>` or JSON `tag_name`)
     * 2. `GET <webBase>/<owner>/<repo>/releases/expanded_assets/<tag>` (APK asset links)
     * 3. Best-effort `GET <webBase>/<owner>/<repo>/releases/tag/<tag>` (release notes & explicit versionCode)
     *
     * GitHub's `/releases/latest` web redirect strictly resolves only official (non-draft, non-prerelease) releases.
     */
    internal fun checkLatestViaGitHubWeb(
        webBaseUrl: String,
        ownerRepo: String,
        currentVersionCode: Int,
        connectTimeoutMs: Int = 10_000,
        readTimeoutMs: Int = 12_000
    ): UpdateCheckResult {
        val base = webBaseUrl.trimEnd('/')
        val latestTag = try {
            resolveLatestTagViaWeb(
                latestUrl = "$base/$ownerRepo/releases/latest",
                currentVersionCode = currentVersionCode,
                connectTimeoutMs = connectTimeoutMs,
                readTimeoutMs = readTimeoutMs
            )
        } catch (err: Exception) {
            return UpdateCheckResult.OfflineOrFailed(
                err.message ?: err.javaClass.simpleName,
                isNetworkError = err is IOException
            )
        } ?: return UpdateCheckResult.UpToDate(currentVersionCode = currentVersionCode, latestVersionCode = null)

        val encodedTag = URLEncoder.encode(latestTag, "UTF-8").replace("+", "%20")
        val assetsHtml = try {
            httpGetText(
                urlStr = "$base/$ownerRepo/releases/expanded_assets/$encodedTag",
                accept = "text/html,application/xhtml+xml",
                userAgent = "PowerFocus-Android/$currentVersionCode",
                connectTimeoutMs = connectTimeoutMs,
                readTimeoutMs = readTimeoutMs
            )
        } catch (err: Exception) {
            return UpdateCheckResult.OfflineOrFailed(
                "获取安装包列表失败：${err.message ?: err.javaClass.simpleName}",
                isNetworkError = err is IOException
            )
        }

        // Best-effort fetch of release notes & explicit versionCode from the tag page.
        val tagHtml = runCatching {
            httpGetText(
                urlStr = "$base/$ownerRepo/releases/tag/$encodedTag",
                accept = "text/html,application/xhtml+xml",
                userAgent = "PowerFocus-Android/$currentVersionCode",
                connectTimeoutMs = connectTimeoutMs,
                readTimeoutMs = readTimeoutMs
            )
        }.getOrDefault("")

        return evaluateWebRelease(
            ownerRepo = ownerRepo,
            tagName = latestTag,
            expandedAssetsHtml = assetsHtml,
            tagPageHtml = tagHtml,
            currentVersionCode = currentVersionCode,
            webBaseUrl = base
        )
    }

    /**
     * Resolves the official latest tag from `<webBase>/<owner>/<repo>/releases/latest`.
     * Returns `null` when the repository has no official (non-prerelease) release yet.
     */
    private fun resolveLatestTagViaWeb(
        latestUrl: String,
        currentVersionCode: Int,
        connectTimeoutMs: Int,
        readTimeoutMs: Int
    ): String? {
        var current = URL(latestUrl)
        repeat(4) {
            val conn = (current.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "PowerFocus-Android/$currentVersionCode")
            }
            try {
                val code = conn.responseCode
                if (code == 404) return null
                if (code in setOf(301, 302, 303, 307, 308)) {
                    val loc = conn.getHeaderField("Location").orEmpty().trim()
                    if (loc.isBlank()) throw IOException("GitHub 重定向缺少目标地址（HTTP $code）")
                    val tagMatch = Regex("""/releases/tag/([^/?#]+)""").find(loc)
                    if (tagMatch != null) {
                        return URLDecoder.decode(tagMatch.groupValues[1], "UTF-8").trim()
                    }
                    // Redirecting to /releases without /tag/ means no official release exists yet
                    if (Regex("""/releases/?(?:[?#].*)?$""").containsMatchIn(loc)) {
                        return null
                    }
                    current = URL(current, loc)
                    return@repeat
                }
                if (code !in 200..299) {
                    throw IOException("HTTP $code")
                }
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }.trim()
                if (body.startsWith("{")) {
                    val tag = runCatching { JSONObject(body).optString("tag_name").trim() }.getOrDefault("")
                    if (tag.isNotBlank()) return tag
                }
                val htmlTag = Regex("""/releases/tag/([^"'/?#<>\s]+)""").find(body)
                if (htmlTag != null) {
                    return URLDecoder.decode(htmlTag.groupValues[1], "UTF-8").trim()
                }
                return null
            } finally {
                conn.disconnect()
            }
        }
        throw IOException("GitHub 网页重定向次数过多")
    }

    private fun httpGetText(
        urlStr: String,
        accept: String,
        userAgent: String,
        connectTimeoutMs: Int,
        readTimeoutMs: Int
    ): String {
        var current = URL(urlStr)
        repeat(5) {
            val conn = (current.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                setRequestProperty("Accept", accept)
                setRequestProperty("User-Agent", userAgent)
            }
            try {
                val code = conn.responseCode
                if (code in setOf(301, 302, 303, 307, 308)) {
                    val loc = conn.getHeaderField("Location").orEmpty().trim()
                    if (loc.isBlank()) throw IOException("HTTP $code 缺少重定向地址")
                    current = URL(current, loc)
                    return@repeat
                }
                if (code !in 200..299) throw IOException("HTTP $code")
                return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }
        throw IOException("重定向次数过多")
    }

    /** Pure evaluation for GitHub Web Releases fallback (deterministic unit testing). */
    internal fun evaluateWebRelease(
        ownerRepo: String,
        tagName: String,
        expandedAssetsHtml: String,
        tagPageHtml: String,
        currentVersionCode: Int,
        webBaseUrl: String = DEFAULT_GITHUB_WEB_BASE
    ): UpdateCheckResult {
        val cleanTag = tagName.trim()
        if (cleanTag.isBlank()) {
            return UpdateCheckResult.UpToDate(currentVersionCode = currentVersionCode, latestVersionCode = null)
        }
        val base = webBaseUrl.trimEnd('/')
        val versionName = cleanTag.removePrefix("v").removePrefix("V")

        // Collect all .apk asset links from expanded_assets HTML
        val apkRegex = Regex("""(?:href=["'])?((?:https?://[^"'\s<>]+)?/[^"'\s<>]*/releases/download/[^"'\s<>]+\.apk)""", RegexOption.IGNORE_CASE)
        val seenUrls = linkedSetOf<String>()
        val apkAssets = mutableListOf<Pair<String, String>>() // fileName to downloadUrl
        for (match in apkRegex.findAll(expandedAssetsHtml)) {
            val rawHref = match.groupValues[1].trim()
            val fullUrl = if (rawHref.startsWith("http://") || rawHref.startsWith("https://")) {
                rawHref
            } else {
                "$base$rawHref"
            }
            if (!seenUrls.add(fullUrl)) continue
            val rawName = fullUrl.substringAfterLast('/').substringBefore('?')
            val fileName = runCatching { URLDecoder.decode(rawName, "UTF-8") }.getOrDefault(rawName)
            if (fileName.endsWith(".apk", ignoreCase = true)) {
                apkAssets += fileName to fullUrl
            }
        }
        val chosenAsset = apkAssets.firstOrNull { !it.first.contains("debug", ignoreCase = true) }
            ?: apkAssets.firstOrNull()

        val notes = extractReleaseNotesFromTagHtml(tagPageHtml)
        val remoteVersionCode = parseVersionCode(
            tagName = cleanTag,
            releaseBody = notes.ifBlank { tagPageHtml },
            apkFileName = chosenAsset?.first.orEmpty()
        ) ?: return UpdateCheckResult.OfflineOrFailed("正式版本缺少有效 versionCode", isNetworkError = false)

        if (remoteVersionCode <= currentVersionCode) {
            return UpdateCheckResult.UpToDate(
                currentVersionCode = currentVersionCode,
                latestVersionCode = remoteVersionCode
            )
        }
        if (chosenAsset == null) {
            return UpdateCheckResult.OfflineOrFailed("新版 $cleanTag 未附带可下载的 APK 安装包", isNetworkError = false)
        }

        val encodedTag = URLEncoder.encode(cleanTag, "UTF-8").replace("+", "%20")
        val release = ReleaseInfo(
            tagName = cleanTag,
            versionName = versionName,
            versionCode = remoteVersionCode,
            releaseNotes = notes.ifBlank { "GitHub 官方正式版本 $cleanTag（包含功能改进与问题修复）。" },
            apkDownloadUrl = chosenAsset.second,
            apkFileName = chosenAsset.first,
            apkSizeBytes = 0L,
            htmlUrl = "$base/$ownerRepo/releases/tag/$encodedTag",
            isPrerelease = false,
            isDraft = false
        )
        return UpdateCheckResult.UpdateAvailable(release = release, currentVersionCode = currentVersionCode)
    }

    internal fun extractReleaseNotesFromTagHtml(tagHtml: String): String {
        if (tagHtml.isBlank()) return ""
        val startMatch = Regex(
            """<div\b[^>]*class="[^"]*\bmarkdown-body\b[^"]*"[^>]*>""",
            RegexOption.IGNORE_CASE
        ).find(tagHtml) ?: return ""
        val contentStart = startMatch.range.last + 1
        var depth = 1
        val divTagRegex = Regex("""<(/?)div\b[^>]*>""", RegexOption.IGNORE_CASE)
        var contentEnd = tagHtml.length
        for (m in divTagRegex.findAll(tagHtml, startIndex = contentStart)) {
            if (m.groupValues[1] == "/") depth-- else depth++
            if (depth == 0) {
                contentEnd = m.range.first
                break
            }
        }
        val inner = tagHtml.substring(contentStart, contentEnd)
        return inner
            .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""</(?:p|li|h[1-6]|div|tr|blockquote)>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""<li\b[^>]*>""", RegexOption.IGNORE_CASE), "• ")
            .replace(Regex("""<[^>]+>"""), "")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&nbsp;", " ")
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
            .take(2_400)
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
