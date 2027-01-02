package dev.hydrogen.tieba.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.heading
import dev.hydrogen.tieba.ui.theme.LocalVisualStyle
import dev.hydrogen.tieba.ui.theme.PixelStepShape
import dev.hydrogen.tieba.ui.theme.HydrogenTokens
import dev.hydrogen.tieba.data.VisualStyle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.hydrogen.tieba.data.ContentFilters
import dev.hydrogen.tieba.data.ForumItem
import dev.hydrogen.tieba.data.Person
import dev.hydrogen.tieba.data.ThreadItem
import dev.hydrogen.tieba.data.VideoSource
import dev.hydrogen.tieba.data.IdentitySurface
import kotlinx.coroutines.flow.distinctUntilChanged

internal val LocalColoredHeader = androidx.compose.runtime.staticCompositionLocalOf { false }

@Composable
fun ScreenHeading(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    val colors = MaterialTheme.colorScheme
    val colored = LocalColoredHeader.current
    Row(Modifier.fillMaxWidth().background(if (colored) colors.primaryContainer else Color.Transparent)
        .heightIn(min = 58.dp).padding(start = if (onBack == null) 20.dp else 4.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) BubbleIconButton(onClick = onBack) { ThemeIcon(Icons.AutoMirrored.Outlined.ArrowBack, "返回") }
        Text(title, style = if (onBack == null) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f).semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = if (colored) colors.onPrimaryContainer else androidx.compose.material3.LocalContentColor.current)
        actions()
    }
}

internal fun shouldOfferNextPage(lastVisible: Int, total: Int): Boolean =
    lastVisible in 0 until total && lastVisible >= total - 3

@Composable
private fun AutoPage(scroll: LazyListState, feed: FeedState, next: () -> Unit) {
    val loadNext by rememberUpdatedState(next)
    LaunchedEffect(scroll, feed.page, feed.appendError, feed.loading, feed.loadingMore, feed.hasMore) {
        snapshotFlow {
            val layout = scroll.layoutInfo
            val last = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
            shouldOfferNextPage(last, layout.totalItemsCount)
        }.distinctUntilChanged().collect { nearEnd ->
            if (nearEnd && feed.threads.isNotEmpty() && !feed.loading && !feed.loadingMore && feed.hasMore && feed.appendError == null) loadNext()
        }
    }
}

@Composable
fun FeedThread(model: TiebaViewModel, thread: ThreadItem, onImage: (dev.hydrogen.tieba.data.ImageGallery) -> Unit, onRemove: (() -> Unit)? = null, onOpen: (() -> Unit)? = null, filtering: Boolean = false, recommendation: Boolean = false) {
    ThreadCard(thread, model.bookmarks.any { it.id == thread.id }, onOpen = onOpen ?: { model.openThread(thread.id, thread) },
        onSave = { model.toggleBookmark(thread) }, onImage = onImage, onLike = { model.like(thread) },
        busy = model.pending != null, liking = model.pending == "like:${thread.id}:", cloudSaving = model.pending == "cloud:${thread.id}",
        onForum = { model.openForum(thread.forum) }, onAuthor = { model.openUser(thread.author) }, onCloud = { model.cloudSave(thread) }, onRemove = onRemove,
        cloudSaved = model.cloudSaved[thread.id] == true,
        onHide = if (filtering) ({ model.hideThread(thread) }) else null,
        onBlockAuthor = if (filtering && thread.author.id.isNotBlank()) ({ model.blockAuthor(thread.author) }) else null,
        onBlockForum = if (filtering && thread.forum.isNotBlank()) ({ model.blockForum(thread.forum) }) else null,
        excerptLines = if (recommendation) model.recommendationLines else 2,
        mediaFraction = if (recommendation) model.recommendationMediaPercent / 100f else 1f,
        compactHeader = recommendation)
}

@Composable
private fun rememberVisibleThreads(threads: List<ThreadItem>, filters: ContentFilters): List<ThreadItem> =
    remember(threads, filters) {
        if (filters.threads.isEmpty() && filters.forums.isEmpty() && filters.users.isEmpty()) threads
        else threads.filterNot(filters::hides)
    }

private enum class StreamTab(val label: String) { Recommendation("推荐"), Following("关注"), Hot("热门") }

