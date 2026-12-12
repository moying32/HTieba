package dev.hydrogen.tieba.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.hydrogen.tieba.data.ForumSearchMatch
import dev.hydrogen.tieba.data.ForumSearchOrder
import dev.hydrogen.tieba.ui.theme.HydrogenTokens as Design
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ForumSearchScreen(model: TiebaViewModel, state: PanelState, modifier: Modifier, onBack: () -> Unit) {
    val scope = state.forumSearch ?: return
    val target = LocalTouchTarget.current
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scroll = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    var input by rememberSaveable { mutableStateOf(state.query) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    fun search(query: String = input, order: ForumSearchOrder = scope.order, topicsOnly: Boolean = scope.topicsOnly) {
        keyboard?.hide()
        focus.clearFocus()
        model.submitForumSearch(state.key, query, order, topicsOnly)
        coroutineScope.launch { scroll.scrollToItem(0) }
    }

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = Design.readingWidth).fillMaxWidth()) {
            ScreenHeading("吧内搜索", onBack)
        }
        LazyColumn(
            modifier = Modifier.widthIn(max = Design.readingWidth).fillMaxWidth().weight(1f).imePadding(),
            state = scroll,
            contentPadding = PaddingValues(start = Design.pageInset, end = Design.pageInset, bottom = Design.space24),
            verticalArrangement = Arrangement.spacedBy(Design.space12),
        ) {
            item(key = "controls") {
                Column(verticalArrangement = Arrangement.spacedBy(Design.space8)) {
                    Text("搜索范围：${scope.name}吧", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    @Composable fun Field(modifier: Modifier) {
                        AppTextField(input, { input = it.take(100) }, modifier = modifier, singleLine = true,
                            placeholder = { Text("输入关键词", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            trailingIcon = if (input.isBlank()) null else {{
                                BubbleIconButton(onClick = { input = ""; search("") }) {
                                    ThemeIcon(Icons.Outlined.Close, "清除关键词")
                                }
                            }},
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { if (input.isNotBlank()) search() }))
                    }
                    @Composable fun SearchButton(modifier: Modifier) {
                        Button(onClick = { search() }, enabled = input.isNotBlank(),
                            modifier = modifier.heightIn(min = target)) { Text("搜索") }
                    }
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        if (maxWidth >= 400.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(Design.space8),
                                verticalAlignment = Alignment.CenterVertically) {
                                Field(Modifier.weight(1f))
                                SearchButton(Modifier)
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(Design.space8)) {
                                Field(Modifier.fillMaxWidth())
                                SearchButton(Modifier.fillMaxWidth())
                            }
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Design.space8),
                        modifier = Modifier.fillMaxWidth().selectableGroup()) {
                        ForumSearchOrder.entries.forEach { order ->
                            BubbleFilterChip(scope.order == order, onClick = {
                                if (scope.order != order) search(state.query, order)
                            }, label = { Text(order.label) }, modifier = Modifier.heightIn(min = target))
                        }
                        BubbleFilterChip(scope.topicsOnly, onClick = { search(state.query, topicsOnly = !scope.topicsOnly) },
                            label = { Text("只看主题帖") }, modifier = Modifier.heightIn(min = target))
                    }
                }
            }
            if (state.query.isBlank()) {
                if (scope.history.isNotEmpty()) item(key = "history") {
                    Column(verticalArrangement = Arrangement.spacedBy(Design.space4)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("本吧搜索历史", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            BubbleTextButton(onClick = { confirmClear = true },
                                modifier = Modifier.sizeIn(minWidth = target, minHeight = target)) { Text("清空") }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(Design.space8)) {
                            scope.history.forEach { query ->
                                BubbleFilterChip(false, onClick = { input = query; search(query) },
                                    label = { Text(query, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    modifier = Modifier.heightIn(min = target))
                            }
                        }
                    }
                }
            } else {
                val hasMatches = state.forumMatches.isNotEmpty()
                if (state.loading && !hasMatches && state.page == 0) item(key = "loading") { LoadingRow("正在搜索本吧") }
                if (state.error != null) item(key = "error") {
                    if (hasMatches) RefreshFailure(state.error, enabled = !state.loading) { model.loadPanel(true) }
                    else EmptyState("暂时无法搜索本吧", state.error, action = "重试", onAction = { model.loadPanel(true) })
                }
                items(state.forumMatches, key = { "match:${it.key}" }) { match ->
                    ForumMatchRow(match) { model.openForumSearchMatch(state.key, match) }
                }
                if (!state.loading && !hasMatches && state.error == null && !state.hasMore) item(key = "empty") {
                    EmptyState("本吧没有找到相关内容", "试试更短的关键词，或关闭只看主题帖。")
                }
                if (state.hasMore || hasMatches || state.searchAppendError != null) item(key = "footer") {
                    PaginationFooter(state.loading, state.searchAppendError, state.hasMore) { model.loadPanel() }
                }
            }
        }
    }
    if (confirmClear) AlertDialog(onDismissRequest = { confirmClear = false }, title = { Text("清空本吧搜索历史？") },
        confirmButton = {
            BubbleTextButton(onClick = { model.clearForumSearchHistory(state.key); confirmClear = false },
                modifier = Modifier.sizeIn(minWidth = target, minHeight = target)) { Text("清空") }
        },
        dismissButton = {
            BubbleTextButton(onClick = { confirmClear = false },
                modifier = Modifier.sizeIn(minWidth = target, minHeight = target)) { Text("取消") }
        })
}

@Composable
private fun ForumMatchRow(match: ForumSearchMatch, onClick: () -> Unit) {
    val thread = match.thread
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = LocalTouchTarget.current),
        verticalArrangement = Arrangement.spacedBy(Design.space4)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(Modifier.height(Design.space4))
        Text(thread.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (thread.excerpt.isNotBlank()) Text(thread.excerpt, style = MaterialTheme.typography.bodyMedium,
            maxLines = 3, overflow = TextOverflow.Ellipsis)
        Text(listOf(if (match.targetId.isBlank()) "主题帖" else "回帖", thread.author.name, relativeTime(thread.timestamp))
            .filter(String::isNotBlank).joinToString(" · "), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
