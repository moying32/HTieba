package dev.hydrogen.tieba.ui

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection

internal fun tabDirection(from: String, to: String, order: List<HomeTab> = HomeTab.entries): Int {
    fun index(route: String) = order.indexOfFirst { it != HomeTab.Compose && route == "tab:${it.name}" }
    val start = index(from)
    val end = index(to)
    return if (start < 0 || end < 0) 0 else end.compareTo(start)
}

// Keep travel off layout and avoid an additional full-screen gradient pass.
@Composable
internal fun AnimatedContentScope.tabTravel(direction: Int): Modifier {
    if (direction == 0) return Modifier
    // On a rapid three-tab switch an already-exiting page must not reverse when
    // the next pair changes direction. A page caught on re-entry starts a new phase.
    val phaseDirection = remember(transition.targetState) { direction }
    val timing = LocalMotionTiming.current
    val travel by transition.animateFloat(
        transitionSpec = { tween(timing.duration(HydrogenMotion.TabDuration), easing = HydrogenMotion.EaseOut) }, label = "栏目位移"
    ) { state -> when (state) {
        EnterExitState.PreEnter -> phaseDirection * .028f
        EnterExitState.Visible -> 0f
        EnterExitState.PostExit -> -phaseDirection * .028f
    } }
    val physicalDirection = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    return Modifier.graphicsLayer {
        translationX = size.width * travel * physicalDirection
    }
}