@Composable
private fun FeedSelector(tabs: List<StreamTab>, selected: StreamTab, shape: Shape, onSelect: (StreamTab) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val sign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    val slide = animateFloatAsState(tabs.indexOf(selected).coerceAtLeast(0).toFloat(),
        if (LocalMotionEnabled.current) spring(dampingRatio = .9f, stiffness = LocalMotionTiming.current.stiffness(630f)) else tween(0),
        label = "信息流选中")
    Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).widthIn(max = 420.dp)
        .fillMaxWidth().clip(shape).background(colors.surfaceContainer).padding(3.dp)) {
        Box(Modifier.matchParentSize()) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(1f / tabs.size)
                .graphicsLayer { translationX = sign * size.width * slide.value }
                .background(colors.primaryContainer, shape))
        }
        Row(Modifier.fillMaxWidth().selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
            for (tab in tabs) {
                val active = selected == tab
                val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                Box(Modifier.weight(1f).heightIn(min = LocalTouchTarget.current).clip(shape)
                    .selectable(active, interactionSource = source, indication = androidx.compose.foundation.LocalIndication.current,
                        role = Role.Tab) { onSelect(tab) }.pressMotion(source)
                    .padding(horizontal = 4.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
                    Text(tab.label, style = MaterialTheme.typography.titleSmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        color = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun FeedHeaderAction(icon: ImageVector, label: String, shape: Shape, onClick: () -> Unit, enabled: Boolean = true) {
    CompactBubbleButton(onClick = onClick, enabled = enabled, shape = shape,
        contentPadding = PaddingValues(8.dp), visualMinHeight = 44.dp) {
        ThemeIcon(icon, label, Modifier.size(28.dp))
    }
}

@Composable
fun StreamScreen(
    model: TiebaViewModel, modifier: Modifier, feedScroll: LazyListState, followingScroll: LazyListState, hotScroll: LazyListState,
    onSearch: () -> Unit, onImage: (dev.hydrogen.tieba.data.ImageGallery) -> Unit, bottomPadding: PaddingValues,
    autoHideHeader: Boolean = true,
) {
    val preferences = model.discoveryPreferences
    val selected = when {
        model.hotSelected -> StreamTab.Hot
        model.followingSelected -> StreamTab.Following
        else -> StreamTab.Recommendation
    }
    val tabs = buildList {
        if (preferences.recommendation) add(StreamTab.Recommendation)
        if (preferences.following) add(StreamTab.Following)
        add(StreamTab.Hot)
    }
    val busy = when (selected) {
        StreamTab.Hot -> model.hotLoading || model.hotForumsLoading
        StreamTab.Following -> model.following.loading || model.following.loadingMore
        StreamTab.Recommendation -> model.stream.loading
    }
    val refresh: () -> Unit = {
        when (selected) {
            StreamTab.Hot -> model.refreshHotFeed()
            StreamTab.Following -> if (model.account.loggedIn) model.loadFollowing(true) else model.login()
            StreamTab.Recommendation -> model.loadStream(true)
        }
    }
    val header = rememberBrowsingHeaderState(autoHideHeader)
    val actionShape = if (LocalVisualStyle.current == VisualStyle.Pixel) PixelStepShape else HydrogenTokens.pill
    Box(modifier) {
        Column(Modifier.fillMaxSize().nestedScroll(header.connection)) {
            BrowsingHeader(header) {
                ScreenHeading("氢贴吧", actions = {
                    FeedHeaderAction(Icons.Outlined.Search, "搜索吧名或帖子链接", actionShape, onClick = onSearch)
                    FeedHeaderAction(Icons.Outlined.Refresh, "刷新${selected.label}", actionShape, onClick = refresh, enabled = !busy)
                })
                if (preferences.userLookup || preferences.hotEntry) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (preferences.userLookup) BubbleTextButton(onClick = model::openUserLookup) { Text("按 UID 查人") }
                        if (preferences.hotEntry) BubbleTextButton(onClick = model::selectHotFeed) { Text("热榜") }
                    }
                }
                FeedSelector(tabs, selected, actionShape) { tab ->
                    if (tab == StreamTab.Hot) model.selectHotFeed() else model.selectFeed(tab == StreamTab.Following)
                }
            }
            val timing by rememberUpdatedState(LocalMotionTiming.current)
            val motion by rememberUpdatedState(LocalMotionEnabled.current)
            AnimatedContent(targetState = selected, transitionSpec = {
                if (!motion) EnterTransition.None togetherWith ExitTransition.None
                else tabFadeTransition(timing, HydrogenMotion.ExitDuration)
            }, label = "信息流切换") { tab ->
                when (tab) {
                    StreamTab.Hot -> HotFeedScreen(model, hotScroll, bottomPadding)
                    StreamTab.Following -> ThreadFeedPane(model, true, model.following, followingScroll, bottomPadding, onImage)
                    StreamTab.Recommendation -> ThreadFeedPane(model, false, model.stream, feedScroll, bottomPadding, onImage)
                }
            }
        }
        if (preferences.floatingRefresh) {
            Box(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = bottomPadding.calculateBottomPadding() + 16.dp)) {
                FloatingActionButton(onClick = { if (!busy) refresh() }, shape = actionShape) {
                    ThemeIcon(Icons.Outlined.Refresh, "刷新动态")
                }
            }
        }
    }
}

@Composable
private fun ThreadFeedPane(
    model: TiebaViewModel, following: Boolean, feed: FeedState, scroll: LazyListState,
    bottomPadding: PaddingValues, onImage: (dev.hydrogen.tieba.data.ImageGallery) -> Unit,
) {
    val load: (Boolean) -> Unit = { refresh -> if (following) model.loadFollowing(refresh) else model.loadStream(refresh) }
    val visible = rememberVisibleThreads(feed.threads, model.contentFilters)
    val videoQueue = remember(visible) {
        visible.filter { it.video.isNotBlank() || it.videoCover.isNotBlank() }
            .map { VideoSource(it.video, it.videoCover, it.title, it.id, it.forum) }
    }
    if (visible.isNotEmpty() && !feed.manualPaging) AutoPage(scroll, feed) { load(false) }
    RefreshableList(feed.loading, { load(true) }, hasContent = feed.threads.isNotEmpty()) {
        LazyColumn(state = scroll, contentPadding = tabContentPadding(bottomPadding)) {
            if (feed.error != null && feed.threads.isNotEmpty()) item(key = "refresh-error") { RefreshFailure(feed.error) { load(true) } }
            if (feed.loading && feed.threads.isEmpty()) item { LoadingRow(if (following) "正在读取关注吧帖子" else "正在加载贴吧推荐") }
            if (!feed.loading && !feed.loadingMore && feed.threads.isEmpty()) item {
                when {
                    following && !model.account.loggedIn -> {
                        if (model.account.loading) LoadingRow("正在确认账号状态")
                        else EmptyState("登录后查看关注吧", "这里显示你关注的吧发布的帖子。", action = "登录", onAction = model::login)
                    }
                    feed.error != null -> EmptyState("帖子暂时无法加载", feed.error, action = "重试") { load(true) }
                    feed.appendError != null -> EmptyState("部分关注吧加载失败", feed.appendError)
                    following && feed.page > 0 && feed.hasMore -> EmptyState("本批关注吧暂无帖子", "可以继续查看其他关注吧。")
                    else -> EmptyState(if (following) "暂时没有关注吧帖子" else "暂时没有推荐内容", "去逛吧找感兴趣的内容。", action = "去逛吧") {
                        model.navigateTab(HomeTab.Browse)
                    }
                }
            }
            if (visible.isEmpty() && feed.threads.isNotEmpty()) item {
                EmptyState("当前内容已被本机过滤", "可以加载下一页，或到设置 → 阅读与媒体 → 本机内容过滤管理。")
            }
            items(visible, key = { it.id }, contentType = { "thread" }) {
                CompositionLocalProvider(LocalOpenVideo provides { source -> model.previewVideo(source, videoQueue) }) {
                    FeedThread(model, it, onImage, filtering = true, recommendation = !following)
                }
            }
            if (feed.threads.isNotEmpty() || (following && feed.page > 0 && (feed.hasMore || feed.appendError != null))) {
                item(key = "page-footer") {
                    PaginationFooter(feed.loadingMore, feed.appendError.takeIf { feed.threads.isNotEmpty() }, feed.hasMore) { load(false) }
                }
            }
        }
    }
}

@Composable
fun ForumScreen(model: TiebaViewModel, modifier: Modifier, scroll: LazyListState, onSearch: () -> Unit, onImage: (dev.hydrogen.tieba.data.ImageGallery) -> Unit, feed: FeedState = model.feed,
    forumName: String = model.forum, sort: dev.hydrogen.tieba.data.ForumSort = model.forumSort, autoHideHeader: Boolean = true) {
    val header = rememberBrowsingHeaderState(autoHideHeader)
    val visible = rememberVisibleThreads(feed.threads, model.contentFilters)
    val (pinned, regular) = remember(visible) { visible.partition { it.pinned } }
    var pinnedExpanded by rememberSaveable(forumName) { mutableStateOf(false) }
    Column(modifier.nestedScroll(header.connection)) {
        BrowsingHeader(header) {
        ScreenHeading("${forumName}吧", onBack = model::closeForum, actions = {
            BubbleIconButton(onClick = { model.forumInfoOpen = true }) { ThemeIcon(Icons.Outlined.Info, "查看吧资料") }
            BubbleIconButton(onClick = onSearch, visualSize = 44.dp) { ThemeIcon(Icons.Outlined.Search, "吧内搜索", Modifier.size(28.dp)) }
            BubbleIconButton(onClick = { model.loadForum(true) }, enabled = !feed.loading, visualSize = 44.dp) { ThemeIcon(Icons.Outlined.Refresh, "刷新帖子", Modifier.size(28.dp)) }
        })
        }
        if (visible.isNotEmpty()) AutoPage(scroll, feed) { model.loadForum() }
        RefreshableList(feed.loading, { model.loadForum(true) }, hasContent = feed.threads.isNotEmpty()) {
        LazyColumn(state = scroll, contentPadding = PaddingValues(bottom = 110.dp)) {
            item {
                Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = .5f)).padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${forumName}吧", style = MaterialTheme.typography.headlineSmall,
                            modifier = Modifier.heightIn(min = LocalTouchTarget.current).bubbleBackground().padding(horizontal = 8.dp).clickable { model.forumInfoOpen = true }.wrapContentHeight())
                        Text(if (feed.members > 0) "${compactNumber(feed.members)} 人关注 · ${sort.label}" else "来自百度贴吧的讨论",
                            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 7.dp))
                    }
                    FilledTonalButton(onClick = model::followForum, enabled = model.pending == null && feed.forumId.isNotBlank() && !feed.loading,
                        modifier = Modifier.heightIn(min = LocalTouchTarget.current)) { Text(if (model.pending?.startsWith("follow:") == true) "处理中" else if (feed.followed) "已关注" else "关注") }
                }
            }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    dev.hydrogen.tieba.data.ForumSort.entries.forEach { sort ->
                        BubbleFilterChip(selected = model.forumSort == sort, onClick = { model.changeForumSort(sort) }, label = { Text(sort.label) }, modifier = Modifier.heightIn(min = LocalTouchTarget.current))
                    }
                }
            }
            if (feed.error != null && feed.threads.isNotEmpty()) item(key = "refresh-error") { RefreshFailure(feed.error) { model.loadForum(true) } }
            if (feed.loading && feed.threads.isEmpty()) item { LoadingRow() }
            if (!feed.loading && feed.threads.isEmpty()) item {
                val message = feed.error
                if (message != null) EmptyState("帖子暂时无法加载", message, action = "重试", onAction = { model.loadForum(true) })
                else EmptyState("这个吧暂时没有可显示的帖子", "可以切换排序，或稍后再来看看。")
            }
            if (pinned.isNotEmpty()) item(key = "pinned-toggle") {
                BubbleTextButton(onClick = { pinnedExpanded = !pinnedExpanded }, modifier = Modifier.fillMaxWidth()) {
                    Text("置顶 ${pinned.size} 篇 · ${if (pinnedExpanded) "收起" else "展开"}")
                }
            }
            if (pinnedExpanded) items(pinned, key = { it.id }, contentType = { "thread" }) { FeedThread(model, it, onImage, filtering = true) }
            if (visible.isEmpty() && feed.threads.isNotEmpty()) item {
                EmptyState("当前内容已被本机过滤", "可以加载下一页，或到阅读设置中取消屏蔽。")
            }
            items(regular, key = { it.id }, contentType = { "thread" }) { FeedThread(model, it, onImage, filtering = true) }
            if (feed.threads.isNotEmpty()) item(key = "page-footer") { PaginationFooter(feed.loadingMore, feed.appendError, feed.hasMore) { model.loadForum() } }
        }
        }
    }
}

