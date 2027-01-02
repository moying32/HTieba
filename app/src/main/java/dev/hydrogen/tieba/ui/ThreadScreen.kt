package dev.hydrogen.tieba.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.hydrogen.tieba.data.ImageGallery
import dev.hydrogen.tieba.data.PostItem
import dev.hydrogen.tieba.data.ReplySort
import dev.hydrogen.tieba.data.ThreadItem
import dev.hydrogen.tieba.data.floorLabel
import dev.hydrogen.tieba.ui.theme.HydrogenTokens as Design
import dev.hydrogen.tieba.ui.theme.ThreadTokens as PostDesign
import dev.hydrogen.tieba.ui.theme.LocalVisualStyle
import dev.hydrogen.tieba.ui.theme.actionShape
import dev.hydrogen.tieba.ui.theme.currentDesign
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
fun ThreadScreen(model: TiebaViewModel, modifier: Modifier, onImage: (ImageGallery) -> Unit,
    state: ReadingState? = model.reading, bottomInset: Dp = 0.dp) {
    val reading = state ?: return
    val scroll = key(reading.id) { rememberLazyListState() }
    val context = LocalContext.current
    var more by remember(reading.id) { mutableStateOf(false) }
    var reportOfficial by rememberSaveable(reading.id) { mutableStateOf(false) }
    if (reportOfficial) OfficialReportDialog(reading.id, onDismiss = { reportOfficial = false },
        openWeb = { model.officialThread(reading.id) })
    var jump by rememberSaveable(reading.id) { mutableStateOf(false) }
    var pageText by rememberSaveable(reading.id) { mutableStateOf("") }
    var consumedPositionRequest by rememberSaveable(reading.id) { mutableLongStateOf(0) }
    var sortPositionRequest by rememberSaveable(reading.id) { mutableLongStateOf(-1) }
    var prependAnchor by rememberSaveable(reading.id) { mutableStateOf<String?>(null) }
    var prependFromPage by rememberSaveable(reading.id) { mutableIntStateOf(0) }
    val title = reading.summary?.title.orEmpty().trim()
    val forum = reading.summary?.forum.orEmpty().trim()
    val root = remember(reading.posts) { reading.posts.firstOrNull { it.floor == 1 } }
    val loaded = reading.posts.isNotEmpty()
    val refreshError = reading.error?.takeIf { loaded }
    val canLoadEarlier = loaded && reading.firstLoadedPage > 1
    val hasPoll = reading.summary?.poll != null
    val rows = remember(reading.posts, root, title, refreshError, reading.loading, canLoadEarlier, hasPoll) {
        ThreadRows.keys(root?.id, reading.posts.filter { it.floor != 1 }.map(PostItem::id), title.isNotBlank(),
            refreshError != null, reading.loading, canLoadEarlier, hasPoll = hasPoll)
    }
    val postsByKey = remember(reading.posts) { reading.posts.associateBy { ThreadRows.postKey(it.id) } }
    DisposableEffect(scroll, reading.id, model.reading?.id == reading.id) {
        val readPosition = {
            val layout = scroll.layoutInfo
            val posts = layout.visibleItemsInfo.filter { (it.key as? String)?.startsWith("post:") == true }
            val top = posts.firstOrNull()
            // Prefer a complete row near the top when the preceding row contains asynchronously sized media.
            val visible = posts.firstOrNull { it.offset in 0..(layout.viewportEndOffset / 2) } ?: top
            val id = (visible?.key as? String)?.removePrefix("post:").orEmpty()
            id to -(visible?.offset ?: 0)
        }
        if (model.reading?.id == reading.id) model.visiblePost = readPosition
        onDispose { if (model.visiblePost === readPosition) model.visiblePost = null }
    }
    LaunchedEffect(reading.id, reading.positionRequest, reading.loading, rows) {
        if (!reading.loading && reading.positionRequest > consumedPositionRequest) {
            val sortIndex = rows.indexOf(ThreadRows.Sort)
            val index = if (reading.positionRequest == sortPositionRequest && sortIndex >= 0) sortIndex
                else ThreadRows.position(rows, reading.restoredPostId.ifBlank { reading.targetPostId }, reading.firstLoadedPage > 1)
            if (index != null) {
                scroll.scrollToItem(index, reading.restoreOffset)
                consumedPositionRequest = reading.positionRequest
            }
        }
    }
    LaunchedEffect(reading.firstLoadedPage, reading.loadingMore, rows) {
        val anchor = prependAnchor
        if (anchor != null && !reading.loadingMore) {
            // LazyColumn preserves its first visible key across insertions. On the last
            // prepend the button row disappears; preserve the first visible reply instead.
            if (reading.firstLoadedPage < prependFromPage && !canLoadEarlier) {
                rows.indexOf(anchor).takeIf { it >= 0 }?.let { scroll.scrollToItem(it) }
            }
            prependAnchor = null
        }
    }
    LaunchedEffect(scroll, reading.id, reading.page, reading.appendError, reading.loading, reading.loadingMore, reading.hasMore) {
        if (!loaded || reading.loading || reading.loadingMore || !reading.hasMore || reading.appendError != null) return@LaunchedEffect
        snapshotFlow {
            val layout = scroll.layoutInfo
            layout.totalItemsCount > 0 && (layout.visibleItemsInfo.lastOrNull()?.index ?: -1) >= layout.totalItemsCount - 3
        }.distinctUntilChanged().collect { nearEnd ->
            if (nearEnd && model.reading?.id == reading.id) model.loadReplies()
        }
    }
    val goBack = model::closeThread
    val navigationInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Column(modifier.background(MaterialTheme.colorScheme.background).padding(bottom = maxOf(bottomInset, navigationInset))) {
        if (model.pending?.startsWith("resolve-reply:") == true) {
            AppLinearProgressIndicator(Modifier.fillMaxWidth())
            Text("正在核对回复楼层…", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = Design.pageInset))
        }
        Row(Modifier.widthIn(max = Design.readingWidth).fillMaxWidth().align(Alignment.CenterHorizontally)
            .padding(horizontal = Design.space8), verticalAlignment = Alignment.CenterVertically) {
            DetailIconButton(Icons.AutoMirrored.Outlined.ArrowBack, "返回", onClick = goBack)
            val forumAction = if (forum.isBlank()) Modifier else Modifier.clip(Design.control)
                .clickable(role = Role.Button, onClickLabel = "查看吧信息") { model.openForum(forum) }
            Box(Modifier.weight(1f).heightIn(min = LocalTouchTarget.current).then(forumAction)
                .padding(horizontal = Design.space4, vertical = Design.space4), contentAlignment = Alignment.CenterStart) {
                Text(forum.takeIf(String::isNotBlank)?.let { "${it}吧" } ?: "帖子详情",
                    style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Box {
                DetailIconButton(PostActionIcons.More, "帖子选项", onClick = { more = true })
                BubbleDropdownMenu(more, { more = false }) {
                    BubbleMenuItem(text = { Text(if (reading.onlyAuthor) "查看全部楼层" else "只看楼主") }, leadingIcon = { ThemeIcon(Icons.Outlined.PersonOutline, null, Modifier.size(19.dp)) }, onClick = { more = false; model.toggleOnlyAuthor() })
                    BubbleMenuItem(text = { Text("跳转到页码") }, leadingIcon = { ThemeIcon(Icons.Outlined.FindInPage, null, Modifier.size(19.dp)) }, onClick = { more = false; pageText = ""; jump = true })
                    if (root != null && root.content.any { it.isPostThumbnail() }) {
                        BubbleMenuItem(text = { Text("保存主帖全部图片") }, leadingIcon = { ThemeIcon(Icons.Outlined.Image, null, Modifier.size(19.dp)) }, onClick = {
                            more = false
                            val sources = root.content.filter { it.isPostThumbnail() }.map { it.imageSource ?: dev.hydrogen.tieba.data.ImageSource(it.image) }
                            model.floorImageDownloads.show(sources, reading.id)
                        })
                    }
                    BubbleMenuItem(text = { Text("刷新帖子") }, leadingIcon = { ThemeIcon(Icons.Outlined.Refresh, null, Modifier.size(19.dp)) }, enabled = !reading.loading, onClick = { more = false; model.loadReplies(true) })
                    BubbleMenuItem(text = { Text("分享帖子") }, leadingIcon = { PostActionIcon(PostActionIcons.Share, null) }, onClick = {
                        more = false
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, "${title.takeIf { it.isNotBlank() }?.plus("\n").orEmpty()}https://tieba.baidu.com/p/${reading.id}")
                        }
                        context.startActivity(Intent.createChooser(intent, "分享帖子"))
                    })
                    if (!model.accountReadOnly && dev.hydrogen.tieba.data.validCommunityUid(reading.id)) {
                        BubbleMenuItem(text = { Text("到百度贴吧举报") }, leadingIcon = { PostActionIcon(PostActionIcons.Report, null) }, onClick = { more = false; reportOfficial = true })
                    }
                    if (reading.id.isNotBlank()) {
                        val hidden = reading.id.trim() in model.contentFilters.threads
                        BubbleMenuItem(text = { Text(if (hidden) "取消隐藏此帖" else "在本机列表隐藏此帖") }, leadingIcon = { ThemeIcon(if (hidden) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff, null, Modifier.size(19.dp)) }, onClick = {
                            more = false
                            if (hidden) model.restoreHiddenThread(reading.id) else model.hideThread(reading.id, title)
                        })
                    }
                    val cloudSaved = model.cloudSaved[reading.id] == true
                    BubbleMenuItem(text = { Text(if (cloudSaved) "移出百度云收藏" else "收藏到百度账号") },
                        leadingIcon = { PostActionIcon(if (cloudSaved) PostActionIcons.CloudSaved else PostActionIcons.CloudSave, null) },
                        enabled = !model.accountReadOnly && model.pending == null && reading.summary != null, onClick = {
                            more = false; reading.summary?.let { model.cloudSave(it, model.cloudSaved[it.id] == true) }
                        })
                }
            }
        }
        ThreadDivider()
        Box(Modifier.widthIn(max = Design.readingWidth).fillMaxWidth().weight(1f).align(Alignment.CenterHorizontally)) {
            RefreshableList(reading.loading, { model.loadReplies(true) }, hasContent = loaded) {
                LazyColumn(Modifier.fillMaxSize(), state = scroll, contentPadding = PaddingValues(
                    start = Design.pageInset, end = Design.pageInset, bottom = Design.space16)) {
                    items(rows, key = { it }, contentType = { if (it.startsWith("post:")) "post" else it }) { row ->
                        when (row) {
                            ThreadRows.RefreshError -> RefreshFailure(checkNotNull(refreshError)) { model.loadReplies(true) }
                            ThreadRows.Heading -> ThreadTitle(title)
                            ThreadRows.Poll -> reading.summary?.let { ThreadPollCard(model, it) }
                            ThreadRows.Sort -> {
                                ThreadDivider()
                                Column(Modifier.padding(top = Design.space8)) {
                                    val summary = reading.summary
                                    Text(if (summary?.repliesKnown == true) "回复 · ${compactNumber(summary.replies.toLong())}" else "回复",
                                        style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Design.space4)) {
                                        ReplySort.entries.forEach { sort ->
                                            ReplyOrderOption(sort, isSelected = reading.sort == sort, onClick = {
                                                if (reading.sort != sort) {
                                                    sortPositionRequest = reading.positionRequest + 1
                                                    model.changeReplySort(sort)
                                                }
                                            })
                                        }
                                    }
                                }
                            }
                            ThreadRows.Earlier -> FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Design.space4)) {
                                BubbleTextButton(onClick = { model.jumpToPage(1) }, enabled = !reading.loading && !reading.loadingMore) { Text("回到原帖开头") }
                                BubbleTextButton(onClick = {
                                    val visible = scroll.layoutInfo.visibleItemsInfo
                                    prependAnchor = if (visible.firstOrNull()?.key == ThreadRows.Earlier) {
                                        visible.firstOrNull { (it.key as? String)?.startsWith("post:") == true }?.key as? String
                                            ?: rows.dropWhile { it != ThreadRows.Earlier }.firstOrNull { it.startsWith("post:") }
                                    } else null
                                    prependFromPage = reading.firstLoadedPage
                                    model.loadEarlierReplies()
                                }, enabled = !reading.loading && !reading.loadingMore) { Text("加载此前楼层") }
                            }
                            ThreadRows.Loading -> LoadingRow("正在打开帖子")
                            ThreadRows.Empty -> {
                                if (reading.error != null) EmptyState("帖子暂时无法加载", reading.error, action = "重试", onAction = { model.loadReplies(true) })
                                else EmptyState("帖子暂时没有可显示的内容", "可以在百度贴吧查看原帖。")
                                BubbleTextButton(onClick = { model.officialThread(reading.id) }, modifier = Modifier.fillMaxWidth()) { Text("在原帖查看") }
                            }
                            ThreadRows.Footer -> {
                                if (root != null && reading.posts.none { it.floor != 1 } && !reading.hasMore && !reading.loading) {
                                    Text(if (reading.onlyAuthor) "暂时没有其他楼主回复" else "暂时没有可显示的回复",
                                        modifier = Modifier.padding(vertical = Design.space12), color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodySmall)
                                }
                                PaginationFooter(reading.loadingMore, reading.appendError, reading.hasMore) { model.loadReplies(refresh = reading.page == 0) }
                            }
                            else -> postsByKey[row]?.let { post ->
                                val original = post.floor == 1
                                if (original && title.isNotBlank()) ThreadTitle(title)
                                if (!original) ThreadDivider()
                                if (post.id == reading.targetPostId) PositionLabel("消息所在位置")
                                CommentBlock(post, reading.summary?.author?.id.orEmpty().ifBlank { root?.author?.id.orEmpty() },
                                    model.largeText, onImage = onImage, onThreadLink = model::navigateInput, onUser = model::openUser,
                                    videoThreadId = reading.id, onAuthor = { model.openUser(post.author) }, onDiscussion = { model.openFloor(post) },
                                    onLike = { reading.summary?.let { model.like(it, post.takeUnless { original }) } },
                                    onReply = { model.openComposer(post.takeUnless { original }) }, busy = model.accountReadOnly || model.pending != null,
                                    liking = model.pending == "like:${reading.id}:${if (original) "" else post.id}",
                                    showActions = !original && reading.summary != null, filters = model.contentFilters, downloads = model.floorImageDownloads)
                            }
                        }
                    }
                }
            }
        }
    }
    if (jump) AlertDialog(onDismissRequest = { jump = false }, title = { Text("跳转到页码") }, text = {
        AppTextField(pageText, { pageText = it.filter(Char::isDigit).take(6) }, label = { Text("每页 20 层，当前第 ${reading.page.coerceAtLeast(1)} 页") }, singleLine = true)
    }, confirmButton = { BubbleTextButton(onClick = { pageText.toIntOrNull()?.let { model.jumpToPage(it) }; jump = false }, enabled = (pageText.toIntOrNull() ?: 0) > 0) { Text("跳转") } },
        dismissButton = { BubbleTextButton(onClick = { jump = false }) { Text("取消") } })
}

