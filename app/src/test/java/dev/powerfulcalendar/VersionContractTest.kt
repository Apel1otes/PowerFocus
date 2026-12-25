package dev.powerfulcalendar

import dev.powerfulcalendar.core.BackupEnvelope
import dev.powerfulcalendar.core.PowerStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Properties

/**
 * The three version axes are deliberately independent. This test pins the package identity and
 * verifies BuildConfig stays synchronized with gradle/version.properties rather than coupling to
 * the SQLite schema or the backup format.
 */
class VersionContractTest {
    @Test
    fun packageIdentityIsStableForInPlaceUpgrades() {
        assertEquals("dev.powerfocus", BuildConfig.APPLICATION_ID)
        assertTrue(
            "VERSION_NAME must follow SemVer x.y.z: ${BuildConfig.VERSION_NAME}",
            Regex("""^\d+\.\d+\.\d+([-.].+)?$""").matches(BuildConfig.VERSION_NAME)
        )
        assertTrue(
            "PowerFocus official release code must stay at or above 1300 (was ${BuildConfig.VERSION_CODE})",
            BuildConfig.VERSION_CODE >= 1300
        )

        val versionFile = listOf(
            File("../gradle/version.properties"),
            File("gradle/version.properties")
        ).firstOrNull { it.exists() }
        if (versionFile != null) {
            val props = Properties().apply { versionFile.inputStream().use { load(it) } }
            assertEquals(props.getProperty("versionName"), BuildConfig.VERSION_NAME)
            assertEquals(props.getProperty("versionCode").toInt(), BuildConfig.VERSION_CODE)
        }
    }

    @Test
    fun schemaBackupAndPackageVersionsAreSeparateAxes() {
        assertEquals(5, PowerStore.VERSION)
        assertEquals(1, BackupEnvelope.FORMAT_VERSION)
        assertNotEquals(BuildConfig.VERSION_CODE, PowerStore.VERSION)
        assertNotEquals(BuildConfig.VERSION_CODE, BackupEnvelope.FORMAT_VERSION)
    }
}
