package dev.hydrogen.tieba.ui

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.compositionLocalOf
import dev.hydrogen.tieba.data.normalizedMotionSpeed
import kotlin.math.roundToInt
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.staticCompositionLocalOf
import dev.hydrogen.tieba.ui.theme.HydrogenTokens

internal class MotionTiming(speed: Float) {
    val speed = normalizedMotionSpeed(speed)
    fun duration(ms: Int) = (ms / speed).roundToInt()
    // Spring frequency scales with the square root of stiffness.
    fun stiffness(base: Float) = base * speed * speed
}

internal val LocalMotionTiming = compositionLocalOf { MotionTiming(1f) }
val LocalMotionEnabled = staticCompositionLocalOf { true }
val LocalTouchTarget = staticCompositionLocalOf { HydrogenTokens.minimumTarget }
object HydrogenMotion {
    const val PageDuration=220
    const val TabDuration=200
    const val PressDuration=120
    const val ExitDuration=120
    const val ImageControlsEnterDuration=260
    const val ImageControlsExitDuration=240
    const val ImageZoomDuration=180
    const val ImageZoomStiffness=1200f
    const val VideoControlsEnterDuration=260
    const val VideoControlsExitDuration=240
    val EaseOut = CubicBezierEasing(.23f, 1f, .32f, 1f)
}

internal fun tabFadeTransition(timing: MotionTiming, exitMs: Int = HydrogenMotion.TabDuration): ContentTransform =
    fadeIn(tween(timing.duration(HydrogenMotion.TabDuration), easing = HydrogenMotion.EaseOut)) togetherWith
        fadeOut(tween(timing.duration(exitMs), easing = HydrogenMotion.EaseOut))

// Keep the previous surface under the opening page; reverse the stack on Back.
internal fun pageSlideTransition(direction: Int, timing: MotionTiming): ContentTransform {
    val time = timing.duration(HydrogenMotion.PageDuration)
    val exit = timing.duration(HydrogenMotion.ExitDuration)
    val ease = HydrogenMotion.EaseOut
    val frontIn = fadeIn(tween(time, easing = ease)) +
        slideInHorizontally(tween(time, easing = ease)) { it / 12 }
    val frontOut = fadeOut(tween(exit, easing = ease)) +
        slideOutHorizontally(tween(exit, easing = ease)) { it / 12 }
    val behindIn = scaleIn(tween(time, easing = ease), initialScale = .985f) + fadeIn(tween(time, easing = ease))
    val behindOut = scaleOut(tween(exit, easing = ease), targetScale = .985f) + fadeOut(tween(exit, easing = ease))
    return if (direction > 0) frontIn togetherWith behindOut
        else (behindIn togetherWith frontOut).apply { targetContentZIndex = -1f }
}

// Draw only the visual content smaller, never shrink the pointer or accessibility target.
@Composable
internal fun Modifier.pressFeedback(pressed: Boolean, amount: Float = .94f): Modifier {
    if (!LocalMotionEnabled.current) return this
    val zoom = animateFloatAsState(if (pressed) amount else 1f,
        tween(LocalMotionTiming.current.duration(HydrogenMotion.PressDuration), easing = HydrogenMotion.EaseOut), label = "按压回弹")
    return drawWithContent {
        val factor = zoom.value
        if (factor == 1f) drawContent() else scale(factor) { this@drawWithContent.drawContent() }
    }
}

@Composable
internal fun Modifier.pressMotion(source: MutableInteractionSource, amount: Float = .987f): Modifier {
    if (!LocalMotionEnabled.current) return this
    val pressed by source.collectIsPressedAsState()
    return pressFeedback(pressed, amount)
}

internal fun pageGestureExitTransition(timing: MotionTiming): ContentTransform =
    (fadeIn(tween(timing.duration(HydrogenMotion.ExitDuration))) togetherWith fadeOut(tween(timing.duration(HydrogenMotion.ExitDuration))))
        .apply { targetContentZIndex = -1f }
