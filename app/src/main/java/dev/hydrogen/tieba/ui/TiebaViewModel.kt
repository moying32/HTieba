package dev.hydrogen.tieba.ui

import android.app.Application
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.FontFamily
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.hydrogen.tieba.data.LocalStore
import dev.hydrogen.tieba.data.appendUnique
import dev.hydrogen.tieba.data.PostItem
import dev.hydrogen.tieba.data.ThemeMode
import dev.hydrogen.tieba.data.VisualStyle
import dev.hydrogen.tieba.data.ThreadItem
import dev.hydrogen.tieba.data.TiebaApi
import dev.hydrogen.tieba.data.AccountState
import dev.hydrogen.tieba.data.PublicActivityRecord
import dev.hydrogen.tieba.data.PublicActivityResult
import dev.hydrogen.tieba.data.indexedPublicReplies
import dev.hydrogen.tieba.data.searchSuggestions
import dev.hydrogen.tieba.data.submitPoll
import dev.hydrogen.tieba.data.verifiedSession
import dev.hydrogen.tieba.data.BaiduSession
import dev.hydrogen.tieba.data.LoginExpiredException
import dev.hydrogen.tieba.data.TiebaRejectedException
import dev.hydrogen.tieba.data.*
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

data class FeedState(
    val threads: List<ThreadItem> = emptyList(), val page: Int = 0, val hasMore: Boolean = true,
    val loading: Boolean = false, val loadingMore: Boolean = false, val error: String? = null, val members: Long = 0,
    val forumId: String = "", val followed: Boolean = false,
    val info: ForumInfo? = null,
    val cursor: String = "", val appendError: String? = null, val manualPaging: Boolean = false,
)
data class ReadingState(
    val id: String, val summary: ThreadItem? = null, val posts: List<PostItem> = emptyList(), val page: Int = 0,
    val hasMore: Boolean = true, val loading: Boolean = true, val loadingMore: Boolean = false, val error: String? = null,
    val onlyAuthor: Boolean = false,
    val positionRequest: Long = 0, val targetPostId: String = "",
    val firstLoadedPage: Int = 1,
    val postPages: Map<String, Int> = emptyMap(),
    val restoredPostId: String = "", val restoreOffset: Int = 0,
    val sort: ReplySort = ReplySort.Ascending, val appendError: String? = null,
)
typealias HomeTab = dev.hydrogen.tieba.data.HomeTab

data class GroupChatsState(val forum: String = "", val rooms: List<ChatRoom> = emptyList(), val room: ChatRoom? = null,
    val messages: List<ChatMessage> = emptyList(), val loading: Boolean = false, val loadingMore: Boolean = false,
    val hasMore: Boolean = false, val error: String? = null, val searched: Boolean = false)
data class FloorState(val parent: PostItem, val posts: List<PostItem> = emptyList(), val page: Int = 0,
    val loading: Boolean = true, val error: String? = null, val hasMore: Boolean = true, val targetPostId: String = "")
data class ComposerState(
    val thread: ThreadItem, val parent: PostItem? = null, val text: String = "", val sending: Boolean = false,
    val error: String? = null, val uncertain: Boolean = false, val owner: String = "guest", val target: PostItem? = null,
    val images: List<DraftImage> = emptyList(), val progress: String = "",
) {
    val hasContent get() = text.isNotBlank() || images.isNotEmpty()
    val draftKey get() = "$owner:${thread.id}:${parent?.id.orEmpty()}${target?.let { ":${it.id}" }.orEmpty()}"
}

enum class PanelKind(val label: String) { Threads("我的帖子"), Comments("我的评论"), Cloud("云收藏"),
    People("关注"), Fans("粉丝"), User("用户主页"), Forums("管理我的吧"), Moderation("吧务管理"), EditProfile("编辑资料"), Search("搜索"), Publish("发布帖子") }
data class PanelState(val key: Long, val kind: PanelKind, val uid: String = "", val loading: Boolean = true,
    val error: String? = null, val page: Int = 0, val hasMore: Boolean = false, val items: List<UserContent> = emptyList(),
    val people: List<UserProfile> = emptyList(), val profile: UserProfile? = null, val forums: List<ForumItem> = emptyList(),
    val query: String = "", val searchKind: SearchKind = SearchKind.Thread, val results: SearchPage = SearchPage(),
    val profileSection: ProfileSection = ProfileSection.Threads,
    val refreshing: Boolean = false, val appendFailed: Boolean = false, val searchAppendError: String? = null,
    val forumSearch: ForumSearchScope? = null, val forumMatches: List<ForumSearchMatch> = emptyList())
enum class ProfileSection(val label: String) { Threads("帖子"), Replies("回复"), Forums("关注的吧") }

internal data class InboxPage(val items: List<Notice> = emptyList(), val page: Int = 0,
    val hasMore: Boolean = false, val cursor: String = "0", val loading: Boolean = false,
    val refreshing: Boolean = false, val error: String? = null, val appendFailed: Boolean = false)

private data class SurfaceReturn(val forScreen: String, val tab: HomeTab, val panel: PanelState?, val reading: ReadingState?,
    val forum: String, val forumOpen: Boolean, val feed: FeedState, val collection: String?, val sort: ForumSort, val nativeChat: String?,
    val forumExtras: ForumExtrasSession?)

internal data class FontSettingsFeedback(val text: String, val isError: Boolean = false)

class TiebaViewModel(application: Application) : AndroidViewModel(application) {
    private val store = LocalStore(application)
    internal val signSchedule = dev.hydrogen.tieba.data.ForumSignSchedule(application)
    internal var signPreferencesOpen by mutableStateOf(false)
    private var pendingSignTile = false
    internal fun openSignTile() {
        if (account.loggedIn) openPanel(PanelKind.Forums) else pendingSignTile = true
    }
    internal var discoveryPreferences by mutableStateOf(DiscoveryPreferences(application))
        private set
    private val writePolicy = dev.hydrogen.tieba.data.AccountWritePolicy
    var accountReadOnly by mutableStateOf(writePolicy.readOnly)
        private set
    fun changeAccountReadOnly(value: Boolean) {
        writePolicy.readOnly = value
        accountReadOnly = value
        signSchedule.schedule()
    }
    private fun writableAction(): Boolean {
        if (!accountReadOnly) return true
        messages.tryEmit("全局只读模式已开启")
        return false
    }
    internal val floorImageDownloads = FloorImageDownloads(application, viewModelScope, ::resolveImageGallery)
    internal val stickers = StickerController(StickerCollection(application, store), viewModelScope)
    internal val readingBackup = ReadingBackupController(viewModelScope, application.contentResolver, store) {
        bookmarks = store.bookmarks()
        history = store.history()
    }
    private val updateRepository = UpdateRepository(application)
    internal val updates = UpdateController(viewModelScope, updateRepository,
        requireNotNull(AppVersion.parse(dev.hydrogen.tieba.BuildConfig.VERSION_NAME)),
        { updateRepository.skippedVersion }, { updateRepository.skippedVersion = it })
    var contentFilters by mutableStateOf(store.contentFilters)
        private set
    var showDecorativeBadges by mutableStateOf(store.showDecorativeBadges)
        private set
    var feedImageQuality by mutableStateOf(store.feedImageQuality)
        private set
    fun changeDecorativeBadges(value: Boolean) { store.showDecorativeBadges = value; showDecorativeBadges = value }
    fun changeFeedImageQuality(value: ImageQuality) { store.feedImageQuality = value; feedImageQuality = value }
    private fun saveFilters(value: ContentFilters) { store.contentFilters = value; contentFilters = value }
    fun hideThread(thread: ThreadItem) = hideThread(thread.id, thread.title)

    fun hideThread(id: String, title: String) {
        val before = contentFilters
        val after = before.hideThread(id, title)
        if (after == before) return
        saveFilters(after)
        if (after.threads != before.threads) messages.tryEmit("已在本机列表隐藏此帖，可在阅读设置中恢复")
    }

    fun restoreHiddenThread(id: String) {
        val after = contentFilters.restoreThread(id)
        if (after == contentFilters) return
        saveFilters(after)
        messages.tryEmit("已取消隐藏此帖")
    }
    fun blockAuthor(person: Person) {
        if (person.id.isBlank()) return
        saveFilters(contentFilters.copy(users = contentFilters.users + (person.id to person.name)))
        messages.tryEmit("已在本机屏蔽该作者的列表帖子")
    }
    fun blockForum(name: String) {
        if (name.isBlank()) return
        saveFilters(contentFilters.copy(forums = contentFilters.forums + name.trim()))
        messages.tryEmit("已在本机屏蔽${name}吧的列表帖子")
    }
    fun unblockAuthor(id: String) = saveFilters(contentFilters.copy(users = contentFilters.users - id))
    fun unblockForum(name: String) = saveFilters(contentFilters.copy(forums = contentFilters.forums - name))
    fun addCommentKeyword(input: String, regex: Boolean): String? {
        contentFilters.commentKeywordError(input, regex)?.let { return it }
        saveFilters(contentFilters.addCommentKeyword(input, regex))
        return null
    }

    fun removeCommentKeyword(rule: CommentKeyword) {
        saveFilters(contentFilters.copy(commentKeywords = contentFilters.commentKeywords - rule))
    }

    fun restoreHiddenThreads() {
        val count = contentFilters.threads.size
        if (count == 0) return
        saveFilters(contentFilters.restoreAllThreads())
        messages.tryEmit("已取消隐藏 $count 篇帖子")
    }
    internal val reminders = NoticeReminders(application)
    private var pendingNotice: NoticeDestination? = null
    internal fun requestNotice(destination: NoticeDestination) {
        if (pending != null || composer != null || publishing != null) {
            messages.tryEmit("有新的互动，请完成当前操作后在消息中查看")
            return
        }
        pendingTask = null
        pendingNotice = destination
        refreshAccount()
    }

    private fun openPendingNotice(result: AccountState) {
        val notice = pendingNotice ?: return
        pendingNotice = null
        if (!noticeOwnerActive(notice.owner, result, reminders.owner)) return
        if (composer != null || publishing != null || pending != null) {
            messages.tryEmit("有新的互动，请完成当前操作后在消息中查看")
            return
        }
        if (notice.thread.toLongOrNull()?.let { it > 0 } == true) {
            openThread(notice.thread)
            if (notice.post.toLongOrNull()?.let { it > 0 } == true) jumpToPage(1, notice.post, notice.floor)
        } else {
            if (reading != null) closeThread()
            navigateTab(HomeTab.Messages)
            if (notice.kind in visibleNotices) selectInboxKind(notice.kind)
        }
    }

    private val api = TiebaApi(store.installationId)
    internal val privacy = PrivacyController(store, api, viewModelScope) { account.takeIf { it.loggedIn }?.uid }
    private var noticePreferenceRevision by mutableIntStateOf(0)
    internal val visibleNotices: Set<NoticeKind>
        get() = visibleNoticeCache.value
    private val visibleNoticeCache = androidx.compose.runtime.derivedStateOf {
        noticePreferenceRevision
        store.visibleNotices(account.uid.ifBlank { "guest" })
    }
    internal fun changeNoticeVisibility(kind: NoticeKind, visible: Boolean) {
        store.setNoticeVisible(account.uid.ifBlank { "guest" }, kind, visible)
        noticePreferenceRevision++
    }
    private var inboxOwner by mutableStateOf("")
    private var inboxSelection by mutableStateOf<NoticeKind?>(null)
    private val inboxPages = mutableStateMapOf<NoticeKind, InboxPage>()
    private val inboxJobs = mutableMapOf<NoticeKind, Job>()
    internal val selectedInboxKind: NoticeKind?
        get() = inboxSelection.takeIf { inboxOwner == account.uid && it in visibleNotices }
            ?: store.lastNoticeKind(account.uid).takeIf { it in visibleNotices } ?: visibleNotices.firstOrNull()

    internal fun inboxPage(kind: NoticeKind): InboxPage? = inboxPages[kind].takeIf { inboxOwner == account.uid }

    internal fun selectInboxKind(kind: NoticeKind) {
        if (kind !in visibleNotices) return
        prepareInbox(account.uid)
        inboxSelection = kind
        store.setLastNoticeKind(account.uid, kind)
    }

    private fun prepareInbox(owner: String) {
        if (inboxOwner == owner) return
        inboxJobs.values.forEach { it.cancel() }
        inboxJobs.clear()
        inboxPages.clear()
        inboxSelection = null
        inboxOwner = owner
    }

    internal fun loadInbox(kind: NoticeKind, refresh: Boolean) {
        val owner = account.uid
        if (!account.loggedIn || kind !in visibleNotices) return
        prepareInbox(owner)
        val before = inboxPages[kind] ?: InboxPage()
        if (before.loading || (!refresh && !before.hasMore)) return
        val number = if (refresh) 1 else before.page + 1
        inboxPages[kind] = before.copy(loading = true, refreshing = refresh && before.page > 0, error = null)
        inboxJobs[kind] = viewModelScope.launch {
            try {
                val result = api.notices(kind, number, if (refresh) "0" else before.cursor)
                val merged = ((if (refresh) emptyList() else before.items) + result.items).distinctBy(Notice::inboxKey)
                if (isActive && account.uid == owner && inboxOwner == owner) inboxPages[kind] = InboxPage(
                    merged, number, result.hasMore && (refresh || merged.size > before.items.size || result.cursor != before.cursor), result.cursor)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (isActive && account.uid == owner && inboxOwner == owner) {
                    inboxPages[kind] = before.copy(error = friendly(error), appendFailed = !refresh)
                    expireIfNeeded(error)
                }
            }
        }
    }

