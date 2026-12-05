package dev.hydrogen.tieba.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.hydrogen.tieba.ui.theme.HydrogenTokens as Design

@Composable
internal fun ContentFilterSettings(model: TiebaViewModel, onBack: () -> Unit) {
    val filters = model.contentFilters
    var confirmRestore by rememberSaveable { mutableStateOf(false) }
    val target = LocalTouchTarget.current
    val scope = "仅过滤这台设备的推荐、关注和吧内帖子列表。直接链接、收藏与历史仍可查看，不影响百度账号。"
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = Design.readingWidth).fillMaxWidth()) {
            ScreenHeading("本机内容过滤", onBack)
        }
        BoxWithConstraints(Modifier.widthIn(max = Design.readingWidth).fillMaxWidth().weight(1f)) {
            val stacked = maxWidth - Design.pageInset * 2 < 320.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = Design.pageInset, top = Design.space8,
                    end = Design.pageInset, bottom = Design.space24),
            ) {
                item(key = "scope") { FilterHint(scope) }
                item(key = "threads") {
                    FilterHeading("已隐藏帖子 · ${filters.threads.size}")
                    if (filters.threads.isEmpty()) {
                        FilterHint("没有隐藏的帖子。可在列表或帖子详情的更多菜单中隐藏。")
                    } else {
                        BubbleOutlinedButton(onClick = { confirmRestore = true },
                            modifier = Modifier.sizeIn(minWidth = target, minHeight = target)) {
                            Text("恢复全部隐藏帖子")
                        }
                    }
                }
                items(filters.threads.toList(), key = { "thread:$it" }) { id ->
                    val title = filters.threadTitles[id]
                    FilterRow(title ?: "帖子 ID $id", id.takeIf { title != null }?.let { "帖子 ID $it" },
                        action = "取消隐藏", stacked = stacked, onClick = { model.restoreHiddenThread(id) })
                }
                item(key = "users") {
                    FilterHeading("已屏蔽作者 · ${filters.users.size}")
                    if (filters.users.isEmpty()) FilterHint("没有屏蔽的作者。")
                }
                items(filters.users.entries.toList(), key = { "user:${it.key}" }) { (id, name) ->
                    FilterRow(name, "UID $id", "取消屏蔽", stacked) { model.unblockAuthor(id) }
                }
                item(key = "forums") {
                    FilterHeading("已屏蔽贴吧 · ${filters.forums.size}")
                    if (filters.forums.isEmpty()) FilterHint("没有屏蔽的贴吧。")
                }
                items(filters.forums.toList(), key = { "forum:$it" }) { name ->
                    FilterRow("${name}吧", null, "取消屏蔽", stacked) { model.unblockForum(name) }
                }
            }
        }
    }
    if (confirmRestore && filters.threads.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { confirmRestore = false },
            title = { Text("恢复全部隐藏帖子？") },
            text = { Text("将取消隐藏 ${filters.threads.size} 篇帖子。已屏蔽的作者和贴吧不受影响。") },
            confirmButton = {
                BubbleTextButton(onClick = { confirmRestore = false; model.restoreHiddenThreads() },
                    modifier = Modifier.sizeIn(minWidth = target, minHeight = target)) { Text("全部恢复") }
            },
            dismissButton = {
                BubbleTextButton(onClick = { confirmRestore = false },
                    modifier = Modifier.sizeIn(minWidth = target, minHeight = target)) { Text("取消") }
            },
        )
    }
}

@Composable
private fun FilterHeading(label: String) {
    Text(label, Modifier.padding(top = Design.space24, bottom = Design.space8).semantics { heading() },
        style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun FilterHint(label: String) {
    Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun FilterRow(label: String, detail: String?, action: String, stacked: Boolean, onClick: () -> Unit) {
    val target = LocalTouchTarget.current
    val description: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier.padding(vertical = Design.space8)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (detail != null) Text(detail, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val button: @Composable (Modifier) -> Unit = { modifier ->
        BubbleTextButton(onClick = onClick, modifier = modifier.sizeIn(minWidth = target, minHeight = target)
            .semantics { contentDescription = "$action：$label" }) { Text(action) }
    }
    Column(Modifier.fillMaxWidth()) {
        HorizontalDivider(thickness = Design.divider, color = MaterialTheme.colorScheme.outlineVariant)
        if (stacked) {
            description(Modifier.fillMaxWidth())
            button(Modifier.align(Alignment.End))
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Design.space8),
                verticalAlignment = Alignment.CenterVertically) {
                description(Modifier.weight(1f))
                button(Modifier)
            }
        }
    }
}
