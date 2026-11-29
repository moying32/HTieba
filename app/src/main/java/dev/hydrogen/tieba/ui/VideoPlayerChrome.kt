@file:OptIn(ExperimentalLayoutApi::class)

package dev.hydrogen.tieba.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.TrackSelectionOverride
import dev.hydrogen.tieba.data.VideoSource

private val chromeInsets: WindowInsets
    @Composable get() = WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout)

@Composable
internal fun VideoTopBar(
    index: Int, count: Int, source: VideoSource, landscape: Boolean,
    onClose: () -> Unit, onPage: (Int) -> Unit, modifier: Modifier,
) {
    Row(modifier.fillMaxWidth()
        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .85f), Color.Transparent)))
        .windowInsetsPadding(chromeInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
        .padding(horizontal = 8.dp, vertical = if (landscape) 0.dp else 4.dp), verticalAlignment = Alignment.CenterVertically) {
        VideoIcon("关闭视频", Icons.Rounded.Close, onClick = onClose)
        Text(
            when {
                landscape -> source.title
                source.forum.isNotBlank() -> source.forum + "吧"
                else -> ""
            },
            Modifier.weight(1f).padding(start = 4.dp), style = MaterialTheme.typography.labelLarge,
            color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (count > 1) {
            Text("${index + 1} / $count", Modifier.padding(horizontal = 4.dp),
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = Color.White.copy(alpha = .84f), maxLines = 1)
            VideoIcon("上一个视频", if (landscape) Icons.Rounded.KeyboardArrowLeft else Icons.Rounded.KeyboardArrowUp, enabled = index > 0) { onPage(-1) }
            VideoIcon("下一个视频", if (landscape) Icons.Rounded.KeyboardArrowRight else Icons.Rounded.KeyboardArrowDown, enabled = index + 1 < count) { onPage(1) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VideoBottomBar(
    source: VideoSource, landscape: Boolean, playing: Boolean, ended: Boolean, enabled: Boolean,
    muted: Boolean, speed: Float, time: String, total: String,
    onPlayback: () -> Unit, onMute: () -> Unit, onRotate: () -> Unit,
    speedMenu: Boolean, onSpeedMenu: (Boolean) -> Unit, onSpeed: (Float) -> Unit,
    qualityMenu: Boolean, onQualityMenu: (Boolean) -> Unit, qualityChoices: List<VideoQualityChoice>,
    selectedQuality: TrackSelectionOverride?, onQuality: (TrackSelectionOverride?) -> Unit,
    modifier: Modifier, timeline: @Composable () -> Unit,
) {
    val playLabel = if (playing) "暂停" else if (ended) "重新播放" else "播放"
    val playIcon = if (playing) videoPauseIcon else if (ended) Icons.Rounded.Replay else VideoPlayIcon
    val timeStyle = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
    val audio: @Composable () -> Unit = {
        VideoIcon(if (muted) "开启声音" else "静音",
            if (muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
            enabled = enabled, onClick = onMute)
    }
    val settings: @Composable () -> Unit = {
        Box {
            VideoIcon("播放设置", Icons.Rounded.Tune, enabled = enabled) { onSpeedMenu(true) }
            DropdownMenu(expanded = speedMenu, onDismissRequest = { onSpeedMenu(false) }) {
                Text("播放速度", Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                listOf(.5f, 1f, 1.25f, 1.5f, 2f).forEach { rate ->
                    VideoMenuOption(rate.toString().removeSuffix(".0") + "×", speed == rate) { onSpeed(rate) }
                }
                if (qualityChoices.size > 1) {
                    HorizontalDivider()
                    val label = qualityChoices.firstOrNull { it.override == selectedQuality }?.label ?: "自动"
                    DropdownMenuItem(text = { Text("画质 · $label") }, onClick = { onSpeedMenu(false); onQualityMenu(true) })
                }
            }
            DropdownMenu(expanded = qualityMenu, onDismissRequest = { onQualityMenu(false) }) {
                VideoMenuOption("自动画质", selectedQuality == null) { onQuality(null) }
                qualityChoices.forEach { option ->
                    VideoMenuOption(option.label, option.override == selectedQuality) { onQuality(option.override) }
                }
            }
        }
    }
    val fullscreen: @Composable () -> Unit = {
        VideoIcon(if (landscape) "退出全屏" else "全屏播放",
            if (landscape) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen, onClick = onRotate)
    }
    Box(modifier.fillMaxWidth()
        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .88f))))
        .windowInsetsPadding(chromeInsets.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)),
        contentAlignment = Alignment.BottomCenter) {
        Column(Modifier.widthIn(max = 840.dp).fillMaxWidth().padding(horizontal = if (landscape) 6.dp else 14.dp)
            .padding(bottom = if (landscape) 0.dp else 4.dp)) {
            if (!landscape && source.title.isNotBlank()) Text(
                source.title, Modifier.fillMaxWidth(), color = Color.White,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                // Leave room for the scrubber at high font/display scales and in a narrow window.
                val inline = landscape && maxWidth >= 380.dp
                Column {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (inline) VideoIcon(playLabel, playIcon, enabled, onPlayback)
                        Text(time, color = Color.White, style = timeStyle, maxLines = 1)
                        Box(Modifier.weight(1f).padding(horizontal = 8.dp)) { timeline() }
                        Text(total, color = Color.White.copy(alpha = .76f), style = timeStyle, maxLines = 1)
                        if (inline) {
                            audio()
                            settings()
                            fullscreen()
                        }
                    }
                    if (!inline) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        VideoIcon(playLabel, playIcon, enabled, onPlayback)
                        audio()
                        Spacer(Modifier.weight(1f))
                        settings()
                        fullscreen()
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoMenuOption(label: String, checked: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(label) }, onClick = onClick,
        modifier = Modifier.semantics { selected = checked },
        trailingIcon = { if (checked) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.onSurface) })
}

@Composable
private fun VideoIcon(label: String, icon: ImageVector, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.sizeIn(
        minWidth = LocalTouchTarget.current, minHeight = LocalTouchTarget.current,
    )) { Icon(icon, label, Modifier.size(24.dp), tint = Color.White.copy(alpha = if (enabled) 1f else .36f)) }
}

@Composable
internal fun VideoCenterButton(ended: Boolean, landscape: Boolean, modifier: Modifier, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = modifier
        .size(maxOf(if (landscape) 54.dp else 60.dp, LocalTouchTarget.current))
        .background(Color(0xFF181B20).copy(alpha = .86f), CircleShape)
        .border(1.dp, Color.White.copy(alpha = .23f), CircleShape)) {
        Icon(if (ended) Icons.Rounded.Replay else VideoPlayIcon, if (ended) "重新播放" else "播放",
            Modifier.size(if (landscape) 26.dp else 30.dp), tint = Color.White)
    }
}