    internal suspend fun forumSectionPage(id: String, name: String, section: ForumSection, page: Int) =
        api.forumSection(id, name, section, page)
    internal suspend fun forumBroadcasts(id: String, owner: String, before: Long) =
        api.forumBroadcasts(id, api.verifiedSession(owner), before)
    fun officialForum(name: String) {
        if (name.isNotBlank()) webUrl = Uri.parse("https://tieba.baidu.com/f").buildUpon()
            .appendQueryParameter("kw", name).build().toString()
    }
    internal suspend fun enterModeration(owner: String, name: String) = api.moderationAccess(owner, name)
    internal suspend fun moderationPosts(forum: ManagedForum, page: Int, good: Boolean): ForumPage =
        api.forum(forum.name, page, if (good) ForumSort.Good else ForumSort.Newest).also {
            if (it.forumId.isNotBlank() && it.forumId != forum.id) throw IOException("百度返回了不同的吧")
        }
    internal suspend fun moderationRecycle(owner: String, forum: ManagedForum, page: Int) =
        api.forumRecycle(owner, forum, page)
    internal suspend fun moderateRestore(owner: String, forum: ManagedForum, item: RemovedForumPost) {
        requireModerationWrite(owner)
        api.restoreForumPost(owner, forum, item)
    }
    internal suspend fun moderationBlocks(owner: String, forum: ManagedForum, page: Int) =
        api.forumBlocks(owner, forum, page)
    private fun requireModerationWrite(owner: String) {
        require(account.loggedIn && account.uid == owner) { "账号已变化，请重新打开吧务页" }
        require(!accountReadOnly) { "只读模式已开启，请在设置中关闭后再进行吧务操作" }
    }
    internal suspend fun moderatePost(owner: String, forum: ManagedForum, thread: ThreadItem, action: ForumPostAction) {
        requireModerationWrite(owner)
        api.moderateForumPost(owner, forum, thread, action)
    }
    internal suspend fun moderateAuthor(owner: String, forum: ManagedForum, thread: ThreadItem, days: Int, reason: String) {
        requireModerationWrite(owner)
        api.blockForumAuthor(owner, forum, thread, days, reason)
    }
    internal suspend fun moderateUnblock(owner: String, forum: ManagedForum, target: ForumBlock) {
        requireModerationWrite(owner)
        api.unblockForumUser(owner, forum, target)
    }
    internal fun openModerationWeb(forum: ManagedForum, page: OfficialModerationPage) {
        if (account.loggedIn) webUrl = page.url(forum)
    }
    internal fun explainModerationFailure(error: Exception): String {
        expireIfNeeded(error)
        return friendly(error)
    }
    internal val chats = ChatController(store, api, viewModelScope)
    internal val publishingForums = PublishingForumController(viewModelScope,
        { query, page -> api.search(query, SearchKind.Forum, page) }, { uid -> api.followedForums(uid) })
    override fun onCleared() { updates.close(); publishingForums.close(); chats.close(); super.onCleared() }
    private val themeStore = ThemePackStore(File(application.filesDir,"themes"))
    internal var scriptFontSettings by mutableStateOf(store.scriptFontSettings)
        private set
    private val importedFontStore = ImportedFontStore(File(application.filesDir, "fonts"))
    internal var importedFonts by mutableStateOf<List<ImportedFont>>(emptyList())
        private set
    private var importedFontFamilies by mutableStateOf<Map<String, FontFamily>>(emptyMap())
    internal var fontsLoading by mutableStateOf(true)
        private set
    internal var fontBusy by mutableStateOf(false)
        private set
    internal var fontFeedback by mutableStateOf<FontSettingsFeedback?>(null)
        private set
    internal fun fontLabel(script: FontScript): String = when (val selection = scriptFontSettings[script]) {
        is FontSelection.BuiltIn -> selection.font.label
        is FontSelection.Imported -> importedFonts.firstOrNull { it.id == selection.id }?.name ?: AppFont.Theme.label
    }
    internal fun loadedImportedFont(id: String) = importedFontFamilies[id]
    var customThemes by mutableStateOf(themeStore.all())
        private set
    var customTheme by mutableStateOf(customThemes.firstOrNull { it.id == store.customThemeId })
        private set
    var themeImportPreview by mutableStateOf<ThemePack?>(null)
        private set
    var themeBusy by mutableStateOf(false)
        private set
    var themeError by mutableStateOf<String?>(null)
        private set
    private var feedJob: Job? = null
    private var readingJob: Job? = null
    private var identityJob: Job? = null
    private val identities = mutableMapOf<Pair<String,String>,Person>()
    private var floorJob: Job? = null
    private var composerFloorReturn: FloorState? = null
    private var accountJob: Job? = null
    private var loggingOut = false
    private var interactionJob: Job? = null
    private var submissionJob: Job? = null
    private var submissionGeneration = 0L
    var cloudWrite by mutableStateOf<CloudWriteState?>(null)
        private set
    var cloudWriteVisible by mutableStateOf(false)
        private set
    var cloudSaved by mutableStateOf<Map<String, Boolean>>(emptyMap())
        private set
    private var panelJob: Job? = null
    private var chatJob: Job? = null
    var groupChats by mutableStateOf(GroupChatsState())
        private set
    private var returns = emptyList<SurfaceReturn>()
    var panel by mutableStateOf<PanelState?>(null)
        private set
    var publishing by mutableStateOf<PublishingDraft?>(null)
        private set
    var forumSort by mutableStateOf(ForumSort.Reply)
        private set
    private var forumInfoVisible by mutableStateOf(false)
    var forumInfoOpen: Boolean
        get() = forumInfoVisible
        set(open) {
            forumInfoVisible = open
            if (!open) dismissForumExtras()
        }
    private var forumExtrasSession by mutableStateOf<ForumExtrasSession?>(null)
    private val forumExtrasOwner: String? get() = account.uid.takeIf { account.loggedIn }
    internal val forumExtras: ForumExtrasSession?
        get() = forumExtrasSession?.takeIf { it.owner == forumExtrasOwner }

    internal fun openForumExtras(info: ForumInfo, section: ForumSection?) {
        if (!forumInfoOpen || !validCommunityUid(info.id) || feed.info?.id != info.id) return
        forumExtrasSession = ForumExtrasSession(info, section, forumExtrasOwner)
    }

    internal fun dismissForumExtras() { forumExtrasSession = null }

    internal fun openForumExtraThread(session: ForumExtrasSession, id: String) {
        if (forumInfoOpen && forumExtras === session && validCommunityUid(id)) openThread(id, null, session)
    }
    var searchHistory by mutableStateOf(store.searchHistory())
        private set
    var hotTopics by mutableStateOf<List<HotTopic>>(emptyList())
        private set
    var hotLoading by mutableStateOf(false)
        private set
    var hotError by mutableStateOf<String?>(null)
        private set
    private var hotJob: Job? = null
    var recommendationLines by mutableIntStateOf(store.recommendationLines)
        private set
    var recommendationMediaPercent by mutableIntStateOf(store.recommendationMediaPercent)
        private set
    fun changeRecommendationLines(value: Int) {
        store.recommendationLines = value
        recommendationLines = store.recommendationLines
    }
    fun changeRecommendationMediaPercent(value: Int) {
        store.recommendationMediaPercent = value
        recommendationMediaPercent = store.recommendationMediaPercent
    }
    var imageQuality by mutableStateOf(store.imageQuality)
        private set
    var video by mutableStateOf<VideoSource?>(null)
        private set
    var videoLoading by mutableStateOf(false)
        private set
    var videoError by mutableStateOf<String?>(null)
        private set
    var videoQueue by mutableStateOf(emptyList<VideoSource>())
        private set
    var videoIndex by mutableIntStateOf(0)
        private set
    private var videoJob: Job? = null
    fun changeImageQuality(value: ImageQuality) { store.imageQuality=value; imageQuality=value }
    suspend fun resolveImageGallery(gallery: ImageGallery): ImageGallery =
        gallery.withDetailImages(api.detail(gallery.threadId, 1))
    fun previewVideo(source: VideoSource) = previewVideo(source, emptyList())

    fun previewVideo(source: VideoSource, queue: List<VideoSource>) {
        val index = queue.indexOfFirst { it.threadId == source.threadId }
        videoQueue = if (index >= 0) queue else listOf(source)
        videoIndex = index.coerceAtLeast(0)
        loadVideo(videoQueue[videoIndex])
    }

    fun seekVideoPage(index: Int) {
        if (index == videoIndex || index !in videoQueue.indices) return
        videoIndex = index
        loadVideo(videoQueue[index])
    }

    fun retryVideo() {
        videoQueue.getOrNull(videoIndex)?.let(::loadVideo)
    }

