@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.hydrogen.tieba.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color
import android.provider.Settings
import android.view.Window
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.ui.DefaultTimeBar
import androidx.media3.ui.TimeBar
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun VideoTimeline(
    player: Player?, playing: Boolean, position: Long, duration: Long, enabled: Boolean, modifier: Modifier,
    onFocus: (Boolean) -> Unit, onStart: (Long) -> Unit, onMove: (Long) -> Unit, onStop: (Long, Boolean) -> Unit,
) {
    val focus = rememberUpdatedState(onFocus)
    val start = rememberUpdatedState(onStart)
    val move = rememberUpdatedState(onMove)
    val stop = rememberUpdatedState(onStop)
    val viewRef = remember { TimelineViewRef() }
    AndroidView(
        factory = { context -> DefaultTimeBar(context).apply {
            viewRef.view = this
            setPlayedColor(Color.WHITE)
            setScrubberColor(Color.WHITE)
            setBufferedColor(0x90FFFFFF.toInt())
            setUnplayedColor(0x36FFFFFF)
            setOnFocusChangeListener { _, hasFocus -> focus.value(hasFocus) }
            addListener(object : TimeBar.OnScrubListener {
                override fun onScrubStart(timeBar: TimeBar, position: Long) = start.value(position)
                override fun onScrubMove(timeBar: TimeBar, position: Long) = move.value(position)
                override fun onScrubStop(timeBar: TimeBar, position: Long, canceled: Boolean) = stop.value(position, canceled)
            })
        } },
        modifier = modifier.height(maxOf(48.dp, LocalTouchTarget.current)),
        onRelease = { if (viewRef.view === it) viewRef.view = null; focus.value(false) },
        update = { bar ->
            bar.setDuration(if (duration > 0) duration else C.TIME_UNSET)
            bar.isEnabled = enabled
            bar.setPosition(position)
            bar.setBufferedPosition(player?.bufferedPosition ?: 0L)
        },
    )
    LaunchedEffect(player, playing) {
        while (player != null && playing) {
            val bar = viewRef.view
            bar?.setPosition(player.currentPosition)
            bar?.setBufferedPosition(player.bufferedPosition)
            delay((bar?.preferredUpdateDelay ?: 100L).coerceIn(24L, 100L))
        }
    }
}

private class TimelineViewRef(var view: DefaultTimeBar? = null)

internal data class VideoQualityChoice(val label: String, val override: TrackSelectionOverride)

internal fun Tracks.videoQualityChoices(): List<VideoQualityChoice> = groups.flatMap { group ->
    if (group.type != C.TRACK_TYPE_VIDEO) emptyList() else (0 until group.length).mapNotNull { index ->
        val format = group.getTrackFormat(index)
        val resolution = if (format.width > 0) minOf(format.width, format.height) else format.height
        if (!group.isTrackSupported(index) || resolution <= 0) null else resolution to
            VideoQualityChoice("${resolution}p", TrackSelectionOverride(group.mediaTrackGroup, index))
    }
}.sortedByDescending { it.first }.distinctBy { it.first }.map { it.second }

internal fun Context.mediaActivity(): Activity? {
    var current = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        val parent = current.baseContext
        if (parent === current) break
        current = parent
    }
    return null
}

internal class VideoOrientation(private val activity: Activity) {
    private val originalRequest = activity.requestedOrientation
    private val originalScreen = activity.resources.configuration.orientation
    private var changed = false

    fun request(orientation: Int) {
        changed = true
        activity.requestedOrientation = orientation
    }