internal val VideoPlayIcon = playbackSymbol(
    "M7 5.4C7 4.6 7.86 4.1 8.56 4.5L19.1 11.1C19.78 11.52 19.78 12.48 19.1 12.9L8.56 19.5C7.86 19.9 7 19.4 7 18.6Z",
)
private val videoPauseIcon = playbackSymbol(
    "M8 5A1.5 1.5 0 0 0 6.5 6.5V17.5A1.5 1.5 0 0 0 9.5 17.5V6.5A1.5 1.5 0 0 0 8 5Z " +
        "M16 5A1.5 1.5 0 0 0 14.5 6.5V17.5A1.5 1.5 0 0 0 17.5 17.5V6.5A1.5 1.5 0 0 0 16 5Z",
)

private fun playbackSymbol(path: String): ImageVector =
    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(PathParser().parsePathString(path).toNodes(), fill = SolidColor(Color.Black),
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
        .build()

@Composable
internal fun VideoFeedback(label: String, modifier: Modifier) {
    Text(label, modifier.background(Color.Black.copy(alpha = .78f), CircleShape)
        .padding(horizontal = 16.dp, vertical = 9.dp), color = Color.White, style = MaterialTheme.typography.labelLarge)
}

@Composable
internal fun VideoLoading(resolving: Boolean, firstFrame: Boolean, modifier: Modifier) {
    val label = when {
        resolving -> "正在获取视频"
        firstFrame -> "正在缓冲"
        else -> "正在加载视频"
    }
    Row(modifier.background(Color.Black.copy(alpha = .74f), RoundedCornerShape(16.dp))
        .semantics { liveRegion = LiveRegionMode.Polite }
        .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AppCircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
        Text(label, color = Color.White, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun VideoFailure(message: String, modifier: Modifier, onRetry: () -> Unit, onOriginal: (() -> Unit)?) {
    Surface(modifier.padding(24.dp).widthIn(max = 360.dp).semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(18.dp), color = Color(0xFF202124), contentColor = Color.White) {
        Column(Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(message, style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = LocalTouchTarget.current)) { Text("重试") }
            if (onOriginal != null) TextButton(onClick = onOriginal, modifier = Modifier.heightIn(min = LocalTouchTarget.current)) {
                Text("原帖查看")
            }
        }
    }
}