    private fun loadVideo(source: VideoSource) {
        videoJob?.cancel()
        video = source
        videoError = null
        videoLoading=source.url.isBlank()
        if(!videoLoading) return
        videoJob=viewModelScope.launch {
            try {
                require(source.threadId.isNotBlank()) { "贴吧未返回视频播放地址" }
                val detail=api.detail(source.threadId,1)
                val url=detail.thread.video.ifBlank { detail.posts.flatMap { it.content }.firstOrNull { it.video.isNotBlank() }?.video.orEmpty() }
                require(url.isNotBlank()) { "贴吧未返回可直接播放的视频地址，请在原帖查看" }
                if (isActive) video = source.copy(url = url)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isActive) videoError = friendly(e)
            } finally {
                if (isActive) videoLoading = false
            }
        }
    }

    fun closeVideo() {
        videoJob?.cancel()
        video = null
        videoQueue = emptyList()
        videoLoading = false
        videoError = null
    }
    private var hotLoaded = false
    private var hotForumsLoaded = false
    internal var hotForums by mutableStateOf<List<ForumRanking>>(emptyList())
        private set
    var hotForumsLoading by mutableStateOf(false)
        private set
    var hotForumsError by mutableStateOf<String?>(null)
        private set

    fun refreshHotFeed() {
        loadHotTopics()
        loadHotForums()
    }

    private fun loadHotForums() {
        if (hotForumsLoading) return
        hotForumsLoading = true
        hotForumsError = null
        viewModelScope.launch {
            try {
                val byCategory = hotForums.associateBy { it.category }
                val ranked = api.hotForumRankings()
                val missing = ranked.filter { it.forums.isEmpty() }
                hotForums = ranked.map { if (it.forums.isEmpty()) byCategory[it.category] ?: it else it }
                hotForumsLoaded = missing.isEmpty()
                hotForumsError = if (missing.isEmpty()) null else missing.joinToString("、") { it.category } + "榜单暂时无法刷新"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                hotForumsError = friendly(e)
            } finally {
                hotForumsLoading = false
            }
        }
    }

    fun loadHotTopics() {
        if(hotLoading) return
        hotLoading=true; hotError=null
        hotJob=viewModelScope.launch {
            try { hotTopics=api.hotTopics(); hotLoaded = true
            } catch(e: CancellationException) { throw e
            } catch(e: Exception) { hotError=friendly(e)
            } finally { hotLoading=false }
        }
    }
    var textScale by mutableStateOf(store.textScale)
        private set
    var interfaceScale by mutableStateOf(store.interfaceScale)
        private set
    var profileCoverRevision by mutableIntStateOf(0)
        private set
    var profileCoverBusy by mutableStateOf(false)
        private set
    val localProfileCover: String get() {
        profileCoverRevision
        return store.profileCover(account.uid.ifBlank { "guest" })
    }
    fun replaceProfileCover(uri: Uri) {
        if (profileCoverBusy) return
        val owner = account.uid.ifBlank { "guest" }
        profileCoverBusy = true
        viewModelScope.launch {
            var imported: File? = null
            var saved = false
            try {
                val file = ProfileCoverStore.import(getApplication(), uri) { imported = it }
                val previous = store.profileCover(owner)
                store.setProfileCover(owner, file.absolutePath)
                saved = true
                profileCoverRevision++
                if (previous.isNotBlank()) withContext(Dispatchers.IO) { File(previous).delete() }
                messages.tryEmit("已更换本机主页背景")
            } catch (e: CancellationException) { throw e }
              catch (e: Exception) { messages.tryEmit(e.message ?: "背景更换失败，请重试") }
            finally {
                if (!saved) imported?.delete()
                profileCoverBusy = false
            }
        }
    }
    fun resetProfileCover() {
        val owner = account.uid.ifBlank { "guest" }
        val previous = store.profileCover(owner)
        store.setProfileCover(owner, "")
        profileCoverRevision++
        viewModelScope.launch(Dispatchers.IO) { if (previous.isNotBlank()) File(previous).delete() }
        messages.tryEmit("已恢复贴吧主页背景")
    }
    var tab by mutableStateOf(HomeTab.Feed)
    private var settingsVisible by mutableStateOf(false)
    var settingsOpen: Boolean
        get() = settingsVisible
        set(value) { navigate(if (value) PageAction.Open else PageAction.Back) { settingsVisible = value } }
    private var selectedCollection by mutableStateOf<String?>(null)
    var collection: String?
        get() = selectedCollection
        set(value) { navigate(if (value == null) PageAction.Back else PageAction.Open) { selectedCollection = value } }
    var forumOpen by mutableStateOf(false)
    var stream by mutableStateOf(FeedState())
        private set
    internal var discovery by mutableStateOf(DiscoveryUiState())
        private set
    private val discoveryRequests = DiscoveryRequestGate()
    var forumSignState by mutableStateOf(ForumSignState())
        private set
    private var signStatusJob: Job? = null
    private data class SignSnapshot(val owner: String, val day: String, val readAt: Long, val forums: List<ForumItem>)
    private var signSnapshot: SignSnapshot? = null
        private set
    private var streamJob: Job? = null
    private var followingJob: Job? = null
    private var followingQueue = emptyList<FollowedForumCursor>()
    var hotSelected by mutableStateOf(false)
        private set
    var followingSelected by mutableStateOf(!discoveryPreferences.recommendation)
        private set
    var following by mutableStateOf(FeedState())
        private set
    private var discoveryJob: Job? = null
    var history by mutableStateOf(store.history())
        private set
    var forum by mutableStateOf(store.lastForum)
        private set
    var recentForums by mutableStateOf(store.recentForums())
        private set
    var feed by mutableStateOf(FeedState())
        private set
    var reading by mutableStateOf<ReadingState?>(null)
        private set
    var bookmarks by mutableStateOf(store.bookmarks())
        private set
    var theme by mutableStateOf(store.theme)
        private set
    var visualStyle by mutableStateOf(store.visualStyle)
        private set
    var largeText by mutableStateOf(store.largeText)
        private set
    var richEffects by mutableStateOf(store.richEffects)
        private set
    var glassTransparency by mutableFloatStateOf(store.glassTransparency)
        private set
    var navigationFadeEnabled by mutableStateOf(store.navigationFadeEnabled)
        private set
    private var customNavigationFadeTransparency by mutableStateOf(store.navigationFadeTransparency)
    val navigationFadeTransparency: Float
        get() = resolveNavigationFadeTransparency(glassTransparency, customNavigationFadeTransparency)
    var glassPalette by mutableStateOf(store.glassPalette)
        private set
    var accentColor by mutableStateOf(customTheme?.let(store::customAccent) ?: store.accentColor)
        private set
    var motionSpeed by mutableStateOf(store.motionSpeed)
        private set
    var reduceMotion by mutableStateOf(store.reduceMotion)
        private set
    var autoHideNavigation by mutableStateOf(store.autoHideNavigation)
        private set
    var account by mutableStateOf(AccountState())
        private set
    var pending by mutableStateOf<String?>(null)
        private set
    var interactionError by mutableStateOf<String?>(null)
        private set
    fun dismissInteractionError() { interactionError = null }
    var composer by mutableStateOf<ComposerState?>(null)
        private set
    var webUrl by mutableStateOf<String?>(null)
    var floor by mutableStateOf<FloorState?>(null)
        private set
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 8)

    init {
        stickers.reload()
        if (customTheme == null) store.customThemeId = null
        restoreFonts()
        loadStream(true)
    }

    internal var pageNavigation by mutableStateOf(PageNavigation())
        private set
    internal val pageRoute: String get() = when {
        reading != null -> "thread:${reading!!.id}"
        settingsOpen -> "settings"
        panel != null -> "panel:${panel!!.key}"
        collection != null -> "collection:$collection"
        forumOpen -> "forum:$forum"
        tab == HomeTab.Messages && chats.selected != null -> "chat:${chats.selected}"
        else -> "tab:${tab.name}"
    }
    private inline fun navigate(action: PageAction, block: () -> Unit) {
        pendingTask = null
        pendingNotice = null
        val from = pageRoute
        block()
        val to = pageRoute
        if (from != to) pageNavigation = PageNavigation(pageNavigation.sequence + 1, from, to, action)
    }
    internal fun back(gesture: Boolean = false) = navigate(if (gesture) PageAction.GestureBack else PageAction.Back) {
        when {
            reading != null -> closeThread()
            settingsOpen -> settingsOpen = false
            panel != null -> closePanel()
            collection != null -> collection = null
            forumOpen -> closeForum()
            chats.selected != null && tab == HomeTab.Messages -> closeNativeChat()
            else -> navigateTab(HomeTab.Feed)
        }
    }

    fun navigateTab(value: HomeTab) = navigate(PageAction.Tab) {
        if (value == HomeTab.Compose) { openPublishing(); return }
        panelJob?.cancel()
        settingsOpen = false; collection = null; forumOpen = false; forumInfoOpen = false; panel = null; returns = emptyList()
        tab = value
        if (value == HomeTab.Browse) requestDiscovery(manual = false)
    }

    fun loadStream(refresh: Boolean = false) {
        if (!refresh && (stream.loading || stream.loadingMore || !stream.hasMore)) return
        streamJob?.cancel()
        val page = if (refresh) 1 else stream.page + 1
        stream = stream.copy(loading = refresh, loadingMore = !refresh, error = if (refresh) null else stream.error,
            appendError = if (refresh) stream.appendError else null)
        streamJob = viewModelScope.launch {
            try {
                val result = api.personalized(page)
                val previous = stream.threads
                val threads = (if (refresh) emptyList() else previous).appendUnique(result.threads, ThreadItem::id)
                stream = FeedState(threads = threads,
                    page = page, hasMore = result.hasMore && (refresh || threads !== previous), error = if (refresh) null else stream.error)
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) { stream = stream.copy(loading = false, loadingMore = false,
                    error = if (refresh) friendly(e) else stream.error,
                    appendError = if (refresh) stream.appendError else friendly(e)) }
        }
    }

    fun selectFeed(follows: Boolean) {
        hotSelected = false
        followingSelected = follows
        if (follows && account.loggedIn && following.page == 0 && !following.loading) loadFollowing(true)
    }

    fun selectHotFeed() {
        hotSelected = true
        if (!hotLoaded && !hotLoading) loadHotTopics()
        if (!hotForumsLoaded && !hotForumsLoading) loadHotForums()
    }

    private fun resetFollowing() {
        followingJob?.cancel()
        followingQueue = emptyList()
        following = FeedState()
    }

    fun loadFollowing(refresh: Boolean = false) {
        if (!account.loggedIn || account.uid.isBlank()) return
        val current = following
        if (current.loading || current.loadingMore || (!refresh && !current.hasMore)) return
        val owner = account.uid
        val restart = refresh || current.page == 0
        following = current.copy(loading = restart, loadingMore = !restart,
            error = null, appendError = null)
        followingJob = viewModelScope.launch {
            try {
                val queue = if (restart) {
                    orderFollowedForums(api.followedForums(owner), history, recentForums).map { FollowedForumCursor(it) }
                } else followingQueue
                val batch = readFollowedForumBatch(queue) { cursor ->
                    api.forum(cursor.forum.name, cursor.page, ForumSort.Newest)
                }
                if (!account.loggedIn || owner != account.uid) return@launch
                val base = if (restart && (batch.firstError == null || batch.threads.isNotEmpty())) emptyList() else current.threads
                val threads = base.appendUnique(batch.threads, ThreadItem::id)
                followingQueue = batch.remaining
                val partialError = batch.firstError?.let {
                    "有 ${batch.failures} 个关注吧加载失败。${friendly(it)}"
                }
                following = FeedState(threads = threads, page = if (restart) 1 else current.page + 1,
                    hasMore = batch.remaining.isNotEmpty(), appendError = partialError,
                    manualPaging = !restart && threads.size == current.threads.size)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                expireIfNeeded(e)
                if (account.loggedIn && owner == account.uid) {
                    following = current.copy(loading = false, loadingMore = false,
                        error = if (restart) friendly(e) else null, appendError = if (restart) null else friendly(e))
                }
            }
        }
    }

    fun loadDiscovery() = requestDiscovery(manual = true)

    private fun requestDiscovery(manual: Boolean) {
        val loading = discovery.start(manual) ?: return
        val generation = discoveryRequests.next()
        discovery = loading
        discoveryJob = viewModelScope.launch {
            try {
                val result = api.discovery()
                if (discoveryRequests.accepts(generation)) discovery = loading.success(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (discoveryRequests.accepts(generation)) discovery = loading.failure(friendly(e))
            }
        }
    }

    private fun resetDiscovery(state: DiscoveryUiState = DiscoveryUiState()) {
        discoveryRequests.invalidate()
        discoveryJob?.cancel()
        discovery = state
    }

    private fun reloadDiscoveryForAccount() {
        resetDiscovery()
        loadDiscovery()
    }

    private fun openTiebaLink(link: TiebaLink) {
        webUrl = null
        when (link) {
            is TiebaLink.Thread -> if (reading?.id != link.id) openThread(link.id)
            is TiebaLink.Forum -> if (!forumOpen || forum != link.name || reading != null || panel != null) openForum(link.name)
        }
    }

    internal fun openSharedLink(input: String) {
        val link = parseTiebaLink(input)
        if (link != null) openTiebaLink(link)
        else if (dev.hydrogen.tieba.data.parsePublicUid(input) != null) openUid(input)
        else messages.tryEmit("未找到可打开的贴吧链接或用户 UID")
    }

    internal var userLookupOpen by mutableStateOf(false)
    internal fun openUserLookup() { userLookupOpen = true }
    internal fun openUid(input: String): Boolean {
        val uid = dev.hydrogen.tieba.data.parsePublicUid(input, allowBare = true) ?: return false
        userLookupOpen = false
        openPanel(PanelKind.User, uid)
        return true
    }

    internal suspend fun suggestions(query: String, forum: Boolean) = api.searchSuggestions(query, forum)

    internal suspend fun publicActivity(uid: String, usePublicIndex: Boolean): PublicActivityResult {
        val records = mutableListOf<PublicActivityRecord>()
        val coverage = mutableListOf<String>()
        for (topics in listOf(true, false)) {
            val label = if (topics) "主题帖" else "回帖"
            var more = false
            try {
                for (page in 1..5) {
                    val result = api.userContents(uid, topics, page, publicOnly = true)
                    result.items.filter { !it.deleted }.forEach { item ->
                        records += PublicActivityRecord(topics, item.thread.id, item.postId, item.thread.forum,
                            item.thread.title, item.text, item.thread.timestamp)
                    }
                    more = result.hasMore
                    if (!more) break
                }
                coverage += "$label：${when {
                    more -> "已读取前 5 页，仍有更多"
                    !topics && records.none { !it.topic } -> "贴吧接口未返回回帖，实际记录可能更多"
                    else -> "已读到接口末页"
                }}"
            } catch (cancel: CancellationException) { throw cancel }
            catch (error: Exception) { coverage += "$label：${friendly(error)}" }
        }
        if (usePublicIndex) {
            var readPages = 0
            var readRows = 0
            try {
                for (page in 1..5) {
                    val rows = api.indexedPublicReplies(uid, page)
                    if (rows.isEmpty()) break
                    records += rows
                    readRows += rows.size
                    readPages++
                }
                coverage += "eztb 索引：读取 $readPages 页、$readRows 条回帖，覆盖范围以索引为准"
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { coverage += "eztb 索引：查询暂不可用，已保留读取的 $readRows 条记录" }
        }
        return PublicActivityResult(records.distinctBy { row ->
            listOf(row.topic, row.thread, if (row.topic) "" else row.post.ifBlank { "${row.timestamp}:${row.body}" })
        }, coverage)
    }

    fun navigateInput(input: String) {
        val value = input.trim()
        if (value.isEmpty()) return
        parseTiebaLink(value)?.let { openTiebaLink(it); return }
        dev.hydrogen.tieba.data.parsePublicUid(value)?.let { openUid(it); return }
        searchThreadTarget(value, SearchKind.Thread)?.let { openTiebaLink(TiebaLink.Thread(it)); return }
        if (value.contains("://")) { messages.tryEmit("请输入吧名或贴吧帖子链接"); return }
        openForum(value.removeSuffix("吧").ifBlank { value })
    }

    fun openForum(name: String) = navigate(PageAction.Open) {
        rememberSurface("forum")
        closeFloor()
        readingJob?.cancel()
        reading = null
        panel = null; forumInfoOpen = false; forumSort = ForumSort.Reply
        forumOpen = true
        settingsOpen = false; collection = null
        forum = name
        feed = FeedState()
        loadForum(refresh = true)
    }

    fun loadForum(refresh: Boolean = false) {
        if (!refresh && (feed.loading || feed.loadingMore || !feed.hasMore)) return
        feedJob?.cancel()
        val target = forum
        val sort = forumSort
        val page = if (refresh) 1 else feed.page + 1
        feed = feed.copy(loading = refresh, loadingMore = !refresh, error = if (refresh) null else feed.error,
            appendError = if (refresh) feed.appendError else null)
        feedJob = viewModelScope.launch {
            try {
                val result = api.forum(target, page, sort)
                if (target != forum || sort != forumSort) return@launch
                val previous = feed.threads
                val threads = (if (refresh) emptyList() else previous).appendUnique(result.threads, ThreadItem::id)
                feed = FeedState(
                    threads = threads,
                    page = page, hasMore = result.hasMore && (refresh || threads !== previous),
                    members = if (refresh) result.members else feed.members,
                    forumId = if (refresh) result.forumId else feed.forumId,
                    followed = if (refresh) result.followed else feed.followed,
                    info = if (refresh) result.info else feed.info,
                    error = if (refresh) null else feed.error,
                )
                if (refresh) recentForums = store.rememberForum(target, recentForums)
            } catch (error: CancellationException) { throw error
            } catch (error: Exception) {
                if (target != forum || sort != forumSort) return@launch
                feed = feed.copy(loading = false, loadingMore = false,
                    error = if (refresh) friendly(error) else feed.error,
                    appendError = if (refresh) feed.appendError else friendly(error))
            }
        }
    }

    fun openThread(id: String, summary: ThreadItem? = null) = openThread(id, summary, null)

    private fun openThread(id: String, summary: ThreadItem?, fromExtras: ForumExtrasSession?,
        targetId: String = "", nested: Boolean = false) = navigate(PageAction.Open) {
        if (reading?.id == id) return@navigate
        rememberSurface("thread", fromExtras)
        if (fromExtras != null) forumInfoOpen = false
        closeFloor()
        readingJob?.cancel()
        reading = ReadingState(id, summary)
        if (targetId.isEmpty()) {
            summary?.let { history = store.rememberThread(it) }
            loadReplies(refresh = true)
        } else {
            jumpToPage(1, targetId, isFloor = nested, verifyNested = nested, recordVisit = true)
        }
    }

    fun closeThread() = navigate(PageAction.Back) {
        closeFloor(); readingJob?.cancel(); identityJob?.cancel()
        if (!restoreSurface("thread")) reading = null
    }

    fun openPrivateMessages() {
        if (requireAccount()) webUrl = "https://tieba.baidu.com/im/pcmsg/"
    }

    fun openNativePrivate(person: Person) = navigate(PageAction.Open) {
        if (!requireAccount()) return
        if(person.id.toLongOrNull()?.let { it > 0 } != true) { messages.tryEmit("贴吧未返回有效的私信 UID"); return }
        chats.bind(account)
        if (reading != null || panel != null || forumOpen) rememberSurface("chat")
        readingJob?.cancel(); panelJob?.cancel(); closeFloor()
        reading = null; panel = null; forumOpen = false; collection = null; settingsOpen = false; tab = HomeTab.Messages
        chats.openPrivate(person)
    }
    fun closeNativeChat() = navigate(PageAction.Back) { chats.back(); restoreSurface("chat") }

    fun openNativeGroups(forumName: String) = navigate(PageAction.Open) {
        if (!requireAccount()) return
        chats.bind(account)
        if (reading != null || panel != null || forumOpen) rememberSurface("chat")
        readingJob?.cancel(); panelJob?.cancel(); closeFloor()
        reading = null; panel = null; forumOpen = false; forumInfoOpen = false
        collection = null; settingsOpen = false; tab = HomeTab.Messages
        chats.back(); chats.showDirectory(forumName)
    }
    fun dismissGroupDirectory() = navigate(PageAction.Back) {
        chats.directoryVisible = false; chats.cancelDirectory()
        if(chats.selected == null) restoreSurface("chat")
    }

    fun findChatRooms(name: String) {
        if (!requireAccount() || name.isBlank()) return
        chatJob?.cancel()
        val forumName = name.trim()
        groupChats = GroupChatsState(forum = forumName, loading = true, searched = true)
        chatJob = viewModelScope.launch {
            try { groupChats = groupChats.copy(rooms = api.chatRooms(forumName), loading = false)
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) { groupChats = groupChats.copy(loading = false, error = friendly(e)) }
        }
    }

    fun openChatRoom(room: ChatRoom) {
        if (!requireAccount()) return
        chatJob?.cancel()
        groupChats = groupChats.copy(room = room, messages = emptyList(), loading = true, hasMore = false, error = null)
        chatJob = viewModelScope.launch {
            try {
                val detail = api.chatRoom(room)
                groupChats = groupChats.copy(room = detail)
                val history = api.chatMessages(room.id, ClientIdentity.cuid(store.installationId))
                groupChats = groupChats.copy(messages = history.messages, hasMore = history.hasMore, loading = false)
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) { groupChats = groupChats.copy(loading = false, error = friendly(e)) }
        }
    }

    fun loadChatHistory() {
        val current = groupChats
        val room = current.room ?: return
        if (current.loading || current.loadingMore || !current.hasMore) return
        val before = current.messages.mapNotNull { it.id.toLongOrNull() }.minOrNull()?.toString() ?: return
        groupChats = current.copy(loadingMore = true, error = null)
        chatJob = viewModelScope.launch {
            try {
                val history = api.chatMessages(room.id, ClientIdentity.cuid(store.installationId), before)
                val fresh = history.messages.filter { incoming -> current.messages.none { it.id == incoming.id } }
                groupChats = current.copy(messages = (fresh + current.messages).sortedBy { it.time },
                    hasMore = history.hasMore && fresh.isNotEmpty(), loadingMore = false)
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) { groupChats = current.copy(loadingMore = false, error = friendly(e)) }
        }
    }

    fun closeChatRoom() { chatJob?.cancel(); groupChats = groupChats.copy(room = null, messages = emptyList(), loading = false, loadingMore = false, error = null) }

    private fun rememberSurface(destination: String, fromExtras: ForumExtrasSession? = null) {
        returns = returns + SurfaceReturn(destination, tab, panel, reading, forum, forumOpen, feed, collection,
            forumSort, chats.selected, fromExtras)
    }

    private fun restoreSurface(destination: String): Boolean {
        val previous = returns.lastOrNull()?.takeIf { it.forScreen == destination } ?: return false
        returns = returns.dropLast(1)
        val retainedPanel = panel?.takeIf { it.key == previous.panel?.key }
        tab = previous.tab; panel = retainedPanel ?: previous.panel; reading = previous.reading
        // The forum request can continue behind a thread; keep its current result instead of restoring a stale spinner.
        val preserveForumLoad = destination != "forum" && previous.forumOpen && forumOpen &&
            forum == previous.forum && forumSort == previous.sort
        val savedFeed = previous.feed
        forum = previous.forum; forumOpen = previous.forumOpen; collection = previous.collection
        if (!preserveForumLoad) feed = savedFeed.copy(loading = false, loadingMore = false)
        forumSort = previous.sort
        chats.restoreSelection(previous.nativeChat)
        previous.forumExtras?.takeIf { forumOpen && it.owner == forumExtrasOwner }?.let {
            forumExtrasSession = it
            forumInfoOpen = true
        }
        when {
            reading?.loading == true -> loadReplies(true)
            reading?.loadingMore == true -> reading = reading?.copy(loadingMore = false)
        }
        if (!preserveForumLoad && forumOpen && savedFeed.loading) loadForum(true)
        if (retainedPanel == null && panel?.loading == true) {
            panel?.let { saved ->
                panel = saved.copy(loading = false)
                loadPanel(refresh = saved.refreshing || saved.page == 0)
            }
        }
        return true
    }

    fun closeForum() = navigate(PageAction.Back) { feedJob?.cancel(); forumInfoOpen = false; if (!restoreSurface("forum")) forumOpen = false }
    fun changeForumSort(value: ForumSort) {
        if (forumSort == value) return
        forumSort = value
        feed = feed.copy(threads = emptyList(), page = 0, hasMore = true, error = null, appendError = null)
        loadForum(true)
    }

    fun toggleOnlyAuthor() {
        val current = reading ?: return
        closeFloor()
        reading = current.copy(onlyAuthor = !current.onlyAuthor, posts = emptyList(), page = 0, hasMore = true,
            error = null, appendError = null, firstLoadedPage = 1,
            targetPostId = "", positionRequest = current.positionRequest + 1)
        loadReplies(true)
    }

    fun changeReplySort(value: ReplySort) {
        val current = reading ?: return
        if (current.sort == value) return
        closeFloor()
        readingJob?.cancel()
        reading = current.copy(sort = value, posts = emptyList(), page = 0, hasMore = true,
            loading = false, loadingMore = false, error = null, appendError = null, firstLoadedPage = 1,
            targetPostId = "", positionRequest = current.positionRequest + 1)
        loadReplies(true)
    }

    fun jumpToPage(page: Int, postId: String = "", isFloor: Boolean = false, verifyNested: Boolean = false,
        recordVisit: Boolean = false) {
        val current = reading ?: return
        if (page < 1) return
        readingJob?.cancel(); reading = current.copy(loading = true, error = null, loadingMore = false)
        readingJob = viewModelScope.launch {
            try {
                val locator = if (postId.isNotBlank()) try { api.detail(current.id, 1, false, postId)
                } catch (e: CancellationException) { throw e
                } catch (_: Exception) { null } else null
                val targetPage = locator?.let { ReplyLocation.page(it, postId) } ?: page
                val sort = if (postId.isBlank()) current.sort else ReplySort.Ascending
                val first = api.detail(current.id, 1, if (postId.isBlank()) current.onlyAuthor else false, sort = sort)
                val full = if (targetPage == 1) first else try {
                    api.detail(current.id, targetPage, if (postId.isBlank()) current.onlyAuthor else false, sort = sort)
                } catch (e: CancellationException) { throw e
                } catch (e: Exception) {
                    messages.tryEmit("目标页暂时无法读取，已打开原帖开头：${friendly(e)}")
                    first
                }
                val selectedPage = if (verifyNested) ReplyLocation.matchingPage(first, full, postId) else full
                val result = ReplyLocation.withRoot(first, selectedPage)
                val direct = ReplyLocation.parent(result.posts, postId)
                    ?: locator?.let { location -> ReplyLocation.parent(location.posts, postId) }
                        ?.let { located -> result.posts.firstOrNull { it.id == located.id } }
                val confirmed = if (direct == null && verifyNested && locator != null) {
                    try {
                        withTimeoutOrNull(6_000) {
                            ReplyLocation.confirmNested(locator, result, postId) { parentId, number ->
                                api.floor(current.id, parentId, number)
                            }
                        }
                    } catch (e: CancellationException) { throw e }
                    catch (_: IOException) { null }
                } else null
                val parent = direct ?: confirmed?.first ?: locator?.posts?.firstOrNull { isFloor && it.floor > 1 }
                val anchor = parent?.id?.takeIf { pid -> result.posts.any { it.id == pid } }.orEmpty()
                if (reading?.id == current.id) reading = current.copy(summary = result.thread, posts = result.posts,
                    page = result.page, hasMore = result.hasMore, loading = false, loadingMore = false,
                    onlyAuthor = if (postId.isBlank()) current.onlyAuthor else false, firstLoadedPage = result.page,
                    postPages = emptyMap(), restoredPostId = "", restoreOffset = 0,
                    positionRequest = current.positionRequest + 1, targetPostId = anchor, sort = sort, error = null, appendError = null)
                if (recordVisit && reading?.id == current.id) history = store.rememberThread(result.thread)
                if (postId.isNotBlank() && anchor.isBlank()) messages.tryEmit("已打开原帖，暂时无法定位到目标回复")
                if (reading?.id == current.id && parent != null && parent.id != postId) {
                    if (confirmed != null) {
                        closeFloor()
                        val replies = confirmed.second
                        floor = FloorState(parent, replies.posts, replies.page, loading = false, hasMore = replies.hasMore, targetPostId = postId)
                    } else openFloorAt(parent, postId)
                }
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) { if (reading?.id == current.id) reading = current.copy(error = friendly(e), loading = false) }
        }
    }

    fun loadEarlierReplies() {
        val current = reading ?: return
        if (current.firstLoadedPage <= 1 || current.loading || current.loadingMore) return
        reading = current.copy(loadingMore = true)
        readingJob = viewModelScope.launch {
            try {
                val result = api.detail(current.id, current.firstLoadedPage - 1, current.onlyAuthor, sort = current.sort)
                if (reading?.id == current.id) reading = current.copy(
                    posts = (current.posts.filter { it.floor == 1 } + result.posts + current.posts).distinctBy { it.id },
                    postPages = result.posts.associate { it.id to result.page } + current.posts.associate { it.id to current.firstLoadedPage } + current.postPages,
                    firstLoadedPage = result.page, loadingMore = false)
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) { if (reading?.id == current.id) {
                reading = current.copy(loadingMore = false)
                messages.tryEmit("此前楼层未加载，可在原处重试。${friendly(e)}")
            } }
        }
    }

    fun openPanel(kind: PanelKind, uid: String = account.uid) = navigate(PageAction.Open) {
        if (kind !in listOf(PanelKind.Search, PanelKind.User, PanelKind.People, PanelKind.Fans) && !requireAccount()) return
        if (panel != null || reading != null) rememberSurface("panel")
        panelJob?.cancel(); readingJob?.cancel(); closeFloor(); reading = null
        panel = PanelState(System.nanoTime(), kind, uid, profile = account.profile.takeIf { uid == account.uid }, loading = kind != PanelKind.Search && kind != PanelKind.Moderation)
        when (kind) {
            PanelKind.Search -> if (hotTopics.isEmpty()) loadHotTopics()
            PanelKind.Moderation -> Unit
            else -> loadPanel(true)
        }
    }

    internal fun openForumSearch(name: String, id: String) = navigate(PageAction.Open) {
        if (!forumOpen || forum != name || panel != null || reading != null) return@navigate
        panelJob?.cancel()
        panel = PanelState(System.nanoTime(), PanelKind.Search, loading = false,
            forumSearch = ForumSearchScope(name, id, history = store.forumSearchHistory(name)))
    }

    internal fun submitForumSearch(key: Long, query: String, order: ForumSearchOrder, topicsOnly: Boolean) {
        val current = panel?.takeIf { it.key == key } ?: return
        val scope = current.forumSearch ?: return
        val input = query.trim().take(100)
        val sameQuery = input == current.query && order == scope.order && topicsOnly == scope.topicsOnly
        if (sameQuery && (current.loading || input.isBlank())) return
        if (input.isNotBlank()) store.rememberForumSearch(scope.name, input)
        panelJob?.cancel()
        panel = current.copy(query = input,
            forumSearch = scope.copy(order = order, topicsOnly = topicsOnly, history = store.forumSearchHistory(scope.name)),
            forumMatches = if (sameQuery) current.forumMatches else emptyList(),
            page = if (sameQuery) current.page else 0, hasMore = sameQuery && current.hasMore,
            loading = false, refreshing = false, error = null, searchAppendError = null, appendFailed = false)
        if (input.isNotBlank()) loadPanel(true)
    }

    internal fun clearForumSearchHistory(key: Long) {
        val current = panel?.takeIf { it.key == key } ?: return
        val scope = current.forumSearch ?: return
        store.clearForumSearchHistory(scope.name)
        panel = current.copy(forumSearch = scope.copy(history = emptyList()))
    }

    internal fun openForumSearchMatch(key: Long, match: ForumSearchMatch) {
        if (panel?.key != key || reading != null) return
        openThread(match.thread.id, match.thread.takeIf { match.targetId.isEmpty() }, null, match.targetId, match.nested)
    }

    fun openUser(person: Person) {
        if (person.id.isBlank()) { messages.tryEmit("贴吧未返回该用户的主页标识"); return }
        openPanel(PanelKind.User, person.id)
    }

    fun closePanel() = navigate(PageAction.Back) { if (publishing?.sending == true) return; panelJob?.cancel(); if (!restoreSurface("panel")) panel = null }

    fun submitSearch(query: String, kind: SearchKind = panel?.searchKind ?: SearchKind.Thread) {
        val input = query.trim()
        if (input.isBlank()) return
        parseTiebaLink(input)?.let { openTiebaLink(it); return }
        searchThreadTarget(input, kind)?.let { openTiebaLink(TiebaLink.Thread(it)); return }
        val q = input.take(100)
        val next = panel?.forSearch(q, kind) ?: return
        store.rememberSearch(q); searchHistory = store.searchHistory()
        panel = next
        loadPanel(true)
    }
    fun clearSearchHistory() { store.clearSearchHistory(); searchHistory = emptyList() }
    fun resetSearch() { panelJob?.cancel(); panel=panel?.copy(query="",results=SearchPage(),loading=false,refreshing=false,error=null,searchAppendError=null,appendFailed=false,page=0,hasMore=false) }

    internal fun selectProfileSection(section: ProfileSection) {
        val current = panel?.takeIf { it.kind == PanelKind.User && it.profileSection != section } ?: return
        panel = current.copy(profileSection = section, items = emptyList(), forums = emptyList(), page = 0, hasMore = false,
            loading = true, refreshing = false, error = null, appendFailed = false)
        loadPanel(true)
    }

    fun loadPanel(refresh: Boolean = false) {
        val current = panel ?: return
        if (!refresh && (current.loading || !current.hasMore)) return
        panelJob?.cancel()
        val page = if (refresh) 1 else current.page + 1
        val started = current.beginPanelLoad(refresh)
        panel = started
        panelJob = viewModelScope.launch {
            try {
                var result = started.copy(loading = false, refreshing = false, page = page, searchAppendError = null)
                when (current.kind) {
                    PanelKind.Publish -> Unit
                    PanelKind.Threads, PanelKind.Comments, PanelKind.Cloud, PanelKind.User -> {
                        val userPage = current.kind == PanelKind.User
                        val forums = userPage && current.profileSection == ProfileSection.Forums
                        val ownComments = current.kind == PanelKind.Comments
                        val showThreads = !ownComments && (!userPage || current.profileSection == ProfileSection.Threads)
                        val profile = if (userPage && refresh && (current.profile == null || current.page > 0)) {
                            api.profile(current.uid)
                        } else current.profile
                        if (!isActive || panel?.key != current.key) return@launch
                        if (profile != null) panel = panel?.copy(profile = profile)
                        if (forums) {
                            val data = api.followedForumsPage(current.uid, page)
                            val previous = if (refresh) emptyList() else current.forums
                            val entries = (previous + data.forums).distinctBy { it.searchKey() }
                            if (isActive && panel?.key == current.key) panel = result.copy(profile = profile, forums = entries,
                                hasMore = data.hasMore && (refresh || entries.size > previous.size))
                            return@launch
                        }
                        val data = if (current.kind == PanelKind.Cloud) api.cloudCollection(current.uid, page)
                            else api.userContents(current.uid, showThreads, page)
                        if (current.kind == PanelKind.Cloud && current.uid == account.uid && panel?.key == current.key)
                            cloudSaved = cloudSaved + data.items.associate { it.thread.id to true }
                        val owner = profile?.person ?: account.identity.takeIf { current.uid == account.uid && account.loggedIn }
                        val incoming = data.items.map { item ->
                            if (owner != null && current.kind != PanelKind.Cloud) item.copy(thread=item.thread.copy(author=owner)) else item
                        }
                        val previous = if (refresh) emptyList() else current.items
                        val merged = data.copy(items = incoming).mergeUserContents(previous, showThreads)
                        result = result.copy(profile = profile, items = merged.items, page = merged.page,
                            hasMore = merged.hasMore && (current.kind != PanelKind.Cloud || refresh || merged.items.size > previous.size))
                    }
                    PanelKind.People, PanelKind.Fans -> {
                        val data = api.people(current.uid, current.kind == PanelKind.Fans, page)
                        val combined = (if (refresh) data.users else current.people + data.users).distinctBy { it.person.id }
                        result = result.copy(people = combined, hasMore = data.hasMore && (refresh || combined.size > current.people.size))
                    }
                    PanelKind.Forums -> {
                        val day = signDay()
                        val session = signReadSession(current.uid)
                        val forums = api.followedForumsWithSigns(session)
                        if (panel?.key == current.key) rememberSignStatuses(session, day, forums)
                        result = result.copy(forums = forums)
                    }
                    PanelKind.Moderation -> Unit
                    PanelKind.EditProfile -> result = result.copy(profile = api.profile(current.uid))
                    PanelKind.Search -> {
                        if (current.query.isNotBlank()) {
                            val scope = current.forumSearch
                            if (scope != null) {
                                val data = api.searchForum(current.query, scope, page)
                                val previous = if (refresh) emptyList() else current.forumMatches
                                result = result.copy(forumMatches = (previous + data.matches).distinctBy { it.key },
                                    hasMore = data.hasMore,
                                    forumSearch = scope.copy(history = panel?.forumSearch?.history.orEmpty()))
                            } else {
                                val data = api.search(current.query, current.searchKind, page)
                                val merged = current.results.withNext(data, refresh)
                                result = result.copy(results = merged, hasMore = merged.hasMore)
                            }
                        }
                    }
                }
                if (isActive && panel?.key == current.key) panel = result
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                if (isActive && panel?.key == current.key) {
                    expireIfNeeded(e)
                    panel = panel?.failedPanelLoad(refresh, friendly(e))
                }
            }
        }
    }

    private fun mutate(key: String, operation: suspend () -> Unit, success: () -> Unit) {
        if (!writableAction()) return
        if (pending != null || !requireAccount()) return
        pending = key
        interactionJob = viewModelScope.launch {
            try { operation(); success()
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) { expireIfNeeded(e); interactionError = friendly(e)
            } finally { pending = null }
        }
    }
    fun followUser(profile: UserProfile) = mutate("user:${profile.person.id}", { api.followUser(profile, profile.followed) }) {
        panel = panel?.copy(profile = profile.copy(followed = !profile.followed)); messages.tryEmit(if (profile.followed) "已取消关注" else "已关注")
    }
    private fun currentSubmission(generation: Long, owner: String): Boolean =
        generation == submissionGeneration && account.uid == owner

    fun cancelSubmission() { submissionJob?.cancel() }
    fun dismissCloudWrite() { cloudWriteVisible = false }
    fun showCloudWrite() { cloudWriteVisible = cloudWrite != null }

    fun cloudSave(thread: ThreadItem, remove: Boolean = false) {
        if (!writableAction()) return
        if (pending != null || !requireAccount()) return
        val unresolved = cloudWrite?.takeIf { it.owner == account.uid && it.uncertain } ?: store.cloudWrite(account.uid)
        if (unresolved != null) { cloudWrite = unresolved; cloudWriteVisible = true; return }
        val state = CloudWriteState(account.uid, thread.id, thread.title, remove, busy = true)
        val generation = ++submissionGeneration
        cloudWrite = state; cloudWriteVisible = true; pending = "cloud:${thread.id}"
        submissionJob = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val attempt = SubmissionAttempt()
            try {
                api.saveCloud(thread.id, remove, state.owner) {
                    attempt.beforeDispatch {
                        currentSubmission(generation, state.owner) && store.commitCloudWrite(state.owner, state)
                    }
                }
                attempt.serverAcknowledged()
                verifyCloudWriteResult(state, generation)
            } catch (error: CancellationException) {
                withContext(NonCancellable) { cloudWriteFailure(state, generation, attempt, error) }
                throw error
            } catch (error: Exception) {
                withContext(NonCancellable) { cloudWriteFailure(state, generation, attempt, error) }
            } finally { if (generation == submissionGeneration) { pending = null; submissionJob = null } }
        }
    }

    private suspend fun cloudWriteFailure(state: CloudWriteState, generation: Long, attempt: SubmissionAttempt, error: Exception) {
        if (!currentSubmission(generation, state.owner)) return
        val uncertain = attempt.uncertain(error)
        val cleared = uncertain || !attempt.markerStarted || store.commitCloudWrite(state.owner, null)
        if (!currentSubmission(generation, state.owner)) return
        expireIfNeeded(error)
        cloudWrite = state.copy(busy = false, uncertain = uncertain || !cleared, error =
            (if (error is CancellationException) "已停止等待" else friendly(error)) +
                if (uncertain || !cleared) "。结果未确认，请先核对云收藏，勿重复操作" else "。云收藏操作未完成")
    }

    fun verifyCloudWrite() {
        val state = cloudWrite ?: return
        if (pending != null || state.owner != account.uid || !requireAccount()) return
        val generation = ++submissionGeneration
        cloudWrite = state.copy(busy = true, error = null); pending = "cloud:${state.threadId}"
        submissionJob = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try { verifyCloudWriteResult(state, generation)
            } catch (error: CancellationException) {
                if (currentSubmission(generation, state.owner)) cloudWrite = state.copy(busy = false, error = "已停止核对，没有重新提交")
                throw error
            } catch (error: Exception) {
                if (currentSubmission(generation, state.owner)) cloudWrite = state.copy(busy = false, error = friendly(error) + "。仅核对结果，没有重新提交")
            } finally { if (generation == submissionGeneration) { pending = null; submissionJob = null } }
        }
    }

    private suspend fun verifyCloudWriteResult(state: CloudWriteState, generation: Long) {
        // A bounded read never interprets an incomplete scan as proof of absence.
        val session = api.writeSession(state.owner)
        var found = false
        var complete = false
        for (page in 1..5) {
            session.requireCurrent()
            val result = api.cloudCollection(state.owner, page, session)
            if (!currentSubmission(generation, state.owner)) return
            found = result.items.any { it.thread.id == state.threadId }
            complete = !result.hasMore
            if (found || complete) break
        }
        session.requireCurrent()
        if (!currentSubmission(generation, state.owner)) return
        val confirmed = cloudWriteConfirmed(state.remove, found, complete)
        val cleared = confirmed && store.commitCloudWrite(state.owner, null)
        if (!currentSubmission(generation, state.owner)) return
        cloudWrite = state.copy(busy = false, confirmed = confirmed, uncertain = !cleared, error = when {
            confirmed && !cleared -> "百度云收藏已核对，但本机未能清除恢复记录，请勿重复操作"
            confirmed -> null
            else -> "当前列表尚未确认预期结果（最多核对前 100 项）。请稍后重查或在官方端核对，不会自动重发"
        })
        if (confirmed) {
            cloudSaved = cloudSaved + (state.threadId to !state.remove)
            if (panel?.kind == PanelKind.Cloud && panel?.uid == state.owner) loadPanel(true)
        }
    }

    fun acknowledgeCloudWrite() {
        val state = cloudWrite ?: return
        if (state.busy || pending != null || state.owner != account.uid) return
        pending = "cloud-review"
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                if (store.commitCloudWrite(state.owner, null) && cloudWrite == state) {
                    cloudWrite = null; cloudWriteVisible = false
                } else if (cloudWrite == state) cloudWrite = state.copy(error = "本机记录未能清除，请检查存储空间后重试")
            } finally { if (pending == "cloud-review") pending = null }
        }
    }
    fun deleteContent(content: UserContent, isThread: Boolean) {
        val current = panel ?: return
        if (current.uid != account.uid || current.kind != (if (isThread) PanelKind.Threads else PanelKind.Comments)) return
        if (content.deleted || content !in current.items || !content.hasDeleteTarget(isThread)) return
        mutate("delete:${content.contentKey(isThread)}", {
            val item = if (content.thread.forumId.isBlank()) content.copy(thread = content.thread.copy(forumId = api.forum(content.thread.forum, 1).forumId)) else content
            api.deleteOwn(item, isThread)
        }) {
            messages.tryEmit("服务器已接受删除请求")
            if (panel?.key == current.key) loadPanel(true)
        }
    }
    fun saveProfile(name: String, intro: String, gender: Int) = mutate("profile", {
        api.updateProfile(name, intro, gender)
    }) {
        messages.tryEmit("资料已保存"); refreshAccount(); loadPanel(true)
    }
    private fun signDay() = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")).toString()

    private fun signReadSession(owner: String) = WriteSession(owner, BaiduSession.cookie("BDUSS"), BaiduSession.cookies(), "")

    private fun resetSignStatuses() {
        signStatusJob?.cancel()
        signSnapshot = null
        forumSignState = ForumSignState()
    }

    private fun rememberSignStatuses(session: WriteSession, day: String, forums: List<ForumItem>) {
        if (!account.loggedIn || account.uid != session.owner || signDay() != day || forumSignState.running) return
        session.requireCurrent()
        signSnapshot = SignSnapshot(session.owner, day, android.os.SystemClock.elapsedRealtime(), forums)
        val previous = currentForumSignState.takeIf { it.owner == session.owner } ?: ForumSignState(owner = session.owner, day = day)
        val entries = previous.entries.associateBy { it.forum.name }.toMutableMap()
        forums.filter { it.signedToday == true }.forEach { forum ->
            val old = entries[forum.name]
            if (old?.status != ForumSignStatus.Signed) entries[forum.name] = ForumSignEntry(forum, ForumSignStatus.AlreadySigned)
            reflectSignedForum(forum.name)
        }
        forumSignState = previous.copy(entries = entries.values.toList())
    }

    private fun prefetchSignStatuses() {
        if (!account.loggedIn || signStatusJob?.isActive == true || forumSignState.running) return
        val owner = account.uid
        val day = signDay()
        val recent = signSnapshot?.takeIf { it.owner == owner && it.day == day }
        if (recent != null && android.os.SystemClock.elapsedRealtime() - recent.readAt < 60_000) return
        val session = signReadSession(owner)
        signStatusJob = viewModelScope.launch {
            try {
                rememberSignStatuses(session, day, api.followedForumsWithSigns(session))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Startup status loading is optional. The sign action and manual refresh can retry it.
            }
        }
    }
    val currentForumSignState get() = forumSignState.takeIf {
        it.day == signDay() && (it.owner == account.uid || (!account.loggedIn && it.error != null))
    } ?: ForumSignState()
    fun isForumSigned(name: String): Boolean = forumSignState.takeIf { it.owner == account.uid && it.day == signDay() }
        ?.entries?.any { it.forum.name == name && it.status in setOf(ForumSignStatus.Signed, ForumSignStatus.AlreadySigned) } == true

    private fun reflectSignedForum(name: String) {
        if (forum == name) feed = feed.copy(info = feed.info?.copy(signed = true))
        returns = returns.map { previous ->
            if (previous.forum == name) previous.copy(feed = previous.feed.copy(info = previous.feed.info?.copy(signed = true))) else previous
        }
    }

    fun signForum(name: String) {
        if (!writableAction()) return
        if (dev.hydrogen.tieba.data.ForumSignExecution.mutex.isLocked) {
            messages.tryEmit("批量签到正在运行，请稍后再试")
            return
        }
        val owner = account.uid
        val session = BaiduSession.cookie("BDUSS")
        var result = ForumSignResult.Signed
        var points: Long? = null
        mutate("sign:$name", {
            val token = api.tbs(owner)
            if (BaiduSession.cookie("BDUSS") != session) throw LoginExpiredException()
            result = api.signForum(name, token) { points = it }
        }) {
            val previous = forumSignState.takeIf { it.owner == account.uid && it.day == signDay() } ?: ForumSignState(owner = account.uid, day = signDay())
            val status = if (result == ForumSignResult.Signed) ForumSignStatus.Signed else ForumSignStatus.AlreadySigned
            val entries = if (previous.entries.any { it.forum.name == name }) previous.entries.map { if (it.forum.name == name) it.copy(status = status, message = "") else it }
                else previous.entries + ForumSignEntry(ForumItem("", name), status)
            forumSignState = previous.copy(entries = entries)
            reflectSignedForum(name)
            messages.tryEmit(if (result == ForumSignResult.Signed) "${name}吧签到成功${points?.let { " · 经验 +$it" }.orEmpty()}" else "${name}吧今日已签到")
        }
    }

    fun stopForumSignIn() {
        if (forumSignState.running) forumSignState = forumSignState.copy(stopRequested = true)
    }

    fun startForumSignIn(retryFailed: Boolean = false, resume: Boolean = false) {
        if (!writableAction() || pending != null || !requireAccount()) return
        val owner = account.uid
        val day = signDay()
        val readSession = signReadSession(owner)
        val previous = currentForumSignState.takeIf { it.owner == owner } ?: ForumSignState(owner = owner, day = day)
        if (retryFailed && previous.failed == 0) return
        if (resume && previous.waiting == 0) return
        val mutex = dev.hydrogen.tieba.data.ForumSignExecution.mutex
        if (!mutex.tryLock()) { messages.tryEmit("定时签到正在运行，请稍后查看结果"); return }
        val skips = signSchedule.skips(owner)
        pending = "sign-all"
        signStatusJob?.cancel()
        val useBatch = skips.isEmpty() && !retryFailed && !resume && !previous.batchAttempted
        val cached = signSnapshot?.takeIf { useBatch && it.owner == owner && it.day == day &&
            android.os.SystemClock.elapsedRealtime() - it.readAt < 60_000 }
        signSnapshot = null
        forumSignState = previous.copy(running = true, loading = true, stopRequested = false, stopped = false, error = null)
        interactionJob = viewModelScope.launch {
            try {
                fun shouldStop() = forumSignState.stopRequested || accountReadOnly || account.uid != owner || signDay() != day
                val readback = if (useBatch) null else api.verifyForumSignStatuses(readSession)
                if (readback?.forums?.isEmpty() == true) readback.error?.let { throw it }
                val forums = readback?.forums ?: cached?.forums ?: api.followedForumsWithSigns(readSession)
                if (shouldStop()) { forumSignState = forumSignState.copy(stopped = true); return@launch }
                val mode = if (retryFailed) ForumSignMode.Failed else if (resume) ForumSignMode.Remaining else ForumSignMode.All
                val selected = prepareForumSigns(forums.filterNot { it.name in skips }, previous.entries, mode)
                val selectedByName = selected.associateBy { it.forum.name }
                val old = previous.entries.associateBy { it.forum.name }
                val entries = forums.map { selectedByName[it.name] ?: old[it.name]?.copy(forum = it) ?: ForumSignEntry(it) }
                forumSignState = forumSignState.copy(loading = false, entries = entries)
                readback?.error?.let { throw it }
                if (selected.none { it.status == ForumSignStatus.Waiting }) {
                    messages.tryEmit(if (forums.isEmpty()) "没有可签到的关注吧" else "本次没有待签到的吧")
                    return@launch
                }
                val session = api.writeSession(owner)
                readSession.requireCurrent()
                if (shouldStop()) { forumSignState = forumSignState.copy(stopped = true); return@launch }
                fun showProgress(updates: List<ForumSignEntry>) {
                    val byName = updates.associateBy { it.forum.name }
                    forumSignState = forumSignState.copy(entries = entries.map { byName[it.forum.name] ?: it })
                    updates.filter { it.status == ForumSignStatus.Signed || it.status == ForumSignStatus.AlreadySigned }
                        .forEach { reflectSignedForum(it.forum.name) }
                }
                val remaining = if (useBatch) {
                    forumSignState = forumSignState.copy(officialBatch = true, batchAttempted = true)
                    val official = runOfficialSign(selected, sign = { api.signOfficialBatch(session) },
                        readBack = { api.verifyForumSignStatuses(session) })
                    forumSignState = forumSignState.copy(officialBatch = false)
                    if (signDay() == day && account.uid == owner) showProgress(official.entries)
                    official.error?.let { throw it }
                    official.entries
                } else selected
                if (shouldStop()) { forumSignState = forumSignState.copy(stopped = true); return@launch }
                val confirmed = requireKnownUnsigned(remaining)
                showProgress(confirmed)
                val result = runForumSignBatch(confirmed, shouldStop = ::shouldStop,
                    sign = { item -> api.signForum(item.name, session.tbs, session) },
                    onProgress = ::showProgress)
                result.error?.let(::expireIfNeeded)
                forumSignState = forumSignState.copy(stopped = result.stopped, error = result.error?.let(::friendly))
                messages.tryEmit(result.error?.let(::friendly) ?: if (result.stopped) "签到已停止，已完成的记录保留" else "签到结束：成功${forumSignState.signed}，已签到${forumSignState.alreadySigned}，失败${forumSignState.failed}")
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                expireIfNeeded(e)
                forumSignState = forumSignState.copy(error = friendly(e))
                messages.tryEmit(friendly(e))
            } finally {
                forumSignState = forumSignState.copy(running = false, loading = false, officialBatch = false,
                    entries = forumSignState.entries.map { if (it.status == ForumSignStatus.Signing) it.copy(status = ForumSignStatus.Failed, message = "结果未确认，请查看该吧后重试") else it })
                pending = null
            }
        }.also { job -> job.invokeOnCompletion { mutex.unlock() } }
    }
    fun removeHistory(id: String) = removeHistory(setOf(id))
    fun removeHistory(ids: Set<String>) {
        if (ids.isNotEmpty()) history = store.removeHistory(ids)
    }
    fun clearHistory() { store.clearHistory(); history = emptyList() }
    fun editPublished(thread: ThreadItem) {
        officialThread(thread.id)
        messages.tryEmit("已发布内容的编辑权限由贴吧决定，请在原帖管理菜单查看")
    }

    fun openPublishing() = navigate(PageAction.Open) {
        if (!writableAction()) return@navigate
        if (publishing?.sending == true || (panel?.kind == PanelKind.Publish && reading == null)) return@navigate
        val owner = account.uid.ifBlank { "guest" }
        if (publishing?.owner != owner) publishing = PublishingDraft.decode(owner, store.draft("publish:$owner"), forum)
        if (panel != null || reading != null) rememberSurface("panel")
        reading = null; panel = PanelState(System.nanoTime(), PanelKind.Publish, owner, loading = false)
    }
    fun editPublishing(forum: String? = null, title: String? = null, text: String? = null, images: List<DraftImage>? = null) {
        val draft = publishing ?: return
        if (draft.sending || draft.uncertain) return
        publishing = draft.copy(forum = (forum ?: draft.forum).take(50), title = (title ?: draft.title).take(90), text = (text ?: draft.text).take(10000), images = (images ?: draft.images).distinctBy { it.uri }.take(9), error = null)
        savePublishingDraft()
    }
    private fun savePublishingDraft() { publishing?.let { store.saveDraft("publish:${it.owner}", it.encode()) } }
    fun movePublishingImage(index: Int, delta: Int) {
        val draft = publishing ?: return
        val target = index + delta
        if (draft.sending || draft.uncertain || index !in draft.images.indices || target !in draft.images.indices) return
        val images = draft.images.toMutableList()
        val image = images.removeAt(index); images.add(target, image)
        editPublishing(images = images)
    }
    fun acknowledgePublishResult(published: Boolean = false) {
        val draft = publishing ?: return
        if (draft.sending || pending != null) return
        pending = "publish-review"
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                val next = if (published) PublishingDraft(draft.owner, draft.forum) else draft.copy(uncertain = false, error = null)
                val saved = store.commitDraft("publish:${draft.owner}", if (published) "" else next.encode())
                if (publishing == draft) publishing = if (saved) next else draft.copy(error = "未能保存核对结果，请检查存储空间")
            } finally { if (pending == "publish-review") pending = null }
        }
    }
    fun publishThread() {
        if (!writableAction()) return
        val draft = publishing ?: return
        if (draft.sending || draft.uncertain || pending != null || !requireAccount()) return
        if (draft.owner != account.uid) { publishing = draft.copy(error = "账号已变化，请保存关闭后重新打开编辑器"); return }
        if (draft.missingPublishInput() != null) return
        pending = "publish"; publishing = draft.copy(sending = true, progress = "确认发布吧…", error = null)
        val generation = ++submissionGeneration
        submissionJob = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val attempt = SubmissionAttempt()
            val queue = PublishingUploadQueue(draft.images)
            try {
                val session = api.writeSession(draft.owner)
                val forum = api.forum(draft.forum.trim().removeSuffix("吧"), 1)
                if (forum.forumId.isBlank()) throw IOException("未获取到吧编号，尚未发布")
                val images = queue.run(
                    upload = { image, index ->
                        api.uploadImage(getApplication(), image.uri, session) { percent ->
                            viewModelScope.launch {
                                if (!currentSubmission(generation, draft.owner)) return@launch
                                val live = publishing ?: return@launch
                                if (!live.sending || live.images.getOrNull(index)?.code?.isNotBlank() != false || queue.activeIndex != index) return@launch
                                publishing = live.copy(progress = "上传图片 ${index + 1}/${draft.images.size} · $percent%",
                                    images = live.images.mapIndexed { i, item -> if (i == index) item.copy(stage = UploadStage.Uploading, percent = percent) else item })
                            }
                        }
                    },
                    persist = { images ->
                        val live = publishing
                        currentSubmission(generation, draft.owner) && live?.owner == draft.owner &&
                            store.commitDraft("publish:${draft.owner}", live.copy(images = images).encode())
                    },
                    changed = { images, index ->
                        if (!currentSubmission(generation, draft.owner)) throw CancellationException()
                        publishing = publishing?.copy(images = images, progress =
                            if (images[index].stage == UploadStage.Uploaded) "图片 ${index + 1}/${images.size} 已确认上传" else "处理图片 ${index + 1}/${images.size}")
                    },
                )
                publishing = publishing?.copy(progress = "正在提交帖子…")
                val id = api.publish(forum.name, forum.forumId, draft.title.trim(), DraftAttachments.content(draft.text, images), draft.owner) {
                    attempt.beforeDispatch {
                        val live = publishing ?: return@beforeDispatch false
                        currentSubmission(generation, draft.owner) && live.owner == draft.owner &&
                            store.commitDraft("publish:${draft.owner}", live.copy(uncertain = true).encode())
                    }
                }
                attempt.serverAcknowledged()
                if (!currentSubmission(generation, draft.owner)) return@launch
                if (!store.commitDraft("publish:${draft.owner}", "")) throw IOException("帖子已提交，但草稿记录未能清除，请先核对，勿重复发布")
                if (!currentSubmission(generation, draft.owner)) return@launch
                publishing = null
                closePanel(); openThread(id)
                messages.tryEmit("帖子已提交，内容可能需要审核")
            } catch (e: CancellationException) {
                withContext(NonCancellable) { finishPublishingFailure(draft, generation, attempt, queue.activeIndex, e) }
                throw e
            } catch (e: Exception) {
                withContext(NonCancellable) { finishPublishingFailure(draft, generation, attempt, queue.activeIndex, e) }
            } finally { if (generation == submissionGeneration) { pending = null; submissionJob = null } }
        }
    }

    private suspend fun finishPublishingFailure(draft: PublishingDraft, generation: Long, attempt: SubmissionAttempt, activeImage: Int, error: Exception) {
        if (!currentSubmission(generation, draft.owner)) return
        val live = publishing ?: return
        val uncertain = attempt.uncertain(error)
        val next = live.copy(sending = false, progress = "", uncertain = uncertain,
            images = live.images.mapIndexed { index, image -> if (index == activeImage && image.code.isBlank()) image.copy(
                stage = if (error is CancellationException) UploadStage.Queued else UploadStage.Failed, percent = 0,
                error = if (error is CancellationException) null else friendly(error)) else image },
            error = (if (error is CancellationException) "已取消等待" else friendly(error)) +
                if (uncertain) "。请先核对我的帖子，取消不能撤回已发送的请求" else "。可继续编辑并重试，已上传图片会复用")
        val saved = store.commitDraft("publish:${draft.owner}", next.encode())
        if (!currentSubmission(generation, draft.owner)) return
        publishing = if (saved) next else next.copy(uncertain = attempt.dispatched, error = "草稿未能完整写入存储，请勿退出编辑器。" + next.error)
        expireIfNeeded(error)
    }

    fun openFloor(post: PostItem) {
        closeFloor()
        floor = FloorState(post)
        loadFloor()
    }

    private fun openFloorAt(post: PostItem, targetId: String) {
        closeFloor()
        floor = FloorState(post, targetPostId = targetId)
        floorJob = viewModelScope.launch {
            try {
                var page = 1
                var more = true
                var collected = emptyList<PostItem>()
                while (more && collected.none { it.id == targetId } && page <= 30) {
                    val result = api.floor(reading?.id ?: return@launch, post.id, page)
                    val fresh = result.posts.filter { incoming -> collected.none { it.id == incoming.id } }
                    collected = collected + fresh
                    more = result.hasMore && fresh.isNotEmpty()
                    floor = FloorState(post, collected, page, loading = more && collected.none { it.id == targetId }, hasMore = more, targetPostId = targetId)
                    page++
                }
                floor = floor?.copy(loading = false)
                if (collected.none { it.id == targetId }) messages.tryEmit("已定位所属楼层，目标楼中楼暂未找到，可继续加载")
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) { floor = floor?.copy(loading = false, error = friendly(e)) }
        }
    }

    fun closeFloor() { floorJob?.cancel(); floor = null }

    fun loadFloor() {
        val threadId = reading?.id ?: return
        val current = floor ?: return
        if (floorJob?.isActive == true || !current.hasMore) return
        floor = current.copy(loading = true, error = null)
        floorJob = viewModelScope.launch {
            try {
                val result = api.floor(threadId, current.parent.id, current.page + 1)
                if (floor?.parent?.id != current.parent.id) return@launch
                floor = current.copy(posts = (current.posts + result.posts).distinctBy { it.id }, page = result.page,
                    hasMore = result.hasMore && result.posts.any { incoming -> current.posts.none { it.id == incoming.id } }, loading = false)
            } catch (error: CancellationException) { throw error
            } catch (error: Exception) { floor = current.copy(loading = false, error = friendly(error)) }
        }
    }

    private fun FeedState.withThreadSummary(summary: ThreadItem): FeedState {
        val index = threads.indexOfFirst { it.id == summary.id }
        if (index < 0) return this
        val previous = threads[index]
        val updated = summary.copy(images = summary.images.ifEmpty { previous.images },
            excerpt = summary.excerpt.ifBlank { previous.excerpt })
        if (previous == updated) return this
        return copy(threads = threads.toMutableList().apply { set(index, updated) })
    }

    internal var pollVerification by mutableStateOf(setOf<Pair<String, String>>())
        private set

    internal fun updateVote(thread: ThreadItem, choices: Set<Int>?) {
        if (pending != null || reading?.id != thread.id) return
        if (choices != null && (!writableAction() || !requireAccount())) return
        val owner = account.uid
        val key = owner to thread.id
        if (choices != null && key in pollVerification) return
        pending = "vote:${thread.id}"
        interactionJob = viewModelScope.launch {
            try {
                var error: Exception? = null
                if (choices != null) {
                    val session = api.verifiedSession(owner)
                    val latest = api.detail(thread.id, 1).thread
                    val ballot = latest.poll?.ballot ?: throw java.io.IOException("贴吧未返回完整投票详情")
                    if (ballot.voted || ballot.closed(System.currentTimeMillis() / 1000)) {
                        reading?.takeIf { it.id == thread.id && account.uid == owner }?.let { current ->
                            reading = current.copy(summary = current.summary?.copy(poll = latest.poll))
                        }
                        return@launch
                    }
                    session.requireCurrent()
                    pollVerification += key
                    try { api.submitPoll(latest, choices, session) }
                    catch (cancel: CancellationException) { throw cancel }
                    catch (failure: Exception) { error = failure }
                    session.requireCurrent()
                }
                val result = api.detail(thread.id, 1).thread.poll
                if (account.uid != owner) return@launch
                val confirmed = result?.ballot
                if (confirmed != null) {
                    reading?.takeIf { it.id == thread.id }?.let { reading = it.copy(summary = it.summary?.copy(poll = result)) }
                    if (confirmed.voted || error is TiebaRejectedException || choices == null || confirmed.closed(System.currentTimeMillis() / 1000)) {
                        pollVerification -= key
                    }
                }
                messages.tryEmit(when {
                    confirmed?.voted == true -> "已确认投票结果"
                    error is TiebaRejectedException -> friendly(error)
                    key in pollVerification -> "投票结果待确认，请查看服务器结果"
                    confirmed == null -> "贴吧未返回完整投票详情"
                    else -> "已刷新投票结果"
                })
            } catch (cancel: CancellationException) { throw cancel }
            catch (error: Exception) { expireIfNeeded(error); messages.tryEmit(friendly(error)) }
            finally { if (pending == "vote:${thread.id}") pending = null }
        }
    }

    fun loadReplies(refresh: Boolean = false) {
        val current = reading ?: return
        if (!refresh && (current.loading || current.loadingMore || !current.hasMore)) return
        readingJob?.cancel()
        val page = if (refresh) 1 else current.page + 1
        reading = current.copy(loading = refresh, loadingMore = !refresh, error = if (refresh) null else current.error,
            appendError = if (refresh) current.appendError else null)
        readingJob = viewModelScope.launch {
            try {
                val result = api.detail(current.id, page, current.onlyAuthor, sort = current.sort)
                if (reading?.id != current.id) return@launch
                val latest = reading ?: return@launch
                val summary = if (page == 1) result.thread else latest.summary ?: result.thread
                if (page == 1 || latest.summary == null) {
                    stream = stream.withThreadSummary(summary)
                    feed = feed.withThreadSummary(summary)
                }
                if (page == 1) history = store.rememberThread(summary)
                val posts = (if (refresh) emptyList() else latest.posts).appendUnique(result.posts, PostItem::id)
                reading = ReadingState(current.id, summary, posts, result.page,
                    result.hasMore && (refresh || posts !== latest.posts), loading = false, onlyAuthor = current.onlyAuthor,
                    postPages = if (refresh) emptyMap() else result.posts.associate { it.id to result.page } + latest.postPages,
                    positionRequest=current.positionRequest,targetPostId=current.targetPostId,
                    firstLoadedPage=if (refresh) 1 else current.firstLoadedPage, sort = current.sort, error = if (refresh) null else current.error)
                enrichAuthor(summary)
            } catch (error: CancellationException) { throw error
            } catch (error: Exception) {
                if (reading?.id == current.id) reading = reading?.copy(loading = false, loadingMore = false,
                    error = if (refresh) friendly(error) else current.error,
                    appendError = if (refresh) current.appendError else friendly(error))
            }
        }
    }

    private fun enrichAuthor(thread: ThreadItem) {
        if (thread.author.id.isBlank() || thread.author.levelName.isNotBlank() || thread.forumId.isBlank()) return
        identityJob?.cancel()
        identityJob = viewModelScope.launch {
            try {
                val key = thread.forumId to thread.author.id
                val person = identities[key] ?: api.forumIdentity(thread.author, thread.forumId).also { identities[key] = it }
                reading?.takeIf { it.id == thread.id }?.let { current ->
                    reading = current.copy(summary = current.summary?.copy(author = person), posts = current.posts.map { if (it.author.id == person.id) it.copy(author = person) else it })
                }
            } catch (e: CancellationException) { throw e
            } catch (_: Exception) { /* Optional identity metadata never blocks reading. */ }
        }
    }

    fun toggleBookmark(thread: ThreadItem) {
        val updated = store.toggleBookmark(thread)
        if (updated == null) { messages.tryEmit("本地收藏已满，请先移除一些帖子"); return }
        bookmarks = updated
        messages.tryEmit(if (updated.any { it.id == thread.id }) "已保存到本地收藏" else "已移出本地收藏")
    }

    private val backupDelegate = lazy {
        BackupController(viewModelScope, getApplication<Application>().contentResolver, store, themeStore,
            owner = { account.uid.takeIf { account.loggedIn && it.isNotBlank() } },
            canRestore = { !themeBusy && !fontBusy && !fontsLoading && publishing?.sending != true &&
                composer == null && !chats.sending && pending == null },
            onAppearance = ::reloadAppearance, onDrafts = { publishing = null }, onChats = chats::onBackupRestored)
    }

    internal val backups by backupDelegate

    private fun invalidatePrivateBackups() {
        if (backupDelegate.isInitialized()) backups.accountChanged()
    }

    private fun reloadAppearance(packs: List<ThemePack>) {
        discoveryPreferences = DiscoveryPreferences(getApplication())
        val follows = discoveryPreferences.layout.selectFollowing(followingSelected)
        if (follows != followingSelected) {
            followingSelected = follows
            if (follows && account.loggedIn && following.page == 0 && !following.loading) loadFollowing(true)
        }
        customThemes = packs
        customTheme = packs.firstOrNull { it.id == store.customThemeId }
        theme = store.theme
        visualStyle = store.visualStyle
        accentColor = customTheme?.let(store::customAccent) ?: store.accentColor
        glassPalette = store.glassPalette
        glassTransparency = store.glassTransparency
        navigationFadeEnabled = store.navigationFadeEnabled
        customNavigationFadeTransparency = store.navigationFadeTransparency
        motionSpeed = store.motionSpeed
        reduceMotion = store.reduceMotion
        richEffects = store.richEffects
        largeText = store.largeText
        textScale = store.textScale
        interfaceScale = store.interfaceScale
        scriptFontSettings = store.scriptFontSettings
        autoHideNavigation = store.autoHideNavigation
        showDecorativeBadges = store.showDecorativeBadges
        imageQuality = store.imageQuality
        feedImageQuality = store.feedImageQuality
        recommendationLines = store.recommendationLines
        recommendationMediaPercent = store.recommendationMediaPercent
    }

    fun setThemeMode(value: ThemeMode) { theme = value; store.theme = value }
    fun changeVisualStyle(value: VisualStyle) {
        store.customThemeId = null; customTheme = null
        store.visualStyle = value
        visualStyle = value
        accentColor = store.accentColor
    }
    internal fun changeFont(script: FontScript, value: AppFont) {
        if (fontsLoading || fontBusy) return
        saveFontSettings(scriptFontSettings.change(script, FontSelection.BuiltIn(value)))
        fontFeedback = null
    }

    private fun saveFontSettings(settings: ScriptFontSettings) {
        store.scriptFontSettings = settings
        scriptFontSettings = settings
        val selectedIds = FontScript.entries.mapNotNull { (settings[it] as? FontSelection.Imported)?.id }
        importedFontFamilies = importedFontFamilies.filterKeys { it in selectedIds }
    }

    private fun restoreFonts() {
        val previous = scriptFontSettings
        val selectedIds = FontScript.entries.mapNotNull { (previous[it] as? FontSelection.Imported)?.id }.toSet()
        viewModelScope.launch {
            try {
                val (fonts, loaded) = withContext(Dispatchers.IO) {
                    val list = importedFontStore.all()
                    list to list.filter { it.id in selectedIds }.mapNotNull { entry ->
                        readFontFamily(entry.file)?.let { entry.id to it }
                    }.toMap()
                }
                importedFonts = fonts
                importedFontFamilies = loaded
                val restored = previous.resetImportedIf { it !in loaded }
                if (restored != previous) {
                    saveFontSettings(restored)
                    fontFeedback = FontSettingsFeedback("部分字体无法加载，对应语言已恢复为跟随主题。", true)
                }
            } finally {
                fontsLoading = false
            }
        }
    }

    internal fun importFont(uri: Uri) = changeImportedFonts("无法读取或保存这个字体，请重新选择文件。") {
        val imported = withContext(Dispatchers.IO) {
            val resolver = getApplication<Application>().contentResolver
            val name = try {
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    val column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (column >= 0 && cursor.moveToFirst()) cursor.getString(column) else null
                }
            } catch (_: RuntimeException) {
                null // Some document providers only expose a stream.
            }
            resolver.openInputStream(uri)?.use { input ->
                importedFontStore.import(name, input) { readFontFamily(it) != null }
            } ?: throw IOException("无法读取字体文件")
        }
        importedFonts = (importedFonts + imported).sortedWith(compareBy({ it.name }, { it.id }))
        fontFeedback = FontSettingsFeedback("已添加 ${imported.name}，点选后应用。")
    }

    internal suspend fun previewFont(font: ImportedFont): FontFamily? = withContext(Dispatchers.IO) { readFontFamily(font.file) }

    internal fun chooseImportedFont(script: FontScript, font: ImportedFont) =
        changeImportedFonts("无法应用这个字体，请尝试重新添加。") {
            val choice = FontSelection.Imported(font.id)
            if (scriptFontSettings[script] == choice) return@changeImportedFonts
            val family = loadedImportedFont(font.id) ?: previewFont(font) ?: throw IOException("无法加载字体")
            importedFontFamilies = importedFontFamilies + (font.id to family)
            saveFontSettings(scriptFontSettings.change(script, choice))
        }

    internal fun removeImportedFont(font: ImportedFont) = changeImportedFonts("无法移除这个字体，请重试。") {
        withContext(Dispatchers.IO) { importedFontStore.remove(font.id) }
        val reset = FontScript.entries.filter { scriptFontSettings[it] == FontSelection.Imported(font.id) }
        if (reset.isNotEmpty()) {
            saveFontSettings(scriptFontSettings.resetImportedIf { it == font.id })
            val changed = reset.joinToString("、") { it.label }
            fontFeedback = FontSettingsFeedback("已移除字体，${changed}字体已恢复为跟随主题。")
        } else {
            fontFeedback = FontSettingsFeedback("已移除 ${font.name}。")
        }
        importedFonts = importedFonts.filterNot { it.id == font.id }
    }

    private fun changeImportedFonts(failure: String, action: suspend () -> Unit) {
        if (fontsLoading || fontBusy) return
        fontBusy = true
        fontFeedback = null
        viewModelScope.launch {
            try {
                action()
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: FontImportException) {
                fontFeedback = FontSettingsFeedback(ex.message ?: failure, true)
            } catch (_: Exception) {
                fontFeedback = FontSettingsFeedback(failure, true)
            } finally {
                fontBusy = false
            }
        }
    }

    private fun readFontFamily(file: File): FontFamily? = try {
        Typeface.Builder(file).build()?.let { FontFamily(it) }
    } catch (_: RuntimeException) {
        null
    }
    fun chooseCustomTheme(pack: ThemePack) {
        customTheme = pack; store.customThemeId = pack.id; accentColor = store.customAccent(pack)
    }
    fun dismissThemePreview() { themeImportPreview = null }
    fun dismissThemeError() { themeError = null }
    fun importTheme(uri: Uri) {
        if (themeBusy) return
        themeBusy = true; themeError = null
        viewModelScope.launch {
            try {
                themeImportPreview = withContext(Dispatchers.IO) {
                    getApplication<Application>().contentResolver.openInputStream(uri)?.use(ThemePackCodec::read)
                        ?: error("无法读取主题文件，请从系统文件选择器重新选择")
                }
            } catch(e: CancellationException) { throw e
            } catch(e: Exception) { themeError = e.message ?: "无法读取主题包"
            } finally { themeBusy = false }
        }
    }
    fun saveImportedTheme() {
        val pack = themeImportPreview ?: return
        if (themeBusy) return
        themeBusy = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { themeStore.save(pack) }
                customThemes = withContext(Dispatchers.IO) { themeStore.all() }
                chooseCustomTheme(pack); themeImportPreview = null; messages.tryEmit("已导入并应用 ${pack.name}")
            } catch(e: CancellationException) { throw e
            } catch(e: Exception) { themeError = e.message ?: "无法保存主题"
            } finally { themeBusy = false }
        }
    }
    fun deleteTheme(pack: ThemePack) {
        if (themeBusy) return
        themeBusy = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { themeStore.delete(pack.id) }
                if (customTheme?.id == pack.id) changeVisualStyle(visualStyle)
                store.forgetThemeAccent(pack.id)
                customThemes = withContext(Dispatchers.IO) { themeStore.all() }
            } catch(e: CancellationException) { throw e
            } catch(e: Exception) { themeError = e.message ?: "无法删除主题"
            } finally { themeBusy = false }
        }
    }
    fun exportThemeExample(uri: Uri) {
        if (themeBusy) return
        themeBusy = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    getApplication<Application>().contentResolver.openOutputStream(uri)?.use { it.write(ThemePackCodec.encode(ThemePackCodec.example)) }
                        ?: error("无法写入所选位置")
                }
                messages.tryEmit("示例主题已导出")
            } catch(e: CancellationException) { throw e
            } catch(e: Exception) { themeError = e.message ?: "导出失败"
            } finally { themeBusy = false }
        }
    }
    fun setLargeReading(value: Boolean) { largeText = value; store.largeText = value }
    fun changeTextScale(value: Float) { store.textScale = value; textScale = store.textScale }
    fun changeInterfaceScale(value: Float) { store.interfaceScale = value; interfaceScale = store.interfaceScale }
    fun changeRichEffects(value: Boolean) { richEffects = value; store.richEffects = value }
    fun previewGlassTransparency(value: Float) { glassTransparency = value.coerceIn(0f, 1f) }
    fun saveGlassTransparency() { store.glassTransparency = glassTransparency }
    fun changeNavigationFadeEnabled(enabled: Boolean) {
        navigationFadeEnabled = enabled
        store.navigationFadeEnabled = enabled
    }
    fun previewNavigationFadeTransparency(value: Float) {
        if (value.isFinite()) customNavigationFadeTransparency = value.coerceIn(0f, 1f)
    }
    fun saveNavigationFadeTransparency() { store.navigationFadeTransparency = customNavigationFadeTransparency }
    fun changeGlassPalette(value: GlassPalette) {
        store.glassPalette = value
        glassPalette = value
        accentColor = store.accentColor
    }
    fun changeAccent(value: String) {
        val hex = value.trim().removePrefix("#").uppercase()
        if (!Regex("[0-9A-F]{6}").matches(hex)) return
        accentColor = hex; store.accentColor = hex
    }
    fun changeMotionSpeed(value: Float) {
        store.motionSpeed = value
        motionSpeed = store.motionSpeed
    }
    fun changeReduceMotion(value: Boolean) { reduceMotion = value; store.reduceMotion = value }
    fun changeAutoHideNavigation(value: Boolean) { autoHideNavigation = value; store.autoHideNavigation = value }

    internal var activityAttached = false
    private var pendingTask: TaskCheckpoint? = null
    internal var visiblePost: (() -> Pair<String, Int>)? = null

    internal fun taskCheckpoint(): TaskCheckpoint {
        pendingTask?.let { return it }
        val thread = reading
        val (post, offset) = visiblePost?.invoke() ?: ("" to 0)
        val item = thread?.posts?.firstOrNull { it.id == post }
        val page = if (item == null || item.floor == 1) 1 else thread.postPages[post] ?: thread.firstLoadedPage
        return TaskCheckpoint(account.uid.ifBlank { "guest" }, tab, thread?.id.orEmpty(), item?.id.orEmpty(), page,
            if (item == null) 0 else offset, thread?.onlyAuthor == true, thread?.sort ?: ReplySort.Ascending,
            thread == null && panel?.kind == PanelKind.Publish)
    }

    internal fun restoreTaskOnce(raw: String?) {
        if (!activityAttached) pendingTask = TaskCheckpoint.decode(raw)
    }

    private fun resumeTask(uid: String) {
        val task = pendingTask ?: return
        pendingTask = null
        if (!task.matches(uid) || pageRoute != "tab:Feed") return
        navigateTab(task.tab)
        if (task.publishing) {
            openPublishing()
            return
        }
        if (task.thread.isEmpty()) return
        val state = ReadingState(task.thread, onlyAuthor = task.authorOnly, sort = task.sort)
        reading = state
        readingJob = viewModelScope.launch {
            try {
                val first = api.detail(task.thread, 1, task.authorOnly, sort = task.sort)
                val page = if (task.page == 1) first else try {
                    ReplyLocation.withRoot(first, api.detail(task.thread, task.page, task.authorOnly, sort = task.sort))
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { first }
                if (reading?.id != task.thread) return@launch
                val anchor = task.post.takeIf { id -> page.posts.any { it.id == id } }.orEmpty()
                reading = state.copy(summary = page.thread, posts = page.posts, page = page.page,
                    firstLoadedPage = page.page, hasMore = page.hasMore, loading = false,
                    positionRequest = System.currentTimeMillis(), restoredPostId = anchor, restoreOffset = if (anchor.isEmpty()) 0 else task.offset)
                if (task.post.isNotEmpty() && anchor.isEmpty()) messages.tryEmit("原来的楼层暂时不可用，已打开可读内容")
                enrichAuthor(page.thread)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (reading?.id == task.thread) reading = state.copy(loading = false, error = friendly(e))
            }
        }
    }

    fun refreshAccount() {
        if (loggingOut || accountJob?.isActive == true || pending != null) return
        val previous = account
        account = account.copy(loading = true, error = null)
        accountJob = viewModelScope.launch {
            try {
                val result = api.account()
                account = result
                if (!result.loading) {
                    signSchedule.owner = result.uid.takeIf { result.loggedIn }.orEmpty()
                }
                reminders.accountChanged(result.uid.takeIf { result.loggedIn }.orEmpty())
                if (previous.uid != result.uid || previous.loggedIn != result.loggedIn) {
                    invalidatePrivateBackups()
                    val guestReply = composer?.takeIf { result.loggedIn && it.owner == "guest" && reading?.id == it.thread.id }
                    val guestReplyFloor = composerFloorReturn
                    resetSubmissionAccount(result.uid)
                    if (guestReply != null) {
                        composer = guestReply
                        composerFloorReturn = guestReplyFloor
                    }
                    chatJob?.cancel(); groupChats = GroupChatsState(); chats.bind(AccountState())
                    resetSignStatuses()
                    resetFollowing()
                    panelJob?.cancel(); panel = null; returns = emptyList()
                    streamJob?.cancel(); stream = FeedState(); loadStream(true)
                    if (result.loggedIn && followingSelected) loadFollowing(true)
                    reloadDiscoveryForAccount()
                    if (forumOpen) loadForum(true)
                    if (reading != null) loadReplies(true)
                }
                resumeTask(result.uid)
                if (pendingSignTile && !result.loading) {
                    pendingSignTile = false
                    openPanel(PanelKind.Forums)
                }
                openPendingNotice(result)
                prefetchSignStatuses()
            } catch (error: CancellationException) { throw error
            } catch (error: Exception) {
                // The identity is unverified. Do not keep another account's cached forums
                // visible or let an older read repopulate them after this reset.
                clearUnverifiedAccount(friendly(error), error is LoginExpiredException)
            }
        }
    }

    fun logout() {
        if (loggingOut) return
        if (pending != null) { messages.tryEmit("请等待当前操作结束"); return }
        loggingOut = true
        accountJob?.cancel()
        closeComposer()
        pendingNotice = null
        resetSubmissionAccount("")
        clearUnverifiedAccount(message = null, expired = true)
        BaiduSession.clear {
            loggingOut = false
            account = AccountState()
            streamJob?.cancel(); stream = FeedState(); loadStream(true)
            reloadDiscoveryForAccount()
            loadForum(true)
            closeFloor()
            if (reading != null) loadReplies(true)
            messages.tryEmit("已退出当前设备的百度账号")
        }
    }

    private fun requireAccount(): Boolean {
        if (account.loading) { messages.tryEmit("正在确认账号状态，请稍候"); return false }
        if (!account.loggedIn) { login(); return false }
        return true
    }

    private fun resetSubmissionAccount(owner: String) {
        dismissForumExtras()
        ++submissionGeneration
        submissionJob?.let { job ->
            if (job.isActive) pending = null
            job.cancel()
        }
        submissionJob = null
        publishing = null; composer = null; composerFloorReturn = null
        cloudSaved = emptyMap()
        cloudWrite = owner.takeIf { it.isNotBlank() }?.let(store::cloudWrite)
        cloudWriteVisible = cloudWrite != null
    }

    fun like(thread: ThreadItem, post: PostItem? = null) {
        if (!writableAction()) return
        if (pending != null || !requireAccount()) return
        val key = "like:${thread.id}:${post?.id.orEmpty()}"
        pending = key
        interactionJob = viewModelScope.launch {
            try {
                val reference = if (post == null && !thread.likesKnown) api.detail(thread.id, 1).thread else thread
                val liked = post?.liked ?: reference.liked
                val fid = reference.forumId.ifBlank { api.detail(thread.id, 1).thread.forumId }
                api.likePost(thread.id, post?.id.orEmpty(), liked, isComment = post?.floor == 0, forumId = fid)
                val delta = if (liked) -1 else 1
                if (post == null) {
                    fun update(item: ThreadItem) = if (item.id == thread.id) item.copy(liked = !liked, likes = (reference.likes + delta).coerceAtLeast(0), likesKnown = true) else item
                    feed = feed.copy(threads = feed.threads.map(::update))
                    stream = stream.copy(threads = stream.threads.map(::update))
                    following = following.copy(threads = following.threads.map(::update))
                    reading?.let { current -> reading = current.copy(summary = current.summary?.let(::update)) }
                    reading?.let { current -> reading = current.copy(posts = current.posts.map { if (it.floor == 1) it.copy(liked = !liked, likes = (reference.likes + delta).coerceAtLeast(0)) else it }) }
                    panel = panel?.copy(items = panel!!.items.map { it.copy(thread = update(it.thread)) }, results = panel!!.results.copy(threads = panel!!.results.threads.map(::update)))
                } else {
                    reading?.let { current -> reading = current.copy(posts = current.posts.map { if (it.id == post.id) it.copy(liked = !liked, likes = (it.likes + delta).coerceAtLeast(0)) else it }) }
                    floor?.let { current -> floor = current.copy(
                        parent = if (current.parent.id == post.id) current.parent.copy(liked = !liked, likes = (current.parent.likes + delta).coerceAtLeast(0)) else current.parent,
                        posts = current.posts.map { if (it.id == post.id) it.copy(liked = !liked, likes = (it.likes + delta).coerceAtLeast(0)) else it }) }
                }
                // The selected button and server-confirmed count already
                // acknowledge success; don't interrupt reading with a snackbar.
            } catch (error: CancellationException) { throw error
            } catch (error: Exception) { expireIfNeeded(error); interactionError = friendly(error)
            } finally { pending = null }
        }
    }

    fun followForum() {
        if (pending != null || feed.loading || !requireAccount()) return
        val target = forum
        val fid = feed.forumId
        val undo = feed.followed
        val owner = account.uid
        if (fid.isBlank()) { messages.tryEmit("请等待吧信息加载完成"); return }
        pending = "follow:$fid"
        interactionJob = viewModelScope.launch {
            try {
                api.followForum(fid, target, undo)
                if (!account.loggedIn || account.uid != owner) return@launch
                if (forum == target) feed = feed.copy(followed = !undo)
                // Preserve this account's recommendations if the confirming refresh is offline.
                resetDiscovery(discovery.afterFollow(fid, target, followed = !undo))
                loadDiscovery()
                resetFollowing()
                if (followingSelected && !hotSelected) loadFollowing(true)
                messages.tryEmit(if (undo) "已取消关注${target}吧" else "已关注${target}吧")
            } catch (error: CancellationException) { throw error
            } catch (error: Exception) { expireIfNeeded(error); messages.tryEmit(friendly(error))
            } finally { pending = null }
        }
    }

    fun openComposer(parent: PostItem? = null, target: PostItem? = null) {
        if (!writableAction()) return
        val thread = reading?.summary ?: return
        if (parent != null && parent.floor <= 0) {
            if (pending != null) return
            val owner = account.uid
            pending = "resolve-reply:${parent.id}"
            interactionJob = viewModelScope.launch {
                try {
                    val resolved = api.resolveReplyParent(thread.id, parent)
                    if (reading?.id != thread.id || account.uid != owner) return@launch
                    reading = reading?.let { state -> state.copy(posts = state.posts.map { if (it.id == resolved.id) it.copy(floor = resolved.floor) else it }) }
                    floor = floor?.let { state -> if (state.parent.id == resolved.id) state.copy(parent = resolved) else state }
                    openComposer(resolved, target)
                } catch (error: CancellationException) { throw error
                } catch (error: Exception) { messages.tryEmit(friendly(error))
                } finally { pending = null }
            }
            return
        }
        val state = ComposerState(thread, parent, owner = account.uid.ifBlank { "guest" }, target = target)
        composerFloorReturn = floor
        closeFloor()
        val uncertain = store.draftUncertain(state.draftKey)
        composer = state.copy(text = store.draft(state.draftKey), images = store.commentImages(state.draftKey), uncertain = uncertain,
            error = if (uncertain) "上次发送结果未确认，请先查看原帖，避免重复发送" else null)
    }

    fun editComment(value: String) {
        val current = composer ?: return
        if (current.sending || current.uncertain || value.length > 10000) return
        composer = current.copy(text = value, error = null)
        store.saveCommentDraft(current.draftKey, value, current.images)
    }

    internal fun attachSticker(draftKey: String, sticker: SavedSticker) {
        val current = composer?.takeIf { it.draftKey == draftKey && !it.sending && !it.uncertain } ?: return
        if (stickers.busy || sticker !in stickers.entries || current.images.size >= DraftAttachments.ReplyLimit ||
            current.images.any { it.uri == sticker.uri }) return
        editCommentImages(draftKey, current.images + DraftImage(sticker.uri))
    }

    fun editCommentImages(draftKey: String, images: List<DraftImage>) {
        val current = composer ?: return
        if (current.draftKey != draftKey || current.sending || current.uncertain) return
        val selected = images.filter { it.uri.startsWith("content://") }.distinctBy { it.uri }.take(DraftAttachments.ReplyLimit)
        composer = current.copy(images = selected, error = null)
        store.saveCommentDraft(draftKey, current.text, selected)
    }

    fun closeComposer() {
        val current = composer ?: return
        if (current.sending || pending == "comment-review") return
        store.saveCommentDraft(current.draftKey, current.text, current.images)
        composer = null
        composerFloorReturn?.takeIf { reading?.id == current.thread.id }?.let { previous ->
            floor = previous.copy(loading = false)
            // Opening the editor cancels the floor request. Resume it instead of
            // restoring an orphaned loading flag with no job behind it.
            if (previous.loading) loadFloor()
        }
        composerFloorReturn = null
    }

    fun acknowledgeCommentResult(sent: Boolean = false) {
        val current = composer ?: return
        if (current.sending || !current.uncertain || pending != null) return
        pending = "comment-review"
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                val next = if (sent) current.copy(text = "", images = emptyList()) else current
                val saved = store.commitCommentDraft(current.draftKey, next.text, next.images)
                if (composer == current) {
                    composer = if (saved) next.copy(uncertain = false, error = null)
                        else current.copy(error = "未能保存核对结果，请检查存储空间")
                    if (saved && sent) {
                        pending = null
                        closeComposer()
                    }
                }
            } finally { if (pending == "comment-review") pending = null }
        }
    }

    fun sendComment() {
        if (!writableAction()) return
        val original = composer ?: return
        val current = if (original.owner == "guest" && account.loggedIn) original.copy(owner = account.uid) else original
        if (pending != null || current.sending || current.uncertain || !current.hasContent || !requireAccount()) return
        if (current.owner != account.uid) {
            composer = original.copy(error = "账号已切换，请关闭后重新打开回复框")
            return
        }
        val movedFrom = original.draftKey.takeIf { it != current.draftKey }
        if (movedFrom != null && (store.draftUncertain(current.draftKey) || store.draft(current.draftKey).isNotBlank() ||
                store.commentImages(current.draftKey).isNotEmpty())) {
            composer = original.copy(error = "当前账号已有这条回复的草稿，请关闭后重新打开查看")
            return
        }
        pending = "comment:${current.thread.id}"
        composer = original.copy(sending = true, progress = "准备发送…", error = null)
        val generation = ++submissionGeneration
        submissionJob = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val attempt = SubmissionAttempt()
            val queue = PublishingUploadQueue(current.images)
            var savedDraft = original
            try {
                if (!store.commitCommentDraft(current.draftKey, current.text, current.images, movedFrom = movedFrom)) {
                    throw IOException("无法保存评论草稿，已停止发送")
                }
                savedDraft = current
                if (!currentSubmission(generation, current.owner)) return@launch
                composer = current.copy(sending = true, progress = "准备发送…", error = null)
                val fid = current.thread.forumId.ifBlank { api.forum(current.thread.forum, 1).forumId }
                if (fid.isBlank()) throw IOException("没有获取到吧信息，请刷新后重试")
                val session = api.writeSession(current.owner)
                val images = queue.run(
                    upload = { image, index ->
                        api.uploadImage(getApplication(), image.uri, session) { percent ->
                            viewModelScope.launch {
                                if (!currentSubmission(generation, current.owner) || queue.activeIndex != index) return@launch
                                val live = composer ?: return@launch
                                if (!live.sending || live.images.getOrNull(index)?.code?.isNotBlank() != false) return@launch
                                composer = live.copy(images = live.images.mapIndexed { i, item ->
                                    if (i == index) item.copy(stage = UploadStage.Uploading, percent = percent) else item
                                })
                            }
                        }
                    },
                    persist = { attachments ->
                        store.commitCommentDraft(current.draftKey, current.text, attachments)
                    },
                    changed = { attachments, index ->
                        if (!currentSubmission(generation, current.owner)) throw CancellationException()
                        composer = composer?.copy(images = attachments, progress = "上传图片 ${index + 1}/${current.images.size}")
                    },
                )
                if (!currentSubmission(generation, current.owner)) return@launch
                composer = composer?.copy(progress = "正在发送评论…")
                api.comment(fid, current.thread.forum, current.thread.id, current.parent,
                    DraftAttachments.content(current.text, images), current.target, session) {
                    attempt.beforeDispatch {
                        currentSubmission(generation, current.owner) &&
                            store.commitCommentDraft(current.draftKey, current.text, images, uncertain = true)
                    }
                }
                attempt.serverAcknowledged()
                if (!currentSubmission(generation, current.owner)) return@launch
                if (!store.commitCommentDraft(current.draftKey, "", emptyList())) {
                    throw IOException("评论已提交，但草稿记录未能清除，请先核对，勿重复发送")
                }
                if (!currentSubmission(generation, current.owner)) return@launch
                composer = null
                composerFloorReturn = null
                messages.tryEmit("评论已提交，请刷新查看；内容可能需要审核")
                if (reading?.id == current.thread.id) loadReplies(true)
                closeFloor()
            } catch (error: CancellationException) {
                withContext(NonCancellable) { finishCommentFailure(savedDraft, generation, current.owner, attempt, queue, error) }
                throw error
            } catch (error: Exception) {
                withContext(NonCancellable) { finishCommentFailure(savedDraft, generation, current.owner, attempt, queue, error) }
            } finally { if (generation == submissionGeneration) { pending = null; submissionJob = null } }
        }
    }

    private suspend fun finishCommentFailure(draft: ComposerState, generation: Long, requestOwner: String,
        attempt: SubmissionAttempt, queue: PublishingUploadQueue, error: Exception) {
        if (!currentSubmission(generation, requestOwner)) return
        val uncertain = attempt.uncertain(error)
        val images = queue.images.mapIndexed { index, image ->
            if (index != queue.activeIndex || image.code.isNotBlank()) image else image.copy(
                stage = if (error is CancellationException) UploadStage.Queued else UploadStage.Failed, percent = 0)
        }
        val saved = store.commitCommentDraft(draft.draftKey, draft.text, images, uncertain)
        if (!currentSubmission(generation, requestOwner)) return
        composer = draft.copy(sending = false, progress = "", images = images, uncertain = uncertain || (!saved && attempt.dispatched), error =
            (if (error is CancellationException) "已停止等待" else friendly(error)) +
                if (!saved) "。草稿未能写入存储，请勿关闭编辑器"
                else if (uncertain) "。草稿已保留，请先核对原帖；取消不能撤回已发送的请求" else "。草稿已保留，可重试")
        expireIfNeeded(error)
    }
    fun officialThread(id: String) { webUrl = "https://tieba.baidu.com/p/$id" }
    fun login() { webUrl = "https://wappass.baidu.com/passport/?login&tpl=tb&u=https%3A%2F%2Ftieba.baidu.com%2F" }

    private fun expireIfNeeded(error: Exception) {
        if (loggingOut) return
        if (error is LoginExpiredException || error.cause is LoginExpiredException) {
            accountJob?.cancel()
            clearUnverifiedAccount("登录已失效，请重新登录", expired = true)
        }
    }

    private fun clearUnverifiedAccount(message: String?, expired: Boolean) {
        if (expired) reminders.disable()
        invalidatePrivateBackups()
        pendingTask = null
        if (pendingNotice != null) messages.tryEmit("暂时无法确认账号，请稍后在消息中查看互动")
        pendingNotice = null
        account = AccountState(loading = loggingOut, error = message)
        signSchedule.owner = ""
        chatJob?.cancel()
        groupChats = GroupChatsState()
        chats.bind(account)
        resetFollowing()
        resetSignStatuses()
        dismissForumExtras()
        panelJob?.cancel()
        // Keep an active editor available in case saving its draft also failed.
        panel = panel?.takeIf { it.kind == PanelKind.Publish && publishing != null }
        returns = emptyList()
        cloudSaved = emptyMap()
        cloudWrite = null
        cloudWriteVisible = false
        resetDiscovery(DiscoveryUiState(error = message))
    }

    private fun friendly(error: Exception): String = when (error) {
        is UnknownHostException -> "网络暂不可用，请检查连接后重试"
        is SocketTimeoutException -> "加载超时了，请再试一次"
        is IOException -> error.message?.takeIf { it.any { character -> character.code > 127 } } ?: "连接没有完成，请稍后重试"
        is IllegalArgumentException -> error.message?.take(160) ?: "请检查输入后重试"
        else -> "这次没能加载成功，请重试"
    }
}
