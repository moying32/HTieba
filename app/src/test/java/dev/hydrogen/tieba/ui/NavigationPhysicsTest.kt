package dev.hydrogen.tieba.ui

import org.junit.Assert.*
import org.junit.Test

class NavigationPhysicsTest {
    @Test fun navigationOnlyUsesFiveColumnsWhenTargetsAndInsetsFit() {
        val target = 168
        val insets = 110
        assertEquals(5, NavigationPhysics.columns(5 * target + insets, target, insets))
        assertEquals(4, NavigationPhysics.columns(5 * target + insets - 1, target, insets))
    }

    @Test fun compactNavigationDropsColumnsBeforeTargetsBecomeTooNarrow() {
        val target = 168
        for (columns in 2..4) {
            assertEquals(columns, NavigationPhysics.columns(columns * target, target, 110))
            assertEquals(columns - 1, NavigationPhysics.columns(columns * target - 1, target, 110))
        }
    }

    @Test fun dragNeverTriggersThePublishAction() {
        for (origin in HomeTab.entries) for (step in -100..500) for (speed in listOf(-15f, 0f, 15f))
            assertNotEquals(HomeTab.Compose, NavigationPhysics.destination(step / 100f, speed, origin))
    }

    @Test fun endpointsAndReversedFlicksSettleToReachableTabs() {
        assertEquals(HomeTab.Feed, NavigationPhysics.destination(-1f, -15f, HomeTab.Browse))
        assertEquals(HomeTab.Profile, NavigationPhysics.destination(5f, 15f, HomeTab.Browse))
        assertEquals(HomeTab.Browse, NavigationPhysics.destination(2f, -10f, HomeTab.Browse))
        assertEquals(HomeTab.Messages, NavigationPhysics.destination(2f, 10f, HomeTab.Browse))
    }

    @Test fun stoppedDragDoesNotInheritItsPreviousFlickWhenReleased() {
        for ((origin, speed) in listOf(HomeTab.Browse to 6f, HomeTab.Messages to -6f)) {
            assertEquals(speed, NavigationPhysics.liftVelocity(speed, 1000, 1020), .001f)
            assertEquals(speed / 2, NavigationPhysics.liftVelocity(speed, 1000, 1070), .001f)
            val settled = NavigationPhysics.liftVelocity(speed, 1000, 1500)
            assertEquals(0f, settled, .001f)
            assertEquals(origin, NavigationPhysics.destination(2f, settled, origin))
        }
    }

    @Test fun restingOnPublishKeepsTheStartingSideButCrossingStillNavigates() {
        for (position in listOf(1.91f, 2f, 2.09f)) {
            assertEquals(HomeTab.Browse, NavigationPhysics.destination(position, 0f, HomeTab.Browse))
            assertEquals(HomeTab.Messages, NavigationPhysics.destination(position, 0f, HomeTab.Messages))
        }
        assertEquals(HomeTab.Browse, NavigationPhysics.destination(1.89f, 0f, HomeTab.Messages))
        assertEquals(HomeTab.Messages, NavigationPhysics.destination(2.11f, 0f, HomeTab.Browse))
        assertEquals(HomeTab.Browse, NavigationPhysics.destination(2f, -10f, HomeTab.Messages))
    }

    @Test fun directionUsesTheConfiguredVisibleDestinations() {
        val order = listOf(HomeTab.Profile, HomeTab.Compose, HomeTab.Feed)
        assertEquals(1, tabDirection("tab:Profile", "tab:Feed", order))
        assertEquals(-1, tabDirection("tab:Feed", "tab:Profile", order))
        assertEquals(0, tabDirection("tab:Messages", "tab:Profile", order))
        assertEquals(0, tabDirection("tab:Compose", "tab:Feed", order))
        assertEquals(0, tabDirection("tab:Feed", "tab:Profile", emptyList()))
    }

    @Test fun tabMotionOnlyHasADirectionBetweenDifferentRootTabs() {
        assertEquals(1, tabDirection("tab:Browse", "tab:Profile"))
        assertEquals(-1, tabDirection("tab:Profile", "tab:Messages"))
        assertEquals(0, tabDirection("tab:Feed", "tab:Feed"))
        assertEquals(0, tabDirection("panel:9", "tab:Messages"))
        assertEquals(0, tabDirection("tab:Feed", "tab:Compose"))
    }

    @Test fun edgeResistancePreservesDirectTrackingInsideTheBar() {
        assertEquals(2.25f, NavigationPhysics.resist(2.25f), .001f)
        assertTrue(NavigationPhysics.resist(-1f) in -1f..0f)
        assertTrue(NavigationPhysics.resist(5f) in 4f..5f)
    }
    @Test fun grabbingAnOverscrolledLensStartsAtItsRenderedPosition() {
        for (position in listOf(-2f, -.5f, 0f, 1.5f, 4f, 4.75f, 6f)) {
            val rendered = NavigationPhysics.resist(position)
            assertEquals(position, NavigationPhysics.unresist(rendered), .001f)
            assertEquals(rendered, NavigationPhysics.resist(NavigationPhysics.unresist(rendered)), .001f)
        }
        assertEquals(2.7f, NavigationPhysics.renderedVelocity(4.75f, 15f), .001f)
        assertEquals(-2.7f, NavigationPhysics.renderedVelocity(-.5f, -15f), .001f)
        assertEquals(12f, NavigationPhysics.renderedVelocity(2f, 12f), .001f)
    }

    @Test fun theLabelBackingFadesWithTheLensRatherThanJumpingOnSelection() {
        assertEquals(0f, NavigationPhysics.labelCoverage(1f, 1), .001f)
        assertEquals(.25f, NavigationPhysics.labelCoverage(1.25f, 1), .001f)
        assertEquals(.75f, NavigationPhysics.labelCoverage(1.25f, 2), .001f)
        assertEquals(1f, NavigationPhysics.labelCoverage(1.25f, 4), .001f)
    }
}
