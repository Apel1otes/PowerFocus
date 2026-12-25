package dev.powerfocus.update

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import dev.powerfulcalendar.core.PowerStore
import dev.powerfulcalendar.ui.v2.PowerCalApp
import dev.powerfulcalendar.ui.v2.PowerCalTheme
import dev.powerfocus.onboarding.OnboardingPrefs
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class AutoUpdateTest {
    @get:Rule val ui = createComposeRule()

    @Test
    fun updateSourceDefaultsToPowerFocusAndNeverUsesUpstreamPowerCal() {
        assertEquals("Apel1otes/PowerFocus", UpdateConfig.DEFAULT_REPO)
        assertEquals(
            "https://api.github.com/repos/Apel1otes/PowerFocus/releases/latest",
            UpdateConfig.resolveLatestReleaseUrl(UpdateConfig.DEFAULT_REPO)
        )
        assertEquals(
            "Apel1otes/PowerFocus",
            UpdateConfig.sanitizeRepoSpec("ShakeCrane/Powerful-Calendar")
        )
        assertEquals(
            "https://api.github.com/repos/my-org/PowerFocus-Fork/releases/latest",
            UpdateConfig.resolveLatestReleaseUrl("my-org/PowerFocus-Fork")
        )
        assertEquals(
            "https://api.github.com/repos/Apel1otes/PowerFocus/releases/latest",
            UpdateConfig.resolveLatestReleaseUrl("https://github.com/Apel1otes/PowerFocus")
        )
        assertEquals("Apel1otes/PowerFocus", UpdateConfig.resolveGitHubOwnerRepo("Apel1otes/PowerFocus"))
        assertEquals(
            "Apel1otes/PowerFocus",
            UpdateConfig.resolveGitHubOwnerRepo("https://api.github.com/repos/Apel1otes/PowerFocus/releases/latest")
        )
        assertNull(UpdateConfig.resolveGitHubOwnerRepo("http://127.0.0.1:8080/releases/latest"))
    }

    @Test
    fun api403RateLimitAutomaticallyFallsBackToRateLimitFreeGitHubWebReleases() {
        val server = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val port = server.localPort
        val running = AtomicBoolean(true)
        val serverThread = thread(isDaemon = true) {
            while (running.get()) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                try {
                    socket.use { s ->
                        val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                        val requestLine = reader.readLine().orEmpty()
                        while (true) {
                            val h = reader.readLine() ?: break
                            if (h.isEmpty()) break
                        }
                        val out = s.getOutputStream()
                        when {
                            requestLine.contains("/api-rate-limited") -> {
                                val body = """{"message":"API rate limit exceeded"}""".toByteArray(Charsets.UTF_8)
                                val header = "HTTP/1.1 403 Forbidden\r\nX-RateLimit-Remaining: 0\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                                out.write(header.toByteArray(Charsets.US_ASCII))
                                out.write(body)
                            }
                            requestLine.contains("/Apel1otes/PowerFocus/releases/latest") -> {
                                val header = "HTTP/1.1 302 Found\r\nLocation: http://127.0.0.1:$port/Apel1otes/PowerFocus/releases/tag/v1.3.2\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                                out.write(header.toByteArray(Charsets.US_ASCII))
                            }
                            requestLine.contains("/Apel1otes/PowerFocus/releases/expanded_assets/v1.3.2") -> {
                                val html = """
                                    <ul>
                                      <li><a href="/Apel1otes/PowerFocus/releases/download/v1.3.2/PowerFocus-v1.3.2-debug.apk">debug</a></li>
                                      <li><a href="/Apel1otes/PowerFocus/releases/download/v1.3.2/PowerFocus-v1.3.2-release.apk">release</a></li>
                                    </ul>
                                """.trimIndent().toByteArray(Charsets.UTF_8)
                                val header = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${html.size}\r\nConnection: close\r\n\r\n"
                                out.write(header.toByteArray(Charsets.US_ASCII))
                                out.write(html)
                            }
                            requestLine.contains("/Apel1otes/PowerFocus/releases/tag/v1.3.2") -> {
                                val html = """
                                    <html><body>
                                      <div class="markdown-body my-3">
                                        <div class="markdown-heading"><h2>PowerFocus v1.3.2</h2></div>
                                        <p>versionCode: 1302</p>
                                        <ul><li>修复 GitHub API 403 限流自动回退</li></ul>
                                      </div>
                                    </body></html>
                                """.trimIndent().toByteArray(Charsets.UTF_8)
                                val header = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${html.size}\r\nConnection: close\r\n\r\n"
                                out.write(header.toByteArray(Charsets.US_ASCII))
                                out.write(html)
                            }
                            requestLine.contains("/empty-org/empty-repo/releases/latest") -> {
                                val header = "HTTP/1.1 302 Found\r\nLocation: http://127.0.0.1:$port/empty-org/empty-repo/releases\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                                out.write(header.toByteArray(Charsets.US_ASCII))
                            }
                            else -> {
                                out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII))
                            }
                        }
                        out.flush()
                    }
                } catch (_: Exception) {
                }
            }
        }

        try {
            val rateLimitedCfg = UpdateConfig(repoSpec = "http://127.0.0.1:$port/api-rate-limited")

            // 1. Primary returns 403 -> seamlessly resolves v1.3.2 (vc 1302) release APK via web fallback
            val res = GitHubReleaseUpdateClient.checkLatestOfficialRelease(
                config = rateLimitedCfg,
                currentVersionCode = 1301,
                webBaseUrl = "http://127.0.0.1:$port",
                webFallbackOwnerRepo = "Apel1otes/PowerFocus"
            )
            assertTrue("Expected UpdateAvailable on 403 fallback, got $res", res is UpdateCheckResult.UpdateAvailable)
            val rel = (res as UpdateCheckResult.UpdateAvailable).release
            assertEquals("v1.3.2", rel.tagName)
            assertEquals("1.3.2", rel.versionName)
            assertEquals(1302, rel.versionCode)
            assertEquals("PowerFocus-v1.3.2-release.apk", rel.apkFileName)
            assertTrue(rel.apkDownloadUrl.endsWith("/Apel1otes/PowerFocus/releases/download/v1.3.2/PowerFocus-v1.3.2-release.apk"))
            assertTrue(rel.releaseNotes.contains("修复 GitHub API 403 限流自动回退"))

            // 2. Already on v1.3.2 -> UpToDate via web fallback
            val upToDate = GitHubReleaseUpdateClient.checkLatestOfficialRelease(
                config = rateLimitedCfg,
                currentVersionCode = 1302,
                webBaseUrl = "http://127.0.0.1:$port",
                webFallbackOwnerRepo = "Apel1otes/PowerFocus"
            )
            assertTrue(upToDate is UpdateCheckResult.UpToDate)
            assertEquals(1302, (upToDate as UpdateCheckResult.UpToDate).latestVersionCode)

            // 3. Repo with no official release redirects /releases/latest -> /releases => UpToDate(null)
            val noRelease = GitHubReleaseUpdateClient.checkLatestOfficialRelease(
                config = rateLimitedCfg,
                currentVersionCode = 1301,
                webBaseUrl = "http://127.0.0.1:$port",
                webFallbackOwnerRepo = "empty-org/empty-repo"
            )
            assertTrue(noRelease is UpdateCheckResult.UpToDate)
            assertNull((noRelease as UpdateCheckResult.UpToDate).latestVersionCode)
        } finally {
            running.set(false)
            runCatching { server.close() }
            serverThread.join(1000)
        }
    }

    @Test
    fun checkLatestOfficialReleaseCoversNewVersionUpToDatePrereleaseAndOffline() {
        val currentPayload = AtomicReference(
            """
            {
              "tag_name": "v1.3.0",
              "draft": false,
              "prerelease": false,
              "body": "versionCode: 1300\n- 时间轴并排与课表专栏\n- 支付通知自动记账",
              "html_url": "https://github.com/Apel1otes/PowerFocus/releases/tag/v1.3.0",
              "assets": [
                {
                  "name": "PowerFocus-v1.3.0-release.apk",
                  "browser_download_url": "http://127.0.0.1:0/apk",
                  "size": 23
                }
              ]
            }
        """.trimIndent()
        )

        val apkBytes = "MOCK_SIGNED_APK_PAYLOAD".toByteArray()
        val server = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val port = server.localPort
        val running = AtomicBoolean(true)
        val serverThread = thread(isDaemon = true) {
            while (running.get()) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                try {
                    socket.use { s ->
                        val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                        val requestLine = reader.readLine().orEmpty()
                        while (true) {
                            val h = reader.readLine() ?: break
                            if (h.isEmpty()) break
                        }
                        val out = s.getOutputStream()
                        if (requestLine.contains("/download-redirect.apk")) {
                            val header = "HTTP/1.1 302 Found\r\nLocation: http://127.0.0.1:$port/download.apk\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                            out.write(header.toByteArray(Charsets.US_ASCII))
                        } else if (requestLine.contains("/download.apk")) {
                            val header = "HTTP/1.1 200 OK\r\nContent-Length: ${apkBytes.size}\r\nConnection: close\r\n\r\n"
                            out.write(header.toByteArray(Charsets.US_ASCII))
                            out.write(apkBytes)
                        } else {
                            val body = currentPayload.get()
                                .replace("http://127.0.0.1:0/apk", "http://127.0.0.1:$port/download-redirect.apk")
                                .toByteArray(Charsets.UTF_8)
                            val header = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                            out.write(header.toByteArray(Charsets.US_ASCII))
                            out.write(body)
                        }
                        out.flush()
                    }
                } catch (_: Exception) {
                }
            }
        }

        try {
            val cfg = UpdateConfig(repoSpec = "http://127.0.0.1:$port/releases/latest")

            // 1. Newer official version available (1300 > 1000)
            val available = GitHubReleaseUpdateClient.checkLatestOfficialRelease(cfg, currentVersionCode = 1000)
            assertTrue(available is UpdateCheckResult.UpdateAvailable)
            val rel = (available as UpdateCheckResult.UpdateAvailable).release
            assertEquals("1.3.0", rel.versionName)
            assertEquals(1300, rel.versionCode)
            assertTrue(rel.releaseNotes.contains("课表专栏"))

            // Download flow works atomically with progress callback
            val tmpFile = File(RuntimeEnvironment.getApplication().cacheDir, "updates/test-download.apk")
            var lastProgress = 0f
            val dl = GitHubReleaseUpdateClient.downloadApk(rel.apkDownloadUrl, tmpFile, onProgress = { lastProgress = it })
            assertTrue(dl.isSuccess)
            assertEquals(1f, lastProgress, 0.01f)
            assertArrayEquals(apkBytes, tmpFile.readBytes())
            tmpFile.delete()

            // 2. Already on latest version (1300 <= 1300)
            val upToDate = GitHubReleaseUpdateClient.checkLatestOfficialRelease(cfg, currentVersionCode = 1300)
            assertTrue(upToDate is UpdateCheckResult.UpToDate)

            // 3. Prerelease must NOT be treated as an official release update
            currentPayload.set(currentPayload.get().replace("\"prerelease\": false", "\"prerelease\": true"))
            val prereleaseIgnored = GitHubReleaseUpdateClient.checkLatestOfficialRelease(cfg, currentVersionCode = 1000)
            assertTrue(prereleaseIgnored is UpdateCheckResult.UpToDate)
        } finally {
            running.set(false)
            runCatching { server.close() }
            serverThread.join(1000)
        }

        // 4. Offline / unreachable server fails gracefully without throwing or blocking
        val closedPort = ServerSocket(0).use { it.localPort }
        val offlineCfg = UpdateConfig(repoSpec = "http://127.0.0.1:$closedPort/releases/latest")
        val offline = GitHubReleaseUpdateClient.checkLatestOfficialRelease(
            offlineCfg,
            currentVersionCode = 1000,
            connectTimeoutMs = 1_500,
            readTimeoutMs = 1_500
        )
        assertTrue(offline is UpdateCheckResult.OfflineOrFailed)
        assertTrue((offline as UpdateCheckResult.OfflineOrFailed).isNetworkError)
    }

    @Test
    fun apkVerificationEnforcesPackageNameMonotonicVersionCodeAndSigningCertificate() {
        val officialCert = "03306eec216c17744267d1f180efc931e46d6ca39be3966b700709523baf5474"
        val attackerCert = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"

        // Valid upgrade
        val ok = ApkVerifierAndInstaller.verifyApkMetadata(
            expectedPackageName = "dev.powerfocus",
            currentVersionCode = 1000L,
            trustedSignerSha256s = setOf(officialCert),
            archivePackageName = "dev.powerfocus",
            archiveVersionCode = 1200L,
            archiveSignerSha256s = setOf(officialCert)
        )
        assertTrue(ok is ApkVerificationResult.Valid)

        // Wrong package name
        val badPkg = ApkVerifierAndInstaller.verifyApkMetadata(
            expectedPackageName = "dev.powerfocus",
            currentVersionCode = 1000L,
            trustedSignerSha256s = setOf(officialCert),
            archivePackageName = "com.evil.spoof",
            archiveVersionCode = 1200L,
            archiveSignerSha256s = setOf(officialCert)
        )
        assertTrue(badPkg is ApkVerificationResult.Invalid)

        // Same or older versionCode (downgrade rejected)
        val downgrade = ApkVerifierAndInstaller.verifyApkMetadata(
            expectedPackageName = "dev.powerfocus",
            currentVersionCode = 1000L,
            trustedSignerSha256s = setOf(officialCert),
            archivePackageName = "dev.powerfocus",
            archiveVersionCode = 1000L,
            archiveSignerSha256s = setOf(officialCert)
        )
        assertTrue(downgrade is ApkVerificationResult.Invalid)

        // Mismatched signing certificate rejected
        val badSig = ApkVerifierAndInstaller.verifyApkMetadata(
            expectedPackageName = "dev.powerfocus",
            currentVersionCode = 1000L,
            trustedSignerSha256s = setOf(officialCert),
            archivePackageName = "dev.powerfocus",
            archiveVersionCode = 1200L,
            archiveSignerSha256s = setOf(attackerCert)
        )
        assertTrue(badSig is ApkVerificationResult.Invalid)
    }

    @Test
    fun offlineColdStartEntersHomeTimelineWithoutBlockingOrPopups() {
        val ctx = RuntimeEnvironment.getApplication()
        val closedPort = ServerSocket(0).use { it.localPort }
        OnboardingPrefs.acceptAgreement(ctx)
        OnboardingPrefs.completeOnboarding(ctx)
        ctx.getSharedPreferences("powercal-onboarding", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean("system-calendar-import-asked", true).apply()
        UpdatePrefs.save(
            ctx,
            UpdateConfig(
                repoSpec = "http://127.0.0.1:$closedPort/releases/latest",
                autoCheckOnLaunch = true,
                autoDownload = false
            )
        )
        val store = PowerStore(ctx, "offline-cold-start-${System.nanoTime()}.db")
        try {
            ui.setContent {
                PowerCalTheme {
                    PowerCalApp(store = store)
                }
            }
            ui.waitForIdle()
            ui.onNodeWithTag("timeline-viewport").assertIsDisplayed()
        } finally {
            store.close()
        }
    }
}
