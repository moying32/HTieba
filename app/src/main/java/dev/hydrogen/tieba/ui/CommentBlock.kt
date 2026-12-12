package dev.hydrogen.tieba.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import coil3.compose.SubcomposeAsyncImage
import coil3.compose.SubcomposeAsyncImageContent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import android.content.ClipData
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.FilterQuality
import coil3.request.ImageRequest
import coil3.size.Size
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.hydrogen.tieba.data.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import dev.hydrogen.tieba.ui.theme.actionShape
import dev.hydrogen.tieba.ui.theme.currentDesign
import dev.hydrogen.tieba.ui.theme.LocalVisualStyle
import dev.hydrogen.tieba.ui.theme.HydrogenTokens as Design
import dev.hydrogen.tieba.ui.theme.ThreadTokens as PostDesign

@Composable
internal fun CommentBlock(
    post: PostItem, authorId: String, largeText: Boolean, onImage: (ImageGallery) -> Unit,
    onThreadLink: (String) -> Unit, onDiscussion: () -> Unit, nested: Boolean = false,
    onLike: () -> Unit = {}, onReply: () -> Unit = {}, busy: Boolean = false, liking: Boolean = false,
    onAuthor: (() -> Unit)? = null, onUser: (Person) -> Unit = {}, videoThreadId: String = "",
    showActions: Boolean = true, filters: ContentFilters = ContentFilters(),
    downloads: FloorImageDownloads? = null,
) {
    val rules = filters.commentKeywords
    val hidden = remember(rules, post.content, post.floor, nested) { filters.hidesComment(post, nested) }
    var revealed by remember(post.id, rules) { mutableStateOf(false) }
    if (hidden && !revealed) {
        val label = post.floorLabel.takeUnless { nested }
        BubbleTextButton(onClick = { revealed = true }, modifier = Modifier.fillMaxWidth()
            .heightIn(min = LocalTouchTarget.current)) {
            Text(listOfNotNull(label, "评论已屏蔽", "展开").joinToString(" · "))
        }
        return
    }
    var menu by remember(post.id) { mutableStateOf(false) }
    var info by remember(post.id) { mutableStateOf(false) }
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val root = !nested && post.floor == 1
    val username = post.author.name.ifBlank { "吧友" }
    val showBadges = LocalDecorativeBadges.current
    val identities = remember(post.author, root, authorId, showBadges) {
        detailIdentities(post.author, root || (authorId.isNotBlank() && post.author.id == authorId), showBadges)
    }
    val metadata = listOfNotNull(post.floorLabel.takeUnless { nested || root },
        post.timestamp.takeIf { it > 0 }?.let(::relativeTime), post.location.takeIf(String::isNotBlank))
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val target = LocalTouchTarget.current
    val density = LocalDensity.current
    val nameWidth = with(density) { (PostDesign.author.size * 5).sp.toDp() }
    val avatarSize = when { root -> PostDesign.originalAvatar; nested -> PostDesign.nestedAvatar; else -> PostDesign.replyAvatar }
    val author: @Composable (Modifier, Boolean) -> Unit = { modifier, displayBadges ->
        val action = onAuthor?.takeIf { post.author.id.isNotBlank() }
        Row(modifier.heightIn(min = if (action == null) avatarSize else target)
            .then(if (action == null) Modifier else Modifier.clip(Design.control).clickable(role = Role.Button,
                onClickLabel = "查看${username}的主页", onClick = action)),
            horizontalArrangement = Arrangement.spacedBy(Design.space8), verticalAlignment = Alignment.CenterVertically) {
            PersonAvatar(post.author, Modifier.size(avatarSize), decorative = true)
            Column(Modifier.weight(1f)) {
                Text(username, style = PostDesign.author.apply(type.bodyMedium), maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (displayBadges) PostBadges(identities.visible)
            }
        }
    }
    val more: @Composable () -> Unit = {
        Box {
            DetailIconButton(PostActionIcons.More, if (root) "主帖更多操作" else "${post.floorLabel ?: username}更多操作",
                onClick = { menu = true })
            BubbleDropdownMenu(menu, { menu = false }) {
                BubbleMenuItem(text = { Text("复制正文") }, enabled = post.copyableText().isNotBlank(), onClick = {
                    scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("正文", post.copyableText()))) }; menu = false
                })
                if (downloads != null && post.content.any { it.isPostThumbnail() }) {
                    BubbleMenuItem(text = { Text("保存本楼全部图片") }, onClick = {
                        menu = false
                        val sources = post.content.filter { it.isPostThumbnail() }.map { it.imageSource ?: ImageSource(it.image) }
                        downloads.show(sources, videoThreadId)
                    })
                }
                BubbleMenuItem(text = { Text("查看楼层信息") }, onClick = { menu = false; info = true })
            }
        }
    }
    val actions: @Composable () -> Unit = {
        DetailIconButton(PostActionIcons.Reply, if (root) "回复主帖" else "回复${post.floorLabel ?: username}",
            onClick = onReply, enabled = !busy)
        val label = if (post.liked) "取消点赞" else "点赞"
        val likes = if (post.likes > 0) compactNumber(post.likes.toLong()) else null
        DetailIconButton(if (post.liked) PostActionIcons.HeartSelected else PostActionIcons.Heart,
            listOfNotNull(label, likes?.let { "$it 个赞" }).joinToString("，"), onClick = onLike,
            enabled = !busy, selected = post.liked, busy = liking)
    }
    Column(Modifier.fillMaxWidth().padding(vertical = if (nested) Design.space4 else Design.space8)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val availableWidth = maxWidth
            val inline = nested && showActions && !largeText && availableWidth >=
                target * 3 + avatarSize + Design.space16 + nameWidth
            Column {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    author(Modifier.weight(1f), !inline)
                    if (inline) actions()
                    if (!nested || inline || !showActions) more()
                }
                if (inline) PostBadges(identities.visible)
                PostBody(post, root, nested, largeText, onImage, onThreadLink, onUser, videoThreadId)
                val meta: @Composable (Modifier) -> Unit = { modifier ->
                    if (metadata.isNotEmpty()) Text(metadata.joinToString(" · "), color = colors.onSurfaceVariant,
                        style = PostDesign.metadata.apply(type.bodySmall), modifier = modifier)
                }
                val metadataWidth = with(density) { (PostDesign.metadata.size * 11).sp.toDp() }
                if (!root && !nested && showActions && metadata.isNotEmpty() && availableWidth >= metadataWidth + target * 2 + Design.space24) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        meta(Modifier.weight(1f).padding(end = Design.space4)); actions()
                    }
                } else {
                    meta(Modifier.padding(top = Design.space4))
                    if (showActions && !inline) FlowRow(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.Center) {
                        actions()
                        if (nested) more()
                    }
                }
                if (!nested && post.subReplies > 0) {
                    Column(Modifier.fillMaxWidth().padding(start = Design.space8, top = Design.space4)
                        .clip(Design.control).clickable(role = Role.Button, onClick = onDiscussion)
                        .padding(horizontal = Design.space8)) {
                        post.previewReplies.asSequence().filterNot { filters.hidesComment(it, nested = true) }
                            .take(PostDesign.MaxPreviews).forEach { reply ->
                            val excerpt = reply.copyableText().ifBlank { "附件" }
                            Text(buildAnnotatedString {
                                pushStyle(SpanStyle(fontWeight = PostDesign.author.weight))
                                append(reply.author.name.ifBlank { "吧友" }); pop(); append("：$excerpt")
                            }, maxLines = 2, overflow = TextOverflow.Ellipsis, color = colors.onSurfaceVariant,
                                style = PostDesign.nestedBody.apply(type.bodyMedium, largeText),
                                modifier = Modifier.padding(top = Design.space4))
                        }
                        Box(Modifier.heightIn(min = target), contentAlignment = Alignment.CenterStart) {
                            Text("查看 ${post.subReplies} 条回复", style = type.labelLarge, color = colors.primary)
                        }
                    }
                }
            }
        }
    }
    if (info) AlertDialog(onDismissRequest = { info = false }, title = { Text("楼层信息") }, text = {
        SelectionContainer {
            Text(buildList {
                post.floorLabel.takeUnless { nested }?.let { add("楼层：$it") }
                add("发布时间：${exactPostTime(post.timestamp)}")
                add("IP 属地：${post.location.ifBlank { "贴吧未提供" }}")
                if (post.likes > 0) add("点赞：${post.likes}")
                if (identities.all.isNotEmpty()) add("称号：${identities.all.joinToString("、")}")
                if (post.id.isNotBlank()) add("回复 ID：${post.id}")
            }.joinToString("\n"))
        }
    }, confirmButton = { BubbleTextButton(onClick = { info = false }) { Text("关闭") } })
}

