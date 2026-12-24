package dev.powerfocus.onboarding

import android.content.Context

/**
 * Persistent state for PowerFocus first-launch User Agreement and 4-step Guided Onboarding.
 *
 * Compatibility note: if the legacy `powercal-onboarding` preference already marked
 * `system-calendar-import-asked = true` (existing PowerCal users or existing Compose UI tests),
 * the first-launch modal gate is treated as already passed while Agreement/Onboarding/Manual
 * remain re-openable from Settings and the Timeline menu at any time.
 */
data class OnboardingStatus(
    val agreementAccepted: Boolean,
    val onboardingCompleted: Boolean
)

object OnboardingPrefs {
    private const val PREFS = "powerfocus_onboarding"
    private const val KEY_AGREEMENT = "agreement_accepted_v1"
    private const val KEY_ONBOARDING = "onboarding_completed_v1"
    private const val LEGACY_PREFS = "powercal-onboarding"
    private const val LEGACY_ASKED = "system-calendar-import-asked"

    fun load(context: Context): OnboardingStatus {
        val app = context.applicationContext
        val sp = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val hasExplicit = sp.contains(KEY_AGREEMENT) || sp.contains(KEY_ONBOARDING)
        if (!hasExplicit) {
            val legacyPassed = app.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
                .getBoolean(LEGACY_ASKED, false)
            if (legacyPassed) {
                return OnboardingStatus(agreementAccepted = true, onboardingCompleted = true)
            }
        }
        return OnboardingStatus(
            agreementAccepted = sp.getBoolean(KEY_AGREEMENT, false),
            onboardingCompleted = sp.getBoolean(KEY_ONBOARDING, false)
        )
    }

    fun acceptAgreement(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_AGREEMENT, true)
            .apply()
    }

    fun completeOnboarding(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_AGREEMENT, true)
            .putBoolean(KEY_ONBOARDING, true)
            .apply()
    }

    fun resetOnboardingForReplay(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_ONBOARDING, false)
            .apply()
    }
}