@Composable
private fun ReplyOrderOption(sort: ReplySort, isSelected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = currentDesign.actionShape(LocalVisualStyle.current)
    Box(Modifier.sizeIn(minWidth = LocalTouchTarget.current, minHeight = LocalTouchTarget.current)
        .clip(shape).selectable(isSelected, role = Role.RadioButton, onClick = onClick), contentAlignment = Alignment.Center) {
        Row(Modifier.background(if (isSelected) colors.primaryContainer else colors.surface, shape)
            .padding(horizontal = Design.space8, vertical = Design.space4),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Design.space4)) {
            if (isSelected) ThemeIcon(Icons.Outlined.Check, null, Modifier.size(Design.space12), tint = colors.onPrimaryContainer)
            Text(sort.label, style = MaterialTheme.typography.labelLarge,
                color = if (isSelected) colors.onPrimaryContainer else colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun ThreadTitle(title: String) {
    Text(title, style = PostDesign.title.apply(MaterialTheme.typography.titleLarge),
        modifier = Modifier.padding(top = Design.space16, bottom = Design.space4).semantics { heading() })
}

@Composable
private fun PositionLabel(label: String) {
    Text(label, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.padding(top = Design.space8))
}

@Composable
fun ReadingActions(thread: ThreadItem, saved: Boolean, onSave: () -> Unit, onReply: () -> Unit, onLike: () -> Unit, busy: Boolean, liking: Boolean) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
        ThreadDivider()
        BoxWithConstraints(Modifier.widthIn(max = Design.readingWidth).fillMaxWidth().align(Alignment.CenterHorizontally)
            .navigationBarsPadding().padding(horizontal = Design.pageInset, vertical = Design.space4)) {
            val target = LocalTouchTarget.current
            val density = LocalDensity.current
            val replyWidth = with(density) { (Design.controlLabel.size * 3).sp.toDp() } + Design.space24
            val canShareRow = maxWidth >= target * 2 + replyWidth + Design.space8
            val secondary: @Composable () -> Unit = {
                DetailIconButton(if (saved) PostActionIcons.LocalSaved else PostActionIcons.LocalSave,
                    if (saved) "取消本地收藏" else "收藏到本机", onSave, selected = saved)
                DetailIconButton(if (thread.liked) PostActionIcons.HeartSelected else PostActionIcons.Heart,
                    buildString {
                        append(if (thread.liked) "取消帖子点赞" else "给帖子点赞")
                        if (thread.likesKnown && thread.likes > 0) append("，${compactNumber(thread.likes.toLong())} 个赞")
                    }, onLike, enabled = !busy, selected = thread.liked, busy = liking)
            }
            val reply: @Composable (Modifier) -> Unit = { modifier ->
                Button(onClick = onReply, enabled = !busy, modifier = modifier.heightIn(min = target),
                    shape = currentDesign.actionShape(LocalVisualStyle.current),
                    contentPadding = PaddingValues(horizontal = Design.space8, vertical = Design.space4)) {
                    Text("写评论", style = MaterialTheme.typography.labelLarge)
                }
            }
            if (canShareRow) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Design.space4),
                verticalAlignment = Alignment.CenterVertically) { secondary(); reply(Modifier.weight(1f)) }
            else Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Design.space4)) {
                Row(horizontalArrangement = Arrangement.spacedBy(Design.space4)) { secondary() }
                reply(Modifier.fillMaxWidth())
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FloorSheet(model: TiebaViewModel, onImage: (ImageGallery) -> Unit) {
    val floor = model.floor ?: return
    val floorScroll = key(floor.parent.id) { rememberLazyListState() }
    var located by rememberSaveable(floor.parent.id, floor.targetPostId) { mutableStateOf(false) }
    LaunchedEffect(floor.posts, floor.targetPostId) {
        val index = floor.posts.indexOfFirst { it.id == floor.targetPostId }
        if (!located && floor.targetPostId.isNotBlank() && index >= 0) {
            floorScroll.scrollToItem(index + 1) // The parent is the only row before loaded replies.
            located = true
        }
    }
    val authorId = model.reading?.summary?.author?.id.orEmpty()
    val tid = model.reading?.id.orEmpty()
    val openUser: (dev.hydrogen.tieba.data.Person) -> Unit = { person ->
        if (person.id.isNotBlank()) model.closeFloor()
        model.openUser(person)
    }
    // Resolve height outside the popup to keep its drag/fling anchors stable.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val sheetHeight = maxHeight * .92f
        ModalBottomSheet(modifier = Modifier.height(sheetHeight), onDismissRequest = model::closeFloor,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), dragHandle = null,
            shape = Design.panel, containerColor = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(start = Design.pageInset, end = Design.space8), verticalAlignment = Alignment.CenterVertically) {
                    Text(floor.parent.floorLabel?.let { "${it}的讨论" } ?: "这条回复的讨论", style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f).semantics { heading() })
                    DetailIconButton(Icons.Outlined.Close, "关闭楼中楼", onClick = model::closeFloor)
                }
                ThreadDivider()
                LazyColumn(Modifier.weight(1f), state = floorScroll, contentPadding = PaddingValues(horizontal = Design.pageInset)) {
                    item(key = "parent") {
                        CommentBlock(floor.parent.copy(previewReplies = emptyList(), subReplies = 0), authorId, model.largeText,
                            onImage, model::navigateInput, {}, onUser = openUser, videoThreadId = tid,
                            onAuthor = { openUser(floor.parent.author) }, onReply = { model.openComposer(floor.parent) },
                            onLike = { model.reading?.summary?.let { model.like(it, floor.parent.takeUnless { p -> p.floor == 1 }) } },
                            busy = model.accountReadOnly || model.pending != null, liking = model.pending == "like:$tid:${if (floor.parent.floor == 1) "" else floor.parent.id}", filters = model.contentFilters, downloads = model.floorImageDownloads)
                    }
                    items(floor.posts, key = { ThreadRows.postKey(it.id) }) { post ->
                        ThreadDivider()
                        Column(Modifier.padding(start = Design.space8)) {
                            if (post.id == floor.targetPostId) PositionLabel("定位的回复")
                            CommentBlock(post, authorId, model.largeText, onImage, model::navigateInput, {}, nested = true,
                                onLike = { model.reading?.summary?.let { model.like(it, post) } }, onReply = { model.openComposer(floor.parent, post) },
                                busy = model.accountReadOnly || model.pending != null, onUser = openUser, videoThreadId = tid,
                                liking = model.pending == "like:$tid:${post.id}", onAuthor = { openUser(post.author) }, filters = model.contentFilters, downloads = model.floorImageDownloads)
                        }
                    }
                    if (floor.posts.isEmpty() && !floor.loading && floor.error == null) item(key = "empty") {
                        EmptyState("还没有可显示的回复", "可以回复这一楼，参与讨论")
                    }
                    item(key = "more") { PaginationFooter(floor.loading, floor.error, floor.hasMore, model::loadFloor) }
                }
                ThreadDivider()
                TextButton(onClick = { model.openComposer(floor.parent) }, enabled = !model.accountReadOnly && model.pending == null,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Design.pageInset).heightIn(min = LocalTouchTarget.current),
                    shape = currentDesign.actionShape(LocalVisualStyle.current),
                    contentPadding = PaddingValues(horizontal = Design.space8, vertical = Design.space4)) {
                    Text("回复这一楼", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
