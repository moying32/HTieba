package dev.hydrogen.tieba.ui

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.staticCompositionLocalOf
import dev.hydrogen.tieba.ui.theme.HydrogenTokens

val LocalMotionEnabled = staticCompositionLocalOf { true }
val LocalTouchTarget = staticCompositionLocalOf { HydrogenTokens.minimumTarget }
object HydrogenMotion {
    const val PageDuration=220
    const val TabDuration=200
    const val ExitDuration=120
    const val ImageControlsEnterDuration=260
    const val ImageControlsExitDuration=240
    const val ImageZoomDuration=180
    const val ImageZoomStiffness=1200f
    const val VideoControlsEnterDuration=260
    const val VideoControlsExitDuration=240
    val EaseOut = CubicBezierEasing(.23f, 1f, .32f, 1f)
}

internal fun pageSlideTransition(direction: Int): ContentTransform {
    val enterDuration = HydrogenMotion.PageDuration
    val exitDuration = HydrogenMotion.ExitDuration
    return (fadeIn(tween(enterDuration, easing = HydrogenMotion.EaseOut)) +
        slideInHorizontally(tween(enterDuration, easing = HydrogenMotion.EaseOut)) { direction * (it / 18) }) togetherWith
        (fadeOut(tween(exitDuration)) + slideOutHorizontally(tween(exitDuration, easing = HydrogenMotion.EaseOut)) { -direction * (it / 24) })
}

internal fun pageGestureExitTransition(): ContentTransform =
    (fadeIn(tween(HydrogenMotion.ExitDuration)) togetherWith fadeOut(tween(HydrogenMotion.ExitDuration)))
        .apply { targetContentZIndex = -1f }
