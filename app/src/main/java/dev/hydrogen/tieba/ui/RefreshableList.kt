package dev.hydrogen.tieba.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import dev.hydrogen.tieba.ui.theme.HydrogenTokens as Design

/** Native nested scrolling: a pull is consumed only after the child reaches its top. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RefreshableList(refreshing: Boolean, onRefresh: () -> Unit, hasContent: Boolean = true, content: @Composable BoxScope.() -> Unit) {
    val state = rememberPullToRefreshState()
    val showRefresh = refreshing && hasContent
    PullToRefreshBox(
        isRefreshing = showRefresh,
        onRefresh = { if (!refreshing) onRefresh() },
        state = state,
        indicator = {
            // An empty list already owns its loading row. Keep pull feedback when idle,
            // but never display another spinner over that initial loading state.
            if (showRefresh && !LocalMotionEnabled.current) {
                Surface(Modifier.align(Alignment.TopCenter).padding(top = Design.space4), shape = Design.pill,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Text("正在刷新", Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                        .padding(horizontal = Design.space12, vertical = Design.space4), style = MaterialTheme.typography.labelMedium)
                }
            } else if (hasContent || !refreshing) PullToRefreshDefaults.Indicator(
                state = state, isRefreshing = showRefresh, modifier = Modifier.align(Alignment.TopCenter))
        },
        modifier = Modifier.fillMaxSize(),
        content = content,
    )
}

@Composable
fun RefreshFailure(message: String, enabled: Boolean = true, onRetry: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = Design.pageInset, vertical = Design.space4)) {
        // Leave room for a useful line of text and the button at the user's actual font size.
        val textSize = MaterialTheme.typography.bodySmall.fontSize
        val minInline = with(LocalDensity.current) { (textSize.value * 16).sp.toDp() } + LocalTouchTarget.current * 2
        val detail = message.ifBlank { "请检查网络后重试。" }
        @Composable fun Message(modifier: Modifier = Modifier) {
            Text("更新失败，已保留当前内容。$detail", modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        @Composable fun Retry() = BubbleTextButton(onClick = onRetry, enabled = enabled) { Text("重试刷新") }
        if (maxWidth >= minInline) Row(verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Design.space8)) { Message(Modifier.weight(1f)); Retry() }
        else Column { Message(); Retry() }
    }
}
