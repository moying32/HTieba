package dev.hydrogen.tieba.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity

/** Observe, never consume. Distances are physical pixels, independent of app scale. */
internal class NavigationScrollConnection(
    private val hideDistance: Float, private val restoreDistance: Float, private val enabled: Boolean,
) : NestedScrollConnection {
    var visible by mutableStateOf(true)
        private set
    private var distance = 0f

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (enabled && source == NestedScrollSource.UserInput) {
            if (!visible) {
                // Even at a list boundary, pulling down must recover the navigation.
                distance = (distance + available.y).coerceAtLeast(0f)
                if (distance >= restoreDistance) setVisibility(true)
            } else if (available.y > 0f) {
                // Subtract real reversal rather than discarding a whole drag for a 1px wobble.
                distance = (distance - available.y).coerceAtLeast(0f)
            }
        }
        return Offset.Zero
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (enabled && source == NestedScrollSource.UserInput && visible && consumed.y < 0f) {
            distance -= consumed.y
            if (distance >= hideDistance) setVisibility(false)
        }
        return Offset.Zero
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        distance = 0f
        return Velocity.Zero
    }

    private fun setVisibility(value: Boolean) {
        visible = value
        distance = 0f
    }
}
