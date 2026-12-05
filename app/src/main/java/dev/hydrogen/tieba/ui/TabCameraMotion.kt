package dev.hydrogen.tieba.ui

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection

private val tabRoutes = HomeTab.entries.filter { it != HomeTab.Compose }.map { "tab:${it.name}" }

internal fun tabDirection(from: String, to: String): Int {
    val start = tabRoutes.indexOf(from)
    val end = tabRoutes.indexOf(to)
    return if (start < 0 || end < 0) 0 else end.compareTo(start)
}

/** Keep the page slide off layout; both travel and vignette share the existing transition clock. */
@Composable
internal fun AnimatedContentScope.cameraMaterial(direction: Int, canvas: Color): Modifier {
    if (direction == 0) return Modifier
    // On a rapid three-tab switch an already-exiting page must not reverse when
    // the next pair changes direction. A page caught on re-entry starts a new phase.
    val phaseDirection = remember(transition.targetState) { direction }
    val travel by transition.animateFloat(
        transitionSpec = { tween(HydrogenMotion.TabDuration, easing = HydrogenMotion.EaseOut) }, label = "栏目位移"
    ) { state -> when (state) {
        EnterExitState.PreEnter -> phaseDirection * .1f
        EnterExitState.Visible -> 0f
        EnterExitState.PostExit -> -phaseDirection * .1f
    } }
    val visibility by transition.animateFloat(
        transitionSpec = { tween(HydrogenMotion.TabDuration, easing = HydrogenMotion.EaseOut) }, label = "页面渐晕"
    ) { state -> if (state == EnterExitState.Visible) 1f else 0f }
    val physicalDirection = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    return Modifier.graphicsLayer {
        translationX = size.width * travel * physicalDirection
    }.drawWithCache {
        val vignette = Brush.radialGradient(listOf(Color.Transparent, canvas),
            center = Offset(size.width / 2, size.height / 2), radius = maxOf(size.width, size.height) * .65f)
        onDrawWithContent {
            drawContent()
            val amount = (1f - visibility) * .38f
            if (amount > .001f) drawRect(vignette, alpha = amount)
        }
    }
}
