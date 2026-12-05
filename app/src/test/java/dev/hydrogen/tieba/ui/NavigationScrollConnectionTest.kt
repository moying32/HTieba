package dev.hydrogen.tieba.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class NavigationScrollConnectionTest {
    private fun bar(enabled: Boolean = true) = NavigationScrollConnection(38f, 20f, enabled)
    private fun NavigationScrollConnection.drag(y: Float, consumed: Float = y,
        source: NestedScrollSource = NestedScrollSource.UserInput) {
        assertEquals(Offset.Zero, onPreScroll(Offset(0f, y), source))
        assertEquals(Offset.Zero, onPostScroll(Offset(0f, consumed), Offset(0f, y - consumed), source))
    }

    @Test fun aSmallReversalSubtractsTravelInEitherDirection() {
        val bar = bar()
        bar.drag(-37f); bar.drag(2f); bar.drag(-2f)
        assertTrue(bar.visible)
        bar.drag(-1f)
        assertFalse(bar.visible)
        bar.drag(18f, 0f); bar.drag(-2f, 0f); bar.drag(3f, 0f)
        assertFalse(bar.visible)
        bar.drag(1f, 0f)
        assertTrue(bar.visible)
    }

    @Test fun inertialAndUnconsumedMovementCannotHideNavigation() {
        val bar = bar()
        bar.drag(-120f, 0f)
        bar.drag(-100f, source = NestedScrollSource.SideEffect)
        bar.drag(-80f, -37f)
        assertTrue(bar.visible)
        bar.drag(-1f)
        bar.drag(50f, source = NestedScrollSource.SideEffect)
        assertFalse(bar.visible)
        bar.drag(20f, 0f)
        assertTrue(bar.visible)
    }

    @Test fun releasingBetweenDragsDoesNotAccumulateOrChangeTheChildVelocity() = runBlocking {
        val bar = bar()
        bar.drag(-30f)
        assertEquals(Velocity.Zero, bar.onPreFling(Velocity(0f, -1000f)))
        bar.drag(-30f)
        assertTrue(bar.visible)
    }

    @Test fun fullReversalRestartsThresholdAndDisabledNavigationStaysVisible() {
        val bar = bar()
        bar.drag(-15f); bar.drag(20f); bar.drag(-37f)
        assertTrue(bar.visible)
        bar.drag(-1f)
        assertFalse(bar.visible)
        val pinned = bar(false)
        pinned.drag(-1000f)
        assertTrue(pinned.visible)
    }
}
