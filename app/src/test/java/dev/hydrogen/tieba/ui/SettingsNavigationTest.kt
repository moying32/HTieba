package dev.hydrogen.tieba.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsNavigationTest {
    @Test fun navigationFadePreservesTheOldLookUntilCustomized() {
        val transparency = resolveNavigationFadeTransparency(.30f, null)
        assertEquals(.305f, transparency, .0001f)
        assertEquals(.695f, navigationFadeOpacity(true, transparency), .0001f)
    }

    @Test fun navigationFadeOverrideIsIndependentAndTurningOffDoesNotChangeIt() {
        val first = resolveNavigationFadeTransparency(.2f, .7f)
        val second = resolveNavigationFadeTransparency(.9f, .7f)
        assertEquals(first, second, 0f)
        assertEquals(0f, navigationFadeOpacity(false, second), 0f)
        assertEquals(.3f, navigationFadeOpacity(true, second), .0001f)
        assertEquals(0f, navigationFadeOpacity(true, 1f), 0f)
        assertEquals(1f, navigationFadeOpacity(true, 0f), 0f)
    }

    @Test fun everySettingsBranchReversesOnReturn() {
        val paths = listOf(
            listOf(null, "appearance", "themes", "guide"),
            listOf(null, "size", "fonts"),
            listOf(null, "media", "filters"),
            listOf(null, "interaction"), listOf(null, "account"), listOf(null, "about", "about-updates"),
            listOf(null, "updates"),
        )
        paths.forEach { path -> path.zipWithNext().forEach { (parent, child) ->
            assertEquals(1, settingsDirection(parent, child))
            assertEquals(-1, settingsDirection(child, parent))
        } }
    }
}