@Composable
fun ForumRow(forum: ForumItem, onOpen: () -> Unit) {
    Row(Modifier.fillMaxWidth().navigationBubble().pressableRow(onClick = onOpen).padding(horizontal = 20.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        PersonAvatar(Person(name = forum.name, avatar = forum.avatar), Modifier.size(49.dp))
        Column(Modifier.weight(1f).padding(horizontal = 13.dp)) {
            Text("${forum.name}吧", style = MaterialTheme.typography.titleMedium)
            if (forum.description.isNotBlank()) Text(forum.description, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        ThemeIcon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun DiscoverScreen(model: TiebaViewModel, modifier: Modifier, scroll: LazyListState, onSearch: () -> Unit, bottomPadding: PaddingValues, autoHideHeader: Boolean = true) {
    val state = model.discovery
    val followed = state.page?.followed.orEmpty()
    val recommended = state.page?.recommended.orEmpty()
    val header = rememberBrowsingHeaderState(autoHideHeader)
    Column(modifier.nestedScroll(header.connection)) {
        BrowsingHeader(header) {
        ScreenHeading("逛吧", actions = { BubbleIconButton(onClick = model::loadDiscovery, enabled = !state.loading, visualSize = 44.dp) { ThemeIcon(Icons.Outlined.Refresh, "刷新关注和推荐吧", Modifier.size(28.dp)) } })
        }
        RefreshableList(state.loading, model::loadDiscovery, hasContent = state.hasContent) {
        LazyColumn(state = scroll, contentPadding = tabContentPadding(bottomPadding)) {
            item(key = "browse-intro") {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Row(Modifier.pressableRow(onClick = onSearch).heightIn(min = LocalTouchTarget.current)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ThemeIcon(Icons.Outlined.Search, null, Modifier.size(21.dp)); Text("搜索感兴趣的吧 / 打开帖子", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                ForumSignInPanel(model)
            }
            state.error?.let { message -> item(key = "browse-error") {
                if (state.hasContent) RefreshFailure(message, onRetry = model::loadDiscovery)
                else EmptyState("关注和推荐吧未能加载", message, action = "重试", onAction = model::loadDiscovery)
            } }
            if (followed.isNotEmpty() || state.showEmptySections) item(key = "follow-heading") {
                SectionLabel("我关注的吧")
            }
            if (state.loading && !state.hasContent) item(key = "browse-loading") { LoadingRow("正在加载关注和推荐吧") }
            items(followed, key = { "follow:${it.id}:${it.name}" }) { ForumRow(it) { model.openForum(it.name) } }
            if (state.showEmptySections && followed.isEmpty()) item(key = "follow-empty") {
                Text(if (model.account.loggedIn) "暂时没有可显示的关注吧" else "登录百度账号后同步关注的吧",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(20.dp))
                if (!model.account.loggedIn) BubbleTextButton(onClick = model::login, modifier = Modifier.padding(horizontal = 10.dp).heightIn(min = LocalTouchTarget.current)) { Text("登录百度账号") }
            }
            if (model.recentForums.isNotEmpty()) item(key = "browse-recent") {
                SectionLabel("最近浏览")
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    model.recentForums.forEach { name -> BubbleAssistChip(onClick = { model.openForum(name) }, label = { Text(name) }, modifier = Modifier.heightIn(min = LocalTouchTarget.current)) }
                }
            }
            if (recommended.isNotEmpty() || state.showEmptySections) item(key = "recommend-heading") {
                SectionLabel("推荐吧")
            }
            items(recommended, key = { "recommend:${it.id}:${it.name}" }) { ForumRow(it) { model.openForum(it.name) } }
            if (state.showEmptySections && recommended.isEmpty()) item(key = "recommend-empty") {
                Text("暂时没有推荐吧", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(20.dp))
            }
        }
        }
    }
}

@Composable
fun SectionLabel(label: String) {
    Text(label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp).semantics { heading() })
}

@Composable
fun MenuRow(icon: ImageVector, title: String, subtitle: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().navigationBubble().pressableRow(onClick = onClick).heightIn(min = maxOf(LocalTouchTarget.current, 62.dp)).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        ThemeIcon(icon, null, Modifier.size(23.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f).padding(horizontal = 13.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        ThemeIcon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun ProfileScreen(model: TiebaViewModel, modifier: Modifier, bottomPadding: PaddingValues) {
    var coverMenu by remember { mutableStateOf(false) }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let(model::replaceProfileCover)
    }
    val localCover = model.localProfileCover
    ProfileCanvas(localCover.ifBlank { model.account.profile?.backgroundImage.orEmpty() }, modifier) {
    Column(Modifier.fillMaxSize()) {
        // A single settings entry, in the list below. The header has no duplicate.
        ScreenHeading("我的", actions = {
            Box {
                BubbleIconButton(onClick = { coverMenu = true }, enabled = !model.profileCoverBusy) {
                    if (model.profileCoverBusy) AppCircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else ThemeIcon(Icons.Outlined.Wallpaper, "更换主页背景")
                }
                BubbleDropdownMenu(coverMenu, { coverMenu = false }) {
                    BubbleMenuItem(text = { Text("选择本机背景图片") }, onClick = {
                        coverMenu = false; coverPicker.launch(photoPickerRequest())
                    })
                    BubbleMenuItem(text = { Text("恢复贴吧主页背景") }, enabled = localCover.isNotBlank(), onClick = {
                        coverMenu = false; model.resetProfileCover()
                    })
                }
            }
        })
        Column(Modifier.verticalScroll(rememberScrollState()).padding(tabContentPadding(bottomPadding))) {
            Column(Modifier.padding(horizontal = 22.dp)) {
                val a = model.account
                ProfileIdentityRow(a, { model.openPanel(PanelKind.People) }, { model.openPanel(PanelKind.Fans) })
                Text(if (a.loading) "正在确认账号" else a.name.ifBlank { "连接熟悉的百度账号" }, style = MaterialTheme.typography.headlineSmall)
                PersonBadges(a.identity, IdentitySurface.Profile)
                Text(if (a.loggedIn) "百度贴吧账号 · 已连接" else "登录后同步你的贴吧日常", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 7.dp))
                a.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
                a.profileError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                if (a.loggedIn) {
                    if (a.profile?.introduction?.isNotBlank() == true) Text(a.profile.introduction, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
                }
                if (!a.loggedIn) Button(onClick = model::login, enabled = !a.loading, modifier = Modifier.padding(top = 15.dp).heightIn(min = LocalTouchTarget.current)) { Text("百度账号登录") }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ProfileShortcut(if (model.account.loggedIn) PostActionIcons.CloudSave else PostActionIcons.LocalSave, "收藏", Modifier.weight(1f)) { if (model.account.loggedIn) model.openPanel(PanelKind.Cloud) else model.collection = "收藏" }
                ProfileShortcut(PostActionIcons.Heart, "点赞", Modifier.weight(1f)) { model.collection = "点赞" }
                ProfileShortcut(Icons.Outlined.History, "浏览历史", Modifier.weight(1f)) { model.collection = "浏览历史" }
                ProfileShortcut(PostActionIcons.Comment, "我的评论", Modifier.weight(1f)) { model.openPanel(PanelKind.Comments) }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ProfileShortcut(Icons.Outlined.Article, "我的帖子", Modifier.weight(1f)) { model.openPanel(PanelKind.Threads) }
                ProfileShortcut(Icons.Outlined.Edit, "编辑资料", Modifier.weight(1f)) { model.openPanel(PanelKind.EditProfile) }
                ProfileShortcut(Icons.Outlined.Forum, "管理我的吧", Modifier.weight(1f)) { model.openPanel(PanelKind.Forums) }
                ProfileShortcut(Icons.Outlined.AdminPanelSettings, "吧务管理", Modifier.weight(1f)) { model.openPanel(PanelKind.Moderation) }
            }
            HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.outlineVariant)
            MenuRow(Icons.Outlined.Settings, "设置", "主题色、阅读与账号") { model.settingsOpen = true }
            Text("轻一点，离讨论近一点。", color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(24.dp))
        }
    }
    }
}

@Composable
private fun ProfileShortcut(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    val shape = if (LocalVisualStyle.current == VisualStyle.Pixel) PixelStepShape else MaterialTheme.shapes.medium
    Column(modifier.fillMaxHeight().heightIn(min = maxOf(72.dp, LocalTouchTarget.current))
        .clip(shape).background(MaterialTheme.colorScheme.surface).pressableRow(onClick = onClick)
        .padding(horizontal = 4.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        ThemeIcon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
fun CollectionScreen(model: TiebaViewModel, type: String, modifier: Modifier, onImage: (dev.hydrogen.tieba.data.ImageGallery) -> Unit) {
    val isHistory = type == "浏览历史"
    val threads = if (isHistory) model.history else model.bookmarks
    var managing by remember(type) { mutableStateOf(false) }
    var selected by remember(type) { mutableStateOf(emptySet<String>()) }
    var confirmAll by remember(type) { mutableStateOf(false) }
    var confirmSelection by remember(type) { mutableStateOf<Set<String>?>(null) }
    val allIds = remember(threads) { threads.mapTo(mutableSetOf()) { it.id } }
    val currentSelection = selected intersect allIds
    val inSelection = isHistory && managing && threads.isNotEmpty()
    val exitSelection = { managing = false; selected = emptySet() }

    BackHandler(enabled = inSelection && model.pageRoute == "collection:$type", onBack = exitSelection)
    Column(modifier) {
        ScreenHeading(if (type == "收藏") "本地收藏" else type, onBack = {
            if (inSelection) exitSelection() else model.collection = null
        }, actions = {
            if (isHistory && threads.isNotEmpty()) {
                BubbleTextButton(onClick = { if (inSelection) exitSelection() else managing = true }) {
                    Text(if (inSelection) "完成" else "管理")
                }
            }
        })
        if (type == "收藏" && model.account.loggedIn) BubbleTextButton(onClick = { model.openPanel(PanelKind.Cloud) }) { Text("查看百度云收藏") }
        if (isHistory && threads.isNotEmpty()) {
            if (inSelection) {
                FlowRow(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("已选 ${currentSelection.size} 项", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 8.dp))
                    BubbleTextButton(onClick = { selected = if (currentSelection == allIds) emptySet() else allIds }) {
                        Text(if (currentSelection == allIds) "取消全选" else "全选")
                    }
                    BubbleTextButton(enabled = currentSelection.isNotEmpty(), onClick = { confirmSelection = currentSelection }) {
                        Text("删除所选", color = if (currentSelection.isEmpty()) Color.Unspecified else MaterialTheme.colorScheme.error)
                    }
                }
            } else {
                BubbleTextButton(onClick = { confirmAll = true }) { Text("清空本机浏览历史") }
            }
        }
        if (type == "点赞") {
            EmptyState("点赞记录尚在接入", "点赞操作仍使用百度贴吧接口。完整的账号点赞记录将在后续版本接入，不使用本地记录冒充。")
            return@Column
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 100.dp)) {
            if (threads.isEmpty()) item { EmptyState(if (type == "收藏") "把喜欢的讨论留下来" else "这里还没有浏览记录",
                if (type == "收藏") "点击帖子下方的书签，保存到这台设备。云收藏在百度账号中单独保存。" else "看过的帖子会留在这里。") }
            items(threads, key = { it.id }) { thread ->
                if (inSelection) {
                    HistorySelectionRow(thread, thread.id in currentSelection) { checked ->
                        selected = if (checked) currentSelection + thread.id else currentSelection - thread.id
                    }
                } else {
                    FeedThread(model, thread, onImage, if (isHistory) ({ model.removeHistory(thread.id) }) else null)
                }
            }
        }
    }
    if (confirmAll) {
        AlertDialog(onDismissRequest = { confirmAll = false }, title = { Text("清空本机浏览历史？") },
            text = { Text("清空后无法恢复，不影响百度账号上的记录。") },
            confirmButton = { BubbleTextButton(onClick = { model.clearHistory(); confirmAll = false }) { Text("清空") } },
            dismissButton = { BubbleTextButton(onClick = { confirmAll = false }) { Text("取消") } })
    }
    confirmSelection?.let { ids ->
        AlertDialog(onDismissRequest = { confirmSelection = null }, title = { Text("删除选中的 ${ids.size} 条浏览记录？") },
            text = { Text("这些记录会从本机浏览历史移除。") },
            confirmButton = { BubbleTextButton(onClick = { model.removeHistory(ids); confirmSelection = null; exitSelection() }) { Text("删除") } },
            dismissButton = { BubbleTextButton(onClick = { confirmSelection = null }) { Text("取消") } })
    }
}

@Composable
private fun HistorySelectionRow(thread: ThreadItem, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = LocalTouchTarget.current)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onChecked)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Column(Modifier.weight(1f)) {
            Text(thread.title.ifBlank { thread.excerpt.ifBlank { "帖子 ${thread.id}" } },
                style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (thread.forum.isNotBlank()) Text("${thread.forum.removeSuffix("吧")}吧", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
fun MessagesScreen(model: TiebaViewModel, modifier: Modifier, bottomPadding: PaddingValues) {
    NativeInbox(model, modifier, bottomPadding)
}
