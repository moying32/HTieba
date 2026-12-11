package dev.hydrogen.tieba.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import dev.hydrogen.tieba.data.*
import dev.hydrogen.tieba.ui.theme.HydrogenTokens as Design
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Retained by the navigation entry while a post from this list is open. */
internal class ForumExtrasSession(val forum: ForumInfo, val section: ForumSection?, val owner: String?) {
    val scroll = LazyListState()
    var threads by mutableStateOf(emptyList<ThreadItem>())
        private set
    var broadcasts by mutableStateOf(emptyList<ForumBroadcast>())
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var more by mutableStateOf(true)
        private set
    var started by mutableStateOf(false)
        private set
    private var page = 1
    private var before = 0L

    suspend fun load(model: TiebaViewModel) {
        if (busy || !more || (section == null && owner == null)) return
        busy = true
        error = null
        try {
            if (section != null) {
                val result = model.forumSectionPage(forum.id, forum.name, section, page)
                threads = threads.appendUnique(result.threads, ThreadItem::id)
                more = result.hasMore && page < Int.MAX_VALUE
                if (more) page++
            } else if (owner != null) {
                val result = model.forumBroadcasts(forum.id, owner, before)
                val merged = broadcasts.appendUnique(result.posts) { it.id.toString() }
                more = result.nextBefore != null && merged !== broadcasts
                broadcasts = merged
                if (more) before = requireNotNull(result.nextBefore)
            }
            started = true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message?.takeIf { it.any { char -> char.code > 127 } }?.take(180) ?: "连接没有完成，请重试"
        } finally {
            busy = false
        }
    }
}

@Composable
internal fun ForumExtrasList(model: TiebaViewModel, session: ForumExtrasSession, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val load = { scope.launch { session.load(model) }; Unit }
    LaunchedEffect(session) {
        if (!session.started && session.error == null) session.load(model)
    }
    Column(Modifier.fillMaxWidth().fillMaxHeight(.78f)) {
        ScreenHeading(session.section?.name ?: "吧广播", onBack)
        if (session.section == null && session.owner == null) {
            EmptyState("登录后查看吧广播", "百度要求使用贴吧账号读取广播。", action = "登录", onAction = model::login)
        } else LazyColumn(Modifier.weight(1f).navigationBarsPadding(), state = session.scroll, contentPadding = PaddingValues(Design.pageInset),
            verticalArrangement = Arrangement.spacedBy(Design.space8)) {
            items(session.threads, key = { "thread:${it.id}" }) { thread ->
                BubbleTextButton(onClick = { model.openForumExtraThread(session, thread.id) }, modifier = Modifier.fillMaxWidth()) {
                    Text(thread.title)
                }
                HorizontalDivider()
            }
            items(session.broadcasts, key = { "broadcast:${it.id}" }) { event ->
                Column(verticalArrangement = Arrangement.spacedBy(Design.space4)) {
                    Text(event.title.ifBlank { "吧广播" }, style = MaterialTheme.typography.titleSmall)
                    if (event.content.isNotBlank()) Text(event.content, style = MaterialTheme.typography.bodyMedium)
                    if (event.timestamp > 0) Text(relativeTime(event.timestamp), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    event.threadId?.let { threadId ->
                        BubbleTextButton(onClick = { model.openForumExtraThread(session, threadId) }) { Text("打开相关帖子") }
                    }
                    HorizontalDivider()
                }
            }
            item("page-status") {
                when {
                    session.busy -> LoadingRow()
                    session.error != null -> ChatError(requireNotNull(session.error), load)
                    session.started && session.threads.isEmpty() && session.broadcasts.isEmpty() -> {
                        Text("当前页没有可显示的内容。")
                        if (session.more) BubbleOutlinedButton(load) { Text("加载下一页") }
                    }
                    session.started && session.more -> BubbleOutlinedButton(load) { Text("加载更多") }
                }
            }
        }
    }
}
