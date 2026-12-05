package dev.hydrogen.tieba.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageGestureNavigationTest {
    @Test fun firstPinchAtFitDoesNotChangeParentInputChain() {
        val pinch = ImageGestureNavigation.onDown(zoomed = false)
        assertTrue(pinch.allowsNavigation(zoomed = false))
        assertTrue(pinch.allowsNavigation(zoomed = true))
        assertFalse(ImageGestureNavigation.Idle.allowsNavigation(zoomed = true))
    }

    @Test fun pinchBackToFitDoesNotEnableParentInputBeforeRelease() {
        val pinch = ImageGestureNavigation.onDown(zoomed = true)
        assertFalse(pinch.allowsNavigation(zoomed = true))
        assertFalse(pinch.allowsNavigation(zoomed = false))
        assertTrue(ImageGestureNavigation.Idle.allowsNavigation(zoomed = false))
    }
}