    fun restore() {
        if (!changed || activity.isFinishing || activity.isDestroyed) return
        if (activity.resources.configuration.orientation == originalScreen) {
            activity.requestedOrientation = originalRequest
            return
        }
        // Rotation-locked devices can treat the forced video rotation as the current user
        // rotation. Restore the starting direction before releasing the orientation request.
        val restoreDirection = if (originalScreen == Configuration.ORIENTATION_LANDSCAPE) {
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        activity.requestedOrientation = restoreDirection
        val decor = activity.window.decorView
        decor.postDelayed({
            if (!activity.isFinishing && !activity.isDestroyed && activity.requestedOrientation == restoreDirection) {
                activity.requestedOrientation = originalRequest
            }
        }, 500L)
    }
}

internal fun Window?.videoBrightness(context: Context): Float =
    this?.attributes?.screenBrightness?.takeIf { it >= 0f }
        ?: (Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f).coerceIn(0f, 1f)

private enum class VideoDrag { Seek, Brightness, Volume }

@Composable
internal fun Modifier.videoDragInput(
    enabled: Boolean, pageSwipe: Boolean, onStart: () -> Unit, duration: () -> Long, position: () -> Long,
    readBrightness: () -> Float, writeBrightness: (Float) -> Unit, readVolume: () -> Float, writeVolume: (Float) -> Unit,
    onPreview: (String) -> Unit, onFinish: (Long?) -> Unit,
): Modifier {
    val callbacks by rememberUpdatedState(VideoDragCallbacks(
        onStart, duration, position, readBrightness, writeBrightness, readVolume, writeVolume, onPreview, onFinish,
    ))
    if (!enabled) return this
    return pointerInput(pageSwipe) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val edge = 28.dp.toPx()
            if (down.position.x < edge || down.position.x > size.width - edge ||
                down.position.y < edge || down.position.y > size.height - edge) return@awaitEachGesture
            var axis: VideoDrag? = null
            var delta = Offset.Zero
            val trigger = awaitTouchSlopOrCancellation(down.id) { change, movement ->
                axis = if (abs(movement.x) > abs(movement.y)) {
                    if (callbacks.duration() > 0) VideoDrag.Seek else null
                } else {
                    val fraction = down.position.x / size.width
                    when {
                        pageSwipe && fraction in 0.25f..0.75f -> null
                        fraction < .5f -> VideoDrag.Brightness
                        else -> VideoDrag.Volume
                    }
                }
                if (axis != null) {
                    delta = movement
                    change.consume()
                }
            } ?: return@awaitEachGesture
            val direction = axis ?: return@awaitEachGesture
            val length = callbacks.duration()
            val startTime = callbacks.position()
            val startLevel = when (direction) {
                VideoDrag.Seek -> 0f
                VideoDrag.Brightness -> callbacks.readBrightness()
                VideoDrag.Volume -> callbacks.readVolume()
            }
            callbacks.onStart()
            var target: Long? = null
            var committed = false
            try {
                while (true) {
                    when (direction) {
                        VideoDrag.Seek -> {
                            val range = (length / 3).coerceIn(5_000L, 90_000L)
                            target = (startTime + (delta.x / size.width * range).toLong()).coerceIn(0L, length)
                            callbacks.onPreview(videoTime(target))
                        }
                        VideoDrag.Brightness, VideoDrag.Volume -> {
                            val value = (startLevel - delta.y / (size.height * .65f)).coerceIn(0f, 1f)
                            val label = if (direction == VideoDrag.Brightness) {
                                callbacks.writeBrightness(value.coerceAtLeast(.03f)); "亮度"
                            } else {
                                callbacks.writeVolume(value); "视频音量"
                            }
                            callbacks.onPreview("$label ${(value * 100).roundToInt()}%")
                        }
                    }
                    val event = awaitPointerEvent()
                    if (event.changes.any { it.id != trigger.id && it.pressed }) break
                    val change = event.changes.firstOrNull { it.id == trigger.id } ?: break
                    if (change.isConsumed) break
                    if (!change.pressed) { committed = true; break }
                    delta += change.position - change.previousPosition
                    change.consume()
                }
            } finally {
                callbacks.onFinish(target.takeIf { committed })
            }
        }
    }
}

private data class VideoDragCallbacks(
    val onStart: () -> Unit, val duration: () -> Long, val position: () -> Long,
    val readBrightness: () -> Float, val writeBrightness: (Float) -> Unit,
    val readVolume: () -> Float, val writeVolume: (Float) -> Unit,
    val onPreview: (String) -> Unit, val onFinish: (Long?) -> Unit,
)
