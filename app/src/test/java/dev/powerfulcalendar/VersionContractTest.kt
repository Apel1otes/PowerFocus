package dev.powerfulcalendar

import dev.powerfulcalendar.core.BackupEnvelope
import dev.powerfulcalendar.core.PowerStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The three version axes are deliberately independent. This test pins the released package version
 * and proves it is not accidentally coupled to the SQLite schema or the backup format.
 */
class VersionContractTest {
    @Test
    fun packageIdentityIsStableForInPlaceUpgrades() {
        assertEquals("dev.powerfocus", BuildConfig.APPLICATION_ID)
        assertEquals("1.0.0", BuildConfig.VERSION_NAME)
        assertTrue("PowerFocus release code must stay above upstream PowerCal RC 905",
            BuildConfig.VERSION_CODE == 1000)
    }

    @Test
    fun schemaBackupAndPackageVersionsAreSeparateAxes() {
        assertEquals(5, PowerStore.VERSION)
        assertEquals(1, BackupEnvelope.FORMAT_VERSION)
        assertNotEquals(BuildConfig.VERSION_CODE, PowerStore.VERSION)
        assertNotEquals(BuildConfig.VERSION_CODE, BackupEnvelope.FORMAT_VERSION)
    }
}
