package dev.hydrogen.tieba.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import dev.hydrogen.tieba.data.ContentPart
import dev.hydrogen.tieba.data.GlassPalette
import dev.hydrogen.tieba.data.IdentitySurface
import dev.hydrogen.tieba.data.Person
import dev.hydrogen.tieba.data.UserBadge
import dev.hydrogen.tieba.data.VisualStyle
import dev.hydrogen.tieba.ui.theme.customColorScheme
import org.junit.Assert.*
import org.junit.Test

class ThreadPresentationTest {
    @Test fun rootAndSortingPrecedeRepliesWithoutReorderingReplies() {
        val keys = ThreadRows.keys("1", listOf("9", "2"), true, false, false, false)
        assertEquals(listOf("post:1", ThreadRows.Sort, "post:9", "post:2", ThreadRows.Footer), keys)
        assertEquals(3, ThreadRows.position(keys, "2", false))
        val withNotice = ThreadRows.keys("1", listOf("9", "2", "25"), true, true, false, true)
        assertEquals("post:2", withNotice[ThreadRows.position(withNotice, "2", false)!!])
        assertEquals(ThreadRows.Earlier, withNotice[ThreadRows.position(withNotice, "", true)!!])
        assertNull(ThreadRows.position(keys, "missing", false))
    }

    @Test fun missingRootDoesNotPromoteReplyAndEmptyHasUniqueStates() {
        assertEquals(listOf(ThreadRows.Heading, ThreadRows.Sort, "post:2", ThreadRows.Footer),
            ThreadRows.keys(null, listOf("2"), true, false, false, false))
        assertEquals(listOf(ThreadRows.Loading), ThreadRows.keys(null, emptyList(), false, false, true, false))
        assertEquals(listOf(ThreadRows.Heading, ThreadRows.Empty), ThreadRows.keys(null, emptyList(), true, false, false, false))
    }

    @Test fun pollAppearsOnceAfterRootOrFallbackHeadingBeforeReplies() {
        val withRoot = ThreadRows.keys("1", listOf("2"), hasTitle = true, hasRefreshError = false,
            loading = false, canLoadEarlier = false, hasPoll = true)
        assertEquals(listOf("post:1", ThreadRows.Poll, ThreadRows.Sort, "post:2", ThreadRows.Footer), withRoot)
        assertEquals(3, ThreadRows.position(withRoot, "2", false))

        val withoutRoot = ThreadRows.keys(null, listOf("2"), hasTitle = true, hasRefreshError = false,
            loading = false, canLoadEarlier = false, hasPoll = true)
        assertEquals(listOf(ThreadRows.Heading, ThreadRows.Poll, ThreadRows.Sort, "post:2", ThreadRows.Footer), withoutRoot)
    }

    @Test fun postIdentityPrioritizesRealRolesAndHonorsBadgePreferences() {
        val person = Person(role = "吧务", levelName = "常驻吧友", badges = listOf(
            UserBadge("隐藏", "", surfaces = setOf(IdentitySurface.Feed)), UserBadge("贡献者", "")))
        assertEquals(listOf("楼主", "吧务"), detailIdentities(person, true, true).visible)
        assertEquals(listOf("楼主", "吧务", "常驻吧友", "贡献者"), detailIdentities(person, true, true).all)
        assertEquals(listOf("吧务", "常驻吧友"), detailIdentities(person, false, false).all)
        assertTrue(detailIdentities(Person(), false, true).visible.isEmpty())
    }

    @Test fun thumbnailBoundsExtremeRatiosAndDoesNotCallVideoAnImage() {
        assertEquals(.75f, previewRatio(.1f), 0f)
        assertEquals(2f, previewRatio(30f), 0f)
        assertEquals(1.33f, previewRatio(1.33f), 0f)
        listOf(Float.NaN, Float.POSITIVE_INFINITY, 0f, -1f).forEach { assertEquals(1f, previewRatio(it), 0f) }
        assertFalse(ContentPart(image = "poster.jpg", isVideo = true).isPostThumbnail())
        assertEquals("GIF", thumbnailLabel(ContentPart(image = "a.GiF?width=900")))
        assertEquals("长图", thumbnailLabel(ContentPart(image = "a.jpg", ratio = .1f)))
        assertNull(thumbnailLabel(ContentPart(image = "a.jpg", ratio = .75f)))
    }

    @Test fun readingInkAndBadgeInkContrastWithActualSolidSurfaces() {
        fun assertContrast(ink: Color, bg: Color, minimum: Float) {
            val a = ink.luminance(); val b = bg.luminance()
            assertTrue((maxOf(a, b) + .05f) / (minOf(a, b) + .05f) >= minimum)
        }
        for (style in VisualStyle.entries) for (dark in listOf(true, false)) for (palette in GlassPalette.entries) {
            for (accent in listOf(Color.Black, Color.White, Color(0xFF009FFF))) {
                val c = customColorScheme(accent, dark, style, palette)
                assertContrast(c.onBackground, c.background, 4.5f)
                assertContrast(c.onSurfaceVariant, c.background, 4.5f)
                assertContrast(c.onSurfaceVariant, c.surface, 4.5f)
                assertContrast(c.primary, c.background, 4.5f)
                assertContrast(c.onPrimaryContainer, c.surfaceContainerHigh, 4.5f)
                assertContrast(c.onPrimary, c.primary, 4.5f)
            }
        }
    }
}