@Composable
private fun PostBadges(labels: List<String>) {
    if (labels.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Design.space4), verticalArrangement = Arrangement.spacedBy(Design.space4),
        modifier = Modifier.padding(top = Design.space2)) {
        labels.forEach { label ->
            Text(label, Modifier.widthIn(max = 160.dp).background(colors.surfaceContainerHigh, Design.badge)
                .padding(horizontal = PostDesign.badgeInset, vertical = Design.space2),
                color = colors.onPrimaryContainer, style = PostDesign.badge.apply(MaterialTheme.typography.labelSmall),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun DetailIconButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit,
    enabled: Boolean = true, selected: Boolean = false, busy: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val tint = if (selected) colors.primary else colors.onSurfaceVariant
    val shape = currentDesign.actionShape(LocalVisualStyle.current)
    // Use real target bounds instead of invisible hit slop. Counts do not shrink or crowd adjacent actions.
    Box(Modifier.sizeIn(minWidth = LocalTouchTarget.current, minHeight = LocalTouchTarget.current)
        .clip(shape).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .then(if (busy || selected) Modifier.semantics {
            stateDescription = if (busy) "处理中" else if (icon == PostActionIcons.LocalSaved) "已本地收藏" else "已点赞"
        } else Modifier),
        contentAlignment = Alignment.Center) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Design.space4),
            modifier = Modifier.padding(horizontal = Design.space8)) {
            if (busy) Box(Modifier.size(Design.actionIcon).semantics { contentDescription = label },
                contentAlignment = Alignment.Center) { AppCircularProgressIndicator(Modifier.size(Design.space16), strokeWidth = 2.dp) }
            else PostActionIcon(icon, label, tint = if (enabled) tint else tint.copy(alpha = .55f))
        }
    }
}

