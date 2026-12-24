package dev.powerfocus.theme

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PowerFocusSkinsTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("powerfocus_theme_v1", Context.MODE_PRIVATE).edit().clear().commit()
        PowerFocusThemeController.resetForTest()
    }

    @After
    fun tearDown() {
        PowerFocusThemeController.resetForTest()
    }

    @Test
    fun allSixCuratedSkinsHaveValidTokensAndFourSwatches() {
        assertEquals(6, PowerFocusSkins.all.size)
        PowerFocusSkins.all.forEach { skin ->
            assertEquals(4, skin.previewSwatches.size)
            val tokens = skin.visualTokens(UiTextScale.COMFORTABLE.scale)
            assertTrue(tokens.cardRadiusDp in 12f..40f)
            assertTrue(tokens.fontScale in 0.85f..1.20f)
        }
    }

    @Test
    fun themeControllerPersistsSkinAppearanceScaleAndHandedness() {
        PowerFocusThemeController.selectSkin(context, PowerFocusSkins.PineInk.id)
        PowerFocusThemeController.selectAppearance(context, AppearanceMode.DARK)
        PowerFocusThemeController.selectTextScale(context, UiTextScale.COMFORTABLE)
        PowerFocusThemeController.selectHandedness(context, Handedness.LEFT)

        PowerFocusThemeController.resetForTest()
        PowerFocusThemeController.restore(context)

        assertEquals(PowerFocusSkins.PineInk.id, PowerFocusThemeController.curatedSkinId)
        assertEquals(AppearanceMode.DARK, PowerFocusThemeController.appearanceMode)
        assertEquals(UiTextScale.COMFORTABLE, PowerFocusThemeController.textScale)
        assertEquals(Handedness.LEFT, PowerFocusThemeController.handedness)
        assertTrue(PowerFocusThemeController.resolveDarkTheme(systemDark = false))

        PowerFocusThemeController.selectAppearance(context, AppearanceMode.LIGHT)
        assertFalse(PowerFocusThemeController.resolveDarkTheme(systemDark = true))
    }
}
