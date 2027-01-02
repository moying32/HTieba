package dev.hydrogen.tieba.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.hydrogen.tieba.data.HotTopic
import dev.hydrogen.tieba.data.VisualStyle
import dev.hydrogen.tieba.ui.theme.LocalVisualStyle
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardColors

@Composable
internal fun HotFeedScreen(model: TiebaViewModel, scroll: LazyListState, bottomPadding: PaddingValues) {
    val hasTopics = model.hotTopics.isNotEmpty()
    val hasForums = model.hotForums.any { it.forums.isNotEmpty() }
    RefreshableList(model.hotLoading || model.hotForumsLoading, model::refreshHotFeed, hasTopics || hasForums) {
        LazyColumn(state = scroll, contentPadding = tabContentPadding(bottomPadding)) {
            item("headline-topics") { SectionLabel("有料 · 贴吧热搜") }
            if (model.hotLoading && !hasTopics) item("loading-topics") { LoadingRow("正在加载热搜") }
            model.hotError?.let { error ->
                item("error-topics") {
                    if (hasTopics) RefreshFailure(error, !model.hotLoading, model::loadHotTopics)
                    else EmptyState("热搜暂时无法加载", error, action = "重试", onAction = model::loadHotTopics)
                }
            }
            if (!model.hotLoading && !hasTopics && model.hotError == null) {
                item("empty-topics") { EmptyState("暂无热搜", "百度贴吧本次未返回热搜条目。") }
            }
            items(model.hotTopics, key = { "topic:${it.id.ifBlank { it.title }}" }, contentType = { "topic" }) { topic ->
                RankedTopicRow(topic) {
                    model.openPanel(PanelKind.Search)
                    model.submitSearch(topic.title)
                }
            }
            item("heading-forums") { SectionLabel("热门吧 · 分类人气榜") }
            if (model.hotForumsLoading && !hasForums) item("loading-forums") { LoadingRow("正在读取分类人气榜") }
            model.hotForumsError?.let { error ->
                item("error-forums") {
                    if (hasForums) RefreshFailure(error, !model.hotForumsLoading, model::refreshHotFeed)
                    else EmptyState("热门吧暂时无法加载", error, action = "重试", onAction = model::refreshHotFeed)
                }
            }
            for (section in model.hotForums.filter { it.forums.isNotEmpty() }) {
                item("heading:${section.category}") { SectionLabel(section.category) }
                items(section.forums, key = { "${section.category}:${it.name}" }, contentType = { "forum" }) { forum ->
                    ForumRow(forum) { model.openForum(forum.name) }
                }
            }
        }
    }
}

@Composable
private fun RankedTopicRow(topic: HotTopic, onOpen: () -> Unit) {
    val shape = MaterialTheme.shapes.medium
    val row: @Composable () -> Unit = {
        Row(
            Modifier.fillMaxWidth().clip(shape).heightIn(min = LocalTouchTarget.current)
                .pressableRow(onClick = onOpen).padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(topic.rank.toString(), Modifier.widthIn(min = 24.dp), fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleSmall,
                color = if (topic.rank <= 3) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.weight(1f)) {
                Text(topic.title, style = MaterialTheme.typography.titleSmall)
                topic.discussions?.let {
                    Text("${compactNumber(it)} 热度", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            ThemeIcon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val inset = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)
    if (LocalVisualStyle.current == VisualStyle.Pixel || LocalVisualStyle.current == VisualStyle.Minimal) {
        Box(inset.bubbleBackground(shape)) { row() }
    } else {
        Card(modifier = inset, cornerRadius = 12.dp, insideMargin = PaddingValues(0.dp),
            colors = CardColors(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.colorScheme.onSurface)) {
            row()
        }
    }
}