@Composable
internal fun ThreadDivider() = HorizontalDivider(thickness = Design.divider, color = MaterialTheme.colorScheme.outlineVariant)

internal fun exactPostTime(seconds: Long): String = if (seconds <= 0) "贴吧未提供" else runCatching {
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z").withZone(ZoneId.systemDefault()).format(Instant.ofEpochSecond(seconds))
}.getOrDefault("贴吧未提供")

@Composable
private fun PostBody(post: PostItem, root: Boolean, nested: Boolean, largeText: Boolean, onImage: (ImageGallery) -> Unit,
    onThreadLink: (String) -> Unit, onUser: (Person) -> Unit, videoThreadId: String) {
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val body = when { root -> PostDesign.originalBody; nested -> PostDesign.nestedBody; else -> PostDesign.replyBody }
    val style = body.apply(MaterialTheme.typography.bodyLarge, largeText)
    val fontSize = style.fontSize.value
    val sources = remember(post.content) { post.content.filter { it.isPostThumbnail() }.map { it.imageSource ?: ImageSource(it.image) } }
    var imageIndex = 0
    val linkStyle = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary))
    var index = 0
    while (index < post.content.size) {
        val part = post.content[index]
        when {
            part.isVideo || part.video.isNotBlank() -> { VideoAttachment(part.video, part.videoCover, threadId = videoThreadId); index++ }
            part.isPostThumbnail() -> {
                val begin = index
                while (index < post.content.size && post.content[index].isPostThumbnail()) index++
                val parts = post.content.subList(begin, index)
                val startImageIndex = imageIndex
                imageIndex += parts.size
                PostThumbnails(parts, startImageIndex, sources, videoThreadId, onImage)
            }
            else -> {
                val begin = index
                while (index < post.content.size && post.content[index].image.isBlank() && !post.content[index].isVideo && post.content[index].video.isBlank()) index++
                val parts = post.content.subList(begin, index)
                val inline = parts.mapIndexedNotNull { offset, p ->
                    if (p.emoji.isBlank()) null else "emoji-$begin-$offset" to InlineTextContent(
                        Placeholder((fontSize * 1.12f).sp, (fontSize * 1.12f).sp, PlaceholderVerticalAlign.TextCenter)) {
                        SubcomposeAsyncImage(remember(p.emoji) { ImageRequest.Builder(context).data(p.emoji).size(Size.ORIGINAL).build() },
                            imageLoader = LocalAppImageLoader.current, contentDescription = p.text, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit, filterQuality = FilterQuality.High) {
                            when (painter.state.collectAsState().value) {
                                is coil3.compose.AsyncImagePainter.State.Error -> Text(p.text, fontSize = (fontSize * .6f).sp, maxLines = 1)
                                else -> SubcomposeAsyncImageContent()
                            }
                        }
                    }
                }.toMap()
                val text = buildAnnotatedString {
                    parts.forEachIndexed { offset, p ->
                        when {
                            p.emoji.isNotBlank() -> appendInlineContent("emoji-$begin-$offset", p.text)
                            p.mention != null -> withLink(LinkAnnotation.Clickable("user-$begin-$offset", linkStyle) { onUser(p.mention) }) { append(p.text) }
                            p.link.isNotBlank() -> withLink(LinkAnnotation.Clickable("link-$begin-$offset", linkStyle) {
                                if (parseTiebaLink(p.link) is TiebaLink.Thread) onThreadLink(p.link)
                                else if (p.link.startsWith("https://")) runCatching { uriHandler.openUri(p.link) }
                            }) { append(p.text.ifBlank { p.link }) }
                            else -> append(p.text)
                        }
                    }
                }
                if (text.isNotBlank()) SelectionContainer { Text(text, inlineContent = inline, style = style, modifier = Modifier.padding(vertical = Design.space2)) }
            }
        }
    }
}

