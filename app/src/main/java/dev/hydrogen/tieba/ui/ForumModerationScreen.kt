package dev.hydrogen.tieba.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.hydrogen.tieba.data.ForumBlock
import dev.hydrogen.tieba.data.ForumPostAction
import dev.hydrogen.tieba.data.ManagedForum
import dev.hydrogen.tieba.data.OfficialModerationPage
import dev.hydrogen.tieba.data.RemovedForumPost
import dev.hydrogen.tieba.data.ThreadItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class ModerationSection(val title: String) { Posts("帖子"), Featured("精华"), Blocks("封禁"), Recycle("回收站"), Official("官方工具") }

private sealed interface ModerationConfirmation {
    data class Post(val thread: ThreadItem, val action: ForumPostAction) : ModerationConfirmation
    data class Ban(val thread: ThreadItem) : ModerationConfirmation
    data class Unblock(val user: ForumBlock) : ModerationConfirmation
    data class Restore(val item: RemovedForumPost) : ModerationConfirmation
}

@Composable
internal fun ForumModerationScreen(model: TiebaViewModel, panel: PanelState, modifier: Modifier, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val active = model.panel?.key == panel.key && model.account.uid == panel.uid
    var query by rememberSaveable(panel.key) { mutableStateOf("") }
    var forum by remember(panel.key) { mutableStateOf<ManagedForum?>(null) }
    var posts by remember(panel.key) { mutableStateOf<List<ThreadItem>>(emptyList()) }
    var blocks by remember(panel.key) { mutableStateOf<List<ForumBlock>>(emptyList()) }
    var removed by remember(panel.key) { mutableStateOf<List<RemovedForumPost>>(emptyList()) }
    var section by remember(panel.key) { mutableStateOf(ModerationSection.Posts) }
    var confirmation by remember(panel.key) { mutableStateOf<ModerationConfirmation?>(null) }
    var busy by remember(panel.key) { mutableStateOf(false) }
    var error by remember(panel.key) { mutableStateOf<String?>(null) }
    var status by remember(panel.key) { mutableStateOf<String?>(null) }
    var loadedPage by remember(panel.key) { mutableIntStateOf(0) }
    var hasMore by remember(panel.key) { mutableStateOf(false) }
    var reason by remember(panel.key) { mutableStateOf("") }
    var days by remember(panel.key) { mutableIntStateOf(1) }

    fun run(doing: suspend () -> Unit) {
        if (busy || !active) return
        busy = true
        status = null
        error = null
        scope.launch {
            try { doing() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = model.explainModerationFailure(e) }
            finally { busy = false }
        }
    }

    suspend fun read(target: ManagedForum, tab: ModerationSection, page: Int) {
        when (tab) {
            ModerationSection.Official -> return
            ModerationSection.Recycle -> {
                val result = model.moderationRecycle(panel.uid, target, page)
                removed = if (page == 1) result.posts else (removed + result.posts).distinctBy { it.key }
                hasMore = result.hasMore
            }
            ModerationSection.Blocks -> {
                val p = model.moderationBlocks(panel.uid, target, page)
                blocks = if (page == 1) p.users else (blocks + p.users).distinctBy { it.userId }
                hasMore = p.hasMore
            }
            ModerationSection.Posts, ModerationSection.Featured -> {
                val result = model.moderationPosts(target, page, good = tab == ModerationSection.Featured)
                posts = if (page == 1) result.threads else (posts + result.threads).distinctBy { it.id }
                hasMore = result.hasMore
            }
        }
        loadedPage = page
    }

    fun openForum() {
        val name = query.trim()
        if (name.isBlank()) return
        run {
            val (target, result) = model.enterModeration(panel.uid, name)
            forum = target
            posts = result.threads
            blocks = emptyList()
            section = ModerationSection.Posts
            loadedPage = 1
            hasMore = result.hasMore
        }
    }

    Column(modifier) {
        ScreenHeading("吧务管理", onBack)
        val target = forum
        if (target == null) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("进入你管理的吧", style = MaterialTheme.typography.titleMedium)
                AppTextField(query, { query = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    placeholder = { Text("输入吧名") })
                BubbleTextButton(onClick = ::openForum, enabled = !busy && query.isNotBlank()) {
                    Text(if (busy) "正在确认吧务权限…" else "查看管理权限")
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${target.name}吧", style = MaterialTheme.typography.titleLarge)
                    Text(if (model.accountReadOnly) "${target.role} · 只读模式" else target.role, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                BubbleTextButton(onClick = { forum = null; status = null; error = null }, enabled = !busy) { Text("换吧") }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (tab in ModerationSection.entries) {
                    BubbleFilterChip(section == tab, onClick = {
                        if (section == tab) return@BubbleFilterChip
                        run {
                            section = tab
                            posts = emptyList()
                            blocks = emptyList()
                            removed = emptyList()
                            loadedPage = 0
                            hasMore = false
                            read(target, tab, 1)
                        }
                    }, label = { Text(tab.title) }, enabled = !busy)
                }
            }
            key(section, target.id) {
                LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 40.dp)) {
                    if (busy && posts.isEmpty() && blocks.isEmpty() && removed.isEmpty()) item("loading") { LoadingRow() }
                    error?.let { message ->
                        item("error") {
                            EmptyState("吧务操作未确认", message, action = "重新读取") { run { read(target, section, 1) } }
                        }
                    }
                    status?.let { message -> item("result") {
                        Text(message, Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.primary)
                    } }
                    when (section) {
                        ModerationSection.Posts, ModerationSection.Featured -> {
                            items(posts, key = { "post:${it.id}" }) { thread ->
                                ModerationPostRow(thread, section == ModerationSection.Featured, !busy && !model.accountReadOnly,
                                    canBlock = thread.author.id.isNotBlank() && thread.author.id != panel.uid,
                                    onAction = { confirmation = ModerationConfirmation.Post(thread, it) },
                                    onBlock = { reason = ""; days = 1; confirmation = ModerationConfirmation.Ban(thread) })
                            }
                        }
                        ModerationSection.Blocks -> items(blocks, key = { "user:${it.userId}" }) { user ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)
                                .bubbleBackground(MaterialTheme.shapes.medium).padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                                    Text(user.name)
                                    if (user.days > 0) Text("封禁 ${user.days} 天", style = MaterialTheme.typography.bodySmall)
                                }
                                BubbleTextButton(onClick = { confirmation = ModerationConfirmation.Unblock(user) }, enabled = !busy && !model.accountReadOnly) {
                                    Text("解封")
                                }
                            }
                        }
                        ModerationSection.Recycle -> items(removed, key = { "removed:${it.key}" }) { item ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)
                                .bubbleBackground(MaterialTheme.shapes.medium).padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text(item.title, Modifier.weight(1f).padding(vertical = 6.dp), maxLines = 3,
                                    overflow = TextOverflow.Ellipsis)
                                BubbleTextButton(onClick = { confirmation = ModerationConfirmation.Restore(item) },
                                    enabled = !busy && !model.accountReadOnly) { Text("恢复") }
                            }
                        }
                        ModerationSection.Official -> {
                            for (page in OfficialModerationPage.entries) item(page.name) {
                                BubbleTextButton(onClick = { model.openModerationWeb(target, page) }) { Text(page.label) }
                            }
                            item("official-group") {
                                BubbleTextButton(onClick = { model.openNativeGroups(target.name) }) { Text("吧群与群禁言") }
                            }
                        }
                    }
                    if (!busy && error == null && loadedPage > 0 && posts.isEmpty() && blocks.isEmpty() && removed.isEmpty()) item("empty") {
                        val empty = when (section) {
                            ModerationSection.Blocks -> "暂无封禁记录"
                            ModerationSection.Recycle -> "回收站为空"
                            else -> "本页没有帖子"
                        }
                        EmptyState(empty, "可切换分组或重新读取。")
                    }
                    if (hasMore || busy && loadedPage > 0) item("more") {
                        PaginationFooter(busy, null, hasMore) { run { read(target, section, loadedPage + 1) } }
                    }
                }
            }
        }

        val request = confirmation
        if (request != null && target != null && active) {
            val title = when (request) {
                is ModerationConfirmation.Post -> request.action.label
                is ModerationConfirmation.Ban -> "封禁吧友"
                is ModerationConfirmation.Unblock -> "解除封禁"
                is ModerationConfirmation.Restore -> "恢复内容"
            }
            AlertDialog(onDismissRequest = { confirmation = null }, title = { Text(title) }, text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    when (request) {
                        is ModerationConfirmation.Post -> Text("${target.name}吧 · ${request.thread.title}")
                        is ModerationConfirmation.Ban -> {
                            Text("${target.name}吧 · ${request.thread.author.name}")
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                for (length in listOf(1, 3, 10)) BubbleFilterChip(days == length, { days = length }, { Text("$length 天") })
                            }
                            AppTextField(reason, { reason = it.take(60) }, modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("封禁原因") })
                        }
                        is ModerationConfirmation.Unblock -> Text("${target.name}吧 · ${request.user.name}")
                        is ModerationConfirmation.Restore -> Text("${target.name}吧 · ${request.item.title}")
                    }
                }
            }, dismissButton = {
                BubbleTextButton(onClick = { confirmation = null }) { Text("取消") }
            }, confirmButton = {
                BubbleTextButton(enabled = !busy && !model.accountReadOnly && (request !is ModerationConfirmation.Ban || reason.isNotBlank()), onClick = {
                    confirmation = null
                    run {
                        when (request) {
                            is ModerationConfirmation.Post -> {
                                model.moderatePost(panel.uid, target, request.thread, request.action)
                                if (request.action == ForumPostAction.Delete || request.action == ForumPostAction.Unfeature) {
                                    posts = posts.filterNot { it.id == request.thread.id }
                                }
                            }
                            is ModerationConfirmation.Ban -> model.moderateAuthor(panel.uid, target, request.thread, days, reason.trim())
                            is ModerationConfirmation.Restore -> {
                                model.moderateRestore(panel.uid, target, request.item)
                                removed = removed.filterNot { it.key == request.item.key }
                            }
                            is ModerationConfirmation.Unblock -> {
                                model.moderateUnblock(panel.uid, target, request.user)
                                blocks = blocks.filterNot { it.userId == request.user.userId }
                            }
                        }
                        status = "百度贴吧已确认$title"
                        try { read(target, section, 1) }
                        catch (e: CancellationException) { throw e }
                        catch (e: Exception) { error = "刷新失败。${model.explainModerationFailure(e)}" }
                    }
                }) { Text("确认$title") }
            })
        }
    }
}

@Composable
private fun ModerationPostRow(
    thread: ThreadItem, featured: Boolean, enabled: Boolean, canBlock: Boolean,
    onAction: (ForumPostAction) -> Unit, onBlock: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).bubbleBackground(MaterialTheme.shapes.medium)
        .padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(thread.title.ifBlank { "无标题帖子" }, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(thread.author.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box {
            BubbleIconButton(onClick = { menu = true }, enabled = enabled) { ThemeIcon(Icons.Outlined.MoreHoriz, "管理帖子") }
            BubbleDropdownMenu(menu, { menu = false }) {
                val actions = listOf(
                    if (thread.pinned) ForumPostAction.Unpin else ForumPostAction.Pin,
                    if (featured) ForumPostAction.Unfeature else ForumPostAction.Feature, ForumPostAction.Delete,
                )
                for (action in actions) BubbleMenuItem({ Text(action.label) }, { menu = false; onAction(action) })
                if (canBlock) BubbleMenuItem({ Text("封禁发帖人") }, { menu = false; onBlock() })
            }
        }
    }
}
