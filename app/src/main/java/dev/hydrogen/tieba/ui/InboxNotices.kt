package dev.hydrogen.tieba.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.hydrogen.tieba.data.Notice
import dev.hydrogen.tieba.data.NoticeKind
import dev.hydrogen.tieba.data.NoticeParser

internal fun Notice.inboxKey() = "$id:$postId:$time"

@Composable
internal fun InboxNotices(model: TiebaViewModel, kind: NoticeKind, bottomPadding: PaddingValues, modifier: Modifier = Modifier) {
    val state = model.inboxPage(kind)
    val scroll = rememberLazyListState()
    val account = model.account
    LaunchedEffect(account.uid, account.loggedIn, kind) {
        if (account.loggedIn && model.inboxPage(kind) == null) model.loadInbox(kind, refresh = true)
    }
    RefreshableList(state?.refreshing == true, { model.loadInbox(kind, refresh = true) }, hasContent = !state?.items.isNullOrEmpty()) {
        LazyColumn(modifier.fillMaxSize(), state = scroll, contentPadding = tabContentPadding(bottomPadding)) {
            if (!account.loggedIn) {
                item { EmptyState("登录后查看通知", "可查看贴吧的回复、提及和点赞。", action = "登录", onAction = model::login) }
                return@LazyColumn
            }
            items(state?.items.orEmpty(), key = Notice::inboxKey) { notice -> NoticeRow(model, kind, notice) }
            when {
                state == null || (state.loading && state.page == 0) -> item { LoadingRow("正在加载${kind.label}") }
                state.error != null && !state.appendFailed -> item {
                    EmptyState("通知加载失败", state.error, action = "重试", onAction = { model.loadInbox(kind, refresh = true) })
                }
                state.hasMore -> item {
                    PaginationFooter(state.loading && !state.refreshing, state.error, true) { model.loadInbox(kind, refresh = false) }
                }
                state.items.isEmpty() && !state.loading -> item { EmptyState("暂无${kind.label}通知", "有新的互动时会显示在这里。") }
            }
        }
    }
}

@Composable
private fun NoticeRow(model: TiebaViewModel, kind: NoticeKind, notice: Notice) {
    Column(Modifier.fillMaxWidth().navigationBubble().pressableRow(enabled = notice.threadId.isNotBlank()) {
        model.openThread(notice.threadId)
        if (notice.postId.isNotBlank()) model.jumpToPage(1, notice.postId, notice.isFloor)
    }.heightIn(min = LocalTouchTarget.current).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PersonAvatar(notice.person)
            Text(notice.person.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f).padding(start = 10.dp))
            if (notice.time > 0) Text(relativeTime(notice.time), style = MaterialTheme.typography.labelSmall)
        }
        Text(NoticeParser.action(kind), style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        val body = NoticeParser.body(notice, kind, model.account.name)
        if (body.isNotBlank()) Text(body, style = MaterialTheme.typography.bodyLarge)
        if (notice.quote.isNotBlank()) Text("引用：${notice.quote}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        if (notice.title.isNotBlank()) Text(notice.title, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}
