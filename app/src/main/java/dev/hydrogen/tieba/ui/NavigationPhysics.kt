package dev.hydrogen.tieba.ui

import kotlin.math.abs

internal object NavigationPhysics {
    private const val EdgeResistance = .18f
    private const val LastSlot = 4f
    const val HideDistanceDp = 38f
    const val RestoreDistanceDp = 20f

    fun columns(widthPx: Int, targetPx: Int, fullBarInsetsPx: Int): Int {
        val entries = HomeTab.entries.size
        if (widthPx >= entries * targetPx + fullBarInsetsPx) return entries
        return (widthPx / targetPx.coerceAtLeast(1)).coerceIn(1, entries - 1)
    }

    fun resist(position: Float, lastSlot: Float = LastSlot): Float = when {
        position < 0f -> position * EdgeResistance
        position > lastSlot -> lastSlot + (position - lastSlot) * EdgeResistance
        else -> position
    }

    fun unresist(position: Float, lastSlot: Float = LastSlot): Float = when {
        position < 0f -> position / EdgeResistance
        position > lastSlot -> lastSlot + (position - lastSlot) / EdgeResistance
        else -> position
    }

    // A stationary hold must not inherit a flick. Taper over 40–100ms rather than
    // putting a discontinuity at the last move event (which varies by touch sample rate).
    fun liftVelocity(velocity: Float, lastMove: Long, up: Long): Float {
        val idle = (up - lastMove).coerceAtLeast(0L)
        return velocity * ((100L - idle) / 60f).coerceIn(0f, 1f)
    }

    fun renderedVelocity(position: Float, velocity: Float, lastSlot: Float = LastSlot): Float =
        if (position < 0f || position > lastSlot) velocity * EdgeResistance else velocity

    fun labelCoverage(position: Float, slot: Int) = abs(position - slot).coerceIn(0f, 1f)

    fun configuredDestination(position: Float, velocity: Float, tabs: List<HomeTab>, origin: HomeTab): HomeTab {
        val projected = (position + (velocity * .06f).coerceIn(-.35f, .35f)).coerceIn(0f, tabs.lastIndex.toFloat())
        return tabs.withIndex().filter { it.value != HomeTab.Compose }
            .minWithOrNull(compareBy<IndexedValue<HomeTab>> { abs(it.index - projected) }.thenBy { it.value != origin })?.value ?: origin
    }

    // The middle plus is an action, never a drag destination. Near its centre,
    // settle back towards the starting side unless the user has crossed decisively.
    fun destination(position: Float, velocity: Float, origin: HomeTab): HomeTab {
        val projected = (position + (velocity * .06f).coerceIn(-.35f, .35f)).coerceIn(0f, LastSlot)
        val middle = HomeTab.Compose.ordinal.toFloat()
        return when {
            projected <= .5f -> HomeTab.Feed
            projected >= 3.5f -> HomeTab.Profile
            projected < middle - .10f -> HomeTab.Browse
            projected > middle + .10f -> HomeTab.Messages
            origin.ordinal < middle -> HomeTab.Browse
            else -> HomeTab.Messages
        }
    }
}
