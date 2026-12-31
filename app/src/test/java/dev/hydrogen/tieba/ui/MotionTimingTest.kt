package dev.hydrogen.tieba.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class MotionTimingTest {
    @Test fun baselineAndRange() {
        val normal = MotionTiming(1f)
        assertEquals(200, normal.duration(HydrogenMotion.TabDuration))
        assertEquals(220, normal.duration(HydrogenMotion.PageDuration))
        assertEquals(120, normal.duration(HydrogenMotion.ExitDuration))
        assertEquals(120, normal.duration(HydrogenMotion.PressDuration))
        assertEquals(2000, MotionTiming(.1f).duration(200))
        assertEquals(100, MotionTiming(2f).duration(200))
        assertEquals(273, MotionTiming(.733f).duration(200))
        assertEquals(6.5f, MotionTiming(.1f).stiffness(650f), .001f)
        assertEquals(2600f, MotionTiming(2f).stiffness(650f), .001f)
    }

    @Test fun invalidSpeedCannotBreakTiming() {
        assertEquals(200, MotionTiming(Float.NaN).duration(200))
        assertEquals(200, MotionTiming(Float.POSITIVE_INFINITY).duration(200))
        assertEquals(2000, MotionTiming(0f).duration(200))
        assertEquals(100, MotionTiming(3f).duration(200))
    }
}
