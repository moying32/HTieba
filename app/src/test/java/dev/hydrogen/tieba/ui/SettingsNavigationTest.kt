package dev.hydrogen.tieba.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsNavigationTest {
    @Test fun restoreThreadPositionOnlyForOriginalAccount() {
        val task = TaskCheckpoint("42", HomeTab.Profile, "123", "456", 4, 318, true, dev.hydrogen.tieba.data.ReplySort.Descending)
        assertEquals(task, TaskCheckpoint.decode(task.encode()))
        assertEquals(task.copy(offset = -318), TaskCheckpoint.decode(task.copy(offset = -318).encode()))
        assertEquals(true, task.matches("42"))
        assertEquals(false, task.matches("43"))
        assertEquals(false, task.matches(""))
        assertEquals(null, TaskCheckpoint.decode(task.copy(page = -1).encode()))
        assertEquals(null, TaskCheckpoint.decode(task.copy(thread = "invalid").encode()))
        assertEquals(null, TaskCheckpoint.decode(task.copy(publishing = true).encode()))
        assertEquals(null, TaskCheckpoint.decode("{}"))
    }

    @Test fun restoringAPostDoesNotAddANotificationMarker() {
        val state = ReadingState("123", restoredPostId = "456", restoreOffset = -395)
        val keys = ThreadRows.keys("111", listOf("455", "456"), true, false, false, false)
        assertEquals(3, ThreadRows.position(keys, state.restoredPostId, false))
        assertEquals("", state.targetPostId)
    }

    @Test fun restorePublishRouteWithoutSerializingContent() {
        val task = TaskCheckpoint("guest", HomeTab.Feed, publishing = true)
        assertEquals(task, TaskCheckpoint.decode(task.encode()))
        assertEquals(true, task.matches(""))
        assertEquals(false, task.matches("42"))
    }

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

    @Test fun readingBackupReturnsToReadingAndMedia() {
        assertEquals("backups", settingsParent("backup-reading"))
        assertEquals("media", settingsParent("reading-backup"))
        assertEquals(1, settingsDirection("media", "reading-backup"))
        assertEquals(-1, settingsDirection("reading-backup", "media"))
    }

    @Test fun everySettingsBranchReversesOnReturn() {
        val paths = listOf(
            listOf(null, "appearance", "themes", "guide"),
            listOf(null, "size", "fonts"),
            listOf(null, "media", "filters"), listOf(null, "media", "downloads"), listOf(null, "backups", "backup-reading"),
            listOf(null, "interaction"), listOf(null, "account"), listOf(null, "about"), listOf(null, "support"),
            listOf(null, "updates"),
        )
        paths.forEach { path -> path.zipWithNext().forEach { (parent, child) ->
            assertEquals(1, settingsDirection(parent, child))
            assertEquals(-1, settingsDirection(child, parent))
        } }
    }
}
