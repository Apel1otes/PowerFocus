package dev.powerfocus.onboarding

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OnboardingPrefsTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("powerfocus_onboarding", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("powercal-onboarding", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun freshInstallRequiresAgreementAndOnboarding() {
        val initial = OnboardingPrefs.load(context)
        assertFalse(initial.agreementAccepted)
        assertFalse(initial.onboardingCompleted)

        OnboardingPrefs.acceptAgreement(context)
        val afterAgree = OnboardingPrefs.load(context)
        assertTrue(afterAgree.agreementAccepted)
        assertFalse(afterAgree.onboardingCompleted)

        OnboardingPrefs.completeOnboarding(context)
        val done = OnboardingPrefs.load(context)
        assertTrue(done.agreementAccepted)
        assertTrue(done.onboardingCompleted)
    }

    @Test
    fun legacyPowerCalUpgradesSkipFirstLaunchGate() {
        context.getSharedPreferences("powercal-onboarding", Context.MODE_PRIVATE)
            .edit().putBoolean("system-calendar-import-asked", true).commit()

        val status = OnboardingPrefs.load(context)
        assertTrue(status.agreementAccepted)
        assertTrue(status.onboardingCompleted)
    }
}
