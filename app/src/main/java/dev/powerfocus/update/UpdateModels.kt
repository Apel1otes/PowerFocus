package dev.powerfocus.update

import android.content.Context

data class UpdateConfig(
    /** Official PowerFocus GitHub repo (`owner/repo`) or custom Releases API URL. Never upstream PowerCal. */
    val repoSpec: String = DEFAULT_REPO,
    val autoCheckOnLaunch: Boolean = true,
    val autoDownload: Boolean = false,
    /** Optional pinned release signing cert SHA-256 (64 lowercase hex); defaults to installed app's cert. */
    val expectedSigningSha256: String = "",
    val lastCheckedMillis: Long = 0L,
    val lastStatusSummary: String = ""
) {
    companion object {
        const val DEFAULT_REPO = "Apel1otes/PowerFocus"
        private const val UPSTREAM_POWERCAL_REPO = "shakecrane/powerful-calendar"

        fun sanitizeRepoSpec(raw: String): String {
            val clean = raw.trim().removeSuffix("/")
            if (clean.isBlank()) return DEFAULT_REPO
            if (clean.lowercase().contains(UPSTREAM_POWERCAL_REPO)) return DEFAULT_REPO
            return clean
        }

        fun resolveLatestReleaseUrl(repoSpec: String): String {
            val clean = sanitizeRepoSpec(repoSpec)
            // Normalize pasted GitHub web repo URLs (e.g. https://github.com/owner/repo) to the Releases API URL
            val webRepo = Regex(
                """^https?://(?:www\.)?github\.com/([^/\s]+/[^/\s]+)(?:/releases(?:/latest)?)?$""",
                RegexOption.IGNORE_CASE
            ).find(clean)
            if (webRepo != null) {
                return "https://api.github.com/repos/${webRepo.groupValues[1]}/releases/latest"
            }
            if (clean.startsWith("https://") || clean.startsWith("http://")) {
                return clean
            }
            val normalized = clean
                .removePrefix("github.com/")
                .removePrefix("www.github.com/")
                .trim('/')
            return "https://api.github.com/repos/$normalized/releases/latest"
        }

        /**
         * Extracts `owner/repo` when [repoSpec] points to GitHub (either `owner/repo`,
         * `github.com/owner/repo`, or `https://api.github.com/repos/owner/repo/releases/latest`),
         * enabling rate-limit-free fallback to `https://github.com/<owner>/<repo>/releases/latest`.
         */
        fun resolveGitHubOwnerRepo(repoSpec: String): String? {
            val clean = sanitizeRepoSpec(repoSpec)
            val apiMatch = Regex(
                """^https?://api\.github\.com/repos/([^/\s]+/[^/\s]+)(?:/.*)?$""",
                RegexOption.IGNORE_CASE
            ).find(clean)
            if (apiMatch != null) return apiMatch.groupValues[1]

            val webMatch = Regex(
                """^(?:https?://)?(?:www\.)?github\.com/([^/\s]+/[^/\s]+)(?:/.*)?$""",
                RegexOption.IGNORE_CASE
            ).find(clean)
            if (webMatch != null) return webMatch.groupValues[1]

            if (!clean.startsWith("https://") && !clean.startsWith("http://")) {
                val plain = clean.trim('/')
                if (Regex("""^[^/\s]+/[^/\s]+$""").matches(plain)) return plain
            }
            return null
        }
    }
}

data class ReleaseInfo(
    val tagName: String,
    val versionName: String,
    val versionCode: Int,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val apkFileName: String,
    val apkSizeBytes: Long,
    val htmlUrl: String,
    val isPrerelease: Boolean = false,
    val isDraft: Boolean = false
)

sealed interface UpdateCheckResult {
    data class UpdateAvailable(
        val release: ReleaseInfo,
        val currentVersionCode: Int
    ) : UpdateCheckResult

    data class UpToDate(
        val currentVersionCode: Int,
        val latestVersionCode: Int?
    ) : UpdateCheckResult

    data class OfflineOrFailed(
        val message: String,
        val isNetworkError: Boolean = true
    ) : UpdateCheckResult
}

object UpdatePrefs {
    private const val PREF_NAME = "powerfocus_update"
    private const val KEY_REPO = "repo_spec"
    private const val KEY_AUTO_CHECK = "auto_check_launch"
    private const val KEY_AUTO_DOWNLOAD = "auto_download"
    private const val KEY_SIGNING_SHA256 = "expected_signing_sha256"
    private const val KEY_LAST_CHECKED = "last_checked_ms"
    private const val KEY_LAST_STATUS = "last_status"

    fun load(context: Context): UpdateConfig {
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return UpdateConfig(
            repoSpec = UpdateConfig.sanitizeRepoSpec(
                prefs.getString(KEY_REPO, UpdateConfig.DEFAULT_REPO).orEmpty()
            ),
            autoCheckOnLaunch = prefs.getBoolean(KEY_AUTO_CHECK, true),
            autoDownload = prefs.getBoolean(KEY_AUTO_DOWNLOAD, false),
            expectedSigningSha256 = prefs.getString(KEY_SIGNING_SHA256, "").orEmpty(),
            lastCheckedMillis = prefs.getLong(KEY_LAST_CHECKED, 0L),
            lastStatusSummary = prefs.getString(KEY_LAST_STATUS, "").orEmpty()
        )
    }

    fun save(context: Context, config: UpdateConfig) {
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_REPO, UpdateConfig.sanitizeRepoSpec(config.repoSpec))
            .putBoolean(KEY_AUTO_CHECK, config.autoCheckOnLaunch)
            .putBoolean(KEY_AUTO_DOWNLOAD, config.autoDownload)
            .putString(KEY_SIGNING_SHA256, config.expectedSigningSha256.trim().lowercase())
            .apply()
    }

    fun recordCheckStatus(context: Context, summary: String, nowMillis: Long = System.currentTimeMillis()) {
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_CHECKED, nowMillis)
            .putString(KEY_LAST_STATUS, summary.take(160))
            .apply()
    }
}