@Composable
private fun PostThumbnails(parts: List<ContentPart>, start: Int, sources: List<ImageSource>, threadId: String,
    onImage: (ImageGallery) -> Unit) {
    val target = LocalTouchTarget.current
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = Design.space4)) {
        val columns = if (parts.size > 1 && maxWidth >= target * 2 + Design.space4) 2 else 1
        val width = if (columns == 2) (maxWidth - Design.space4) / 2 else maxWidth
        Column(verticalArrangement = Arrangement.spacedBy(Design.space4)) {
            parts.chunked(columns).forEachIndexed { row, cells ->
                Row(horizontalArrangement = Arrangement.spacedBy(Design.space4)) {
                    cells.forEachIndexed { cell, part ->
                        val index = start + row * columns + cell
                        val label = thumbnailLabel(part)
                        val ratio = if (columns == 1) previewRatio(part.ratio) else 1f
                        val source = sources[index]
                        Box(Modifier.width(width).height((width / ratio).coerceAtLeast(target)).clip(Design.media)) {
                            PostImage(source.url(ImageQuality.Medium), modifier = Modifier.matchParentSize()
                                .clickable(role = Role.Button, onClickLabel = "查看原图") { onImage(ImageGallery(sources, index, threadId)) },
                                accessibilityLabel = "第 ${index + 1} 张图片，共 ${sources.size} 张${label?.let { "，$it" }.orEmpty()}")
                            if (label != null) Text(label, Modifier.align(Alignment.BottomEnd).padding(Design.space4)
                                .background(MaterialTheme.colorScheme.surface, Design.badge)
                                .clearAndSetSemantics {}.padding(horizontal = Design.space4, vertical = Design.space2),
                                color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}
