package dev.hydrogen.tieba.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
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
import dev.hydrogen.tieba.data.CommentKeyword
import dev.hydrogen.tieba.ui.theme.HydrogenTokens as Design

@Composable
internal fun ContentFilterSettings(model: TiebaViewModel, onBack: () -> Unit) {
    val filters = model.contentFilters
    var addKeyword by rememberSaveable { mutableStateOf(false) }
    var confirmRestore by rememberSaveable { mutableStateOf(false) }
    val target = LocalTouchTarget.current
    val scope = "帖子列表过滤适用于推荐、关注和吧内列表。规则仅保存在此设备。"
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
                item(key = "commentKeywords") {
                    FilterHeading("评论屏蔽词 · ${filters.commentKeywords.size}")
                    FilterHint("匹配的楼层和楼中楼会折叠，可单条展开。")
                    BubbleOutlinedButton(onClick = { addKeyword = true },
                        enabled = filters.commentKeywords.size < CommentKeyword.MaxRules,
                        modifier = Modifier.padding(top = Design.space8).sizeIn(minWidth = target, minHeight = target)) {
                        Text("添加评论屏蔽词")
                    }
                    if (filters.commentKeywords.size >= CommentKeyword.MaxRules) {
                        FilterHint("已达 ${CommentKeyword.MaxRules} 条上限。删除旧规则后可继续添加。")
                    }
                }
                items(filters.commentKeywords, key = { "keyword:${it.regex}:${it.text}" }) { rule ->
                    FilterRow(rule.text, if (rule.regex) "正则表达式" else "普通关键词", "删除规则", stacked) {
                        model.removeCommentKeyword(rule)
                    }
                }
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
    if (addKeyword) CommentKeywordDialog(onDismiss = { addKeyword = false }, onAdd = model::addCommentKeyword)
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
private fun CommentKeywordDialog(onDismiss: () -> Unit, onAdd: (String, Boolean) -> String?) {
    var input by rememberSaveable { mutableStateOf("") }
    var regex by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val submit = {
        error = onAdd(input, regex)
        if (error == null) onDismiss()
    }
    FormDialog("添加评论屏蔽词", onDismiss, actions = {
        FormAction("取消", onDismiss, Modifier.weight(1f))
        FormAction("添加", submit, Modifier.weight(1f), enabled = input.isNotBlank(), primary = true)
    }) { body ->
        Column(body.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Design.space8)) {
            AppTextField(input, { input = it.take(CommentKeyword.MaxLength + 1); error = null },
                modifier = Modifier.fillMaxWidth(), label = { Text("关键词或表达式") }, singleLine = true,
                isError = error != null, supportingText = error?.let { message -> { Text(message) } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (input.isNotBlank()) submit() }))
            FormSwitch("使用正则表达式", "支持常用匹配语法，反向引用和环视不可用。", regex) {
                regex = it
                error = null
            }
        }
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
