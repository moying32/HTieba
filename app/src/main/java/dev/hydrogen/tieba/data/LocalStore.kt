package dev.hydrogen.tieba.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal const val DEFAULT_INTERFACE_SCALE = .75f

class LocalStore(context: Context) {
    private val preferences = context.getSharedPreferences("reading", Context.MODE_PRIVATE)
    private val readingLock = Any()
    private var savedBookmarks: List<ThreadItem>? = null
    private var savedHistory: List<ThreadItem>? = null
    internal fun visibleNotices(owner: String): Set<NoticeKind> = NoticeKind.entries.filterTo(linkedSetOf()) {
        preferences.getBoolean("notice_home:$owner:${it.name}", true)
    }
    internal fun lastNoticeKind(owner: String): NoticeKind? = NoticeKind.entries.firstOrNull {
        it.name == preferences.getString("notice_selected:$owner", null)
    }
    internal fun setLastNoticeKind(owner: String, kind: NoticeKind) {
        preferences.edit().putString("notice_selected:$owner", kind.name).apply()
    }
    internal fun setNoticeVisible(owner: String, kind: NoticeKind, visible: Boolean) {
        preferences.edit().putBoolean("notice_home:$owner:${kind.name}", visible).apply()
    }
    internal fun pendingBlacklist(owner: String): PendingBlacklistChange? =
        PendingBlacklistChange.decode(preferences.getString("pending_blacklist:$owner", "").orEmpty())
    internal suspend fun persistBlacklistChange(owner: String, change: PendingBlacklistChange?): Boolean = withContext(Dispatchers.IO) {
        preferences.edit().apply {
            if (change == null) remove("pending_blacklist:$owner")
            else putString("pending_blacklist:$owner", change.encode())
        }.commit()
    }

    var contentFilters: ContentFilters
        get() = ContentFilters.decode(preferences.getString("content_filters", "{}").orEmpty())
        set(value) { preferences.edit().putString("content_filters", value.encode()).apply() }
    var showDecorativeBadges: Boolean
        get() = preferences.getBoolean("show_decorative_badges", true)
        set(value) { preferences.edit().putBoolean("show_decorative_badges", value).apply() }
    var feedImageQuality: ImageQuality
        get() = ImageQuality.entries.firstOrNull { it.name == preferences.getString("feed_image_quality", null) } ?: ImageQuality.Low
        set(value) { preferences.edit().putString("feed_image_quality", value.name).apply() }
    fun chatState(owner: String): String = preferences.getString("chat_v1:$owner", "{}").orEmpty()
    @Synchronized fun saveChatState(owner: String, json: String) { preferences.edit().putString("chat_v1:$owner", json).apply() }
    fun chatSeen(owner: String, key: String): Long = preferences.getLong("chat_seen:$owner:$key", 0L)
    fun saveChatSeen(owner: String, key: String, time: Long) { preferences.edit().putLong("chat_seen:$owner:$key", time).apply() }
    var legacyPrivateChat: Boolean
        // Upgrade requires a new opt-in because previous versions enabled this by default.
        get() = preferences.getBoolean("legacy_private_chat_opt_in", false)
        set(value) { preferences.edit().putBoolean("legacy_private_chat_opt_in", value).apply() }
    // An installation identifier, independent of hardware IDs and other apps.
    val installationId: String
        get() = preferences.getString("installation_id", null) ?: java.util.UUID.randomUUID().toString().also {
            preferences.edit().putString("installation_id", it).apply()
        }
    var lastForum: String
        get() = preferences.getString("last_forum", "Minecraft") ?: "Minecraft"
        set(value) { preferences.edit().putString("last_forum", value).apply() }
    var theme: ThemeMode
        get() = ThemeMode.entries.firstOrNull { it.name == preferences.getString("theme", null) } ?: ThemeMode.System
        set(value) { preferences.edit().putString("theme", value.name).apply() }
    var largeText: Boolean
        get() = preferences.getBoolean("large_text", false)
        set(value) { preferences.edit().putBoolean("large_text", value).apply() }
    var richEffects: Boolean
        get() = preferences.getBoolean("rich_effects", true)
        set(value) { preferences.edit().putBoolean("rich_effects", value).apply() }
    private val oldVisualStyle get() = preferences.getString("visual_style", null)
    var glassPalette: GlassPalette
        get() = GlassPalette.fromStored(preferences.getString("glass_palette", null), oldVisualStyle)
        set(value) { preferences.edit().putString("glass_palette", value.name).apply() }
    var glassTransparency: Float
        get() = preferences.getFloat("glass_transparency", if (oldVisualStyle == "Frost") .22f else .68f)
            .takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: .68f
        set(value) {
            if (value.isFinite()) preferences.edit().putFloat("glass_transparency", value.coerceIn(0f, 1f)).apply()
        }
    var navigationFadeEnabled: Boolean
        get() = preferences.getBoolean("navigation_fade_enabled", true)
        set(value) { preferences.edit().putBoolean("navigation_fade_enabled", value).apply() }
    var navigationFadeTransparency: Float?
        get() = preferences.getFloat("navigation_fade_transparency", Float.NaN).takeIf(Float::isFinite)?.coerceIn(0f, 1f)
        set(value) {
            val edit = preferences.edit()
            when {
                value == null -> edit.remove("navigation_fade_transparency").apply()
                value.isFinite() -> edit.putFloat("navigation_fade_transparency", value.coerceIn(0f, 1f)).apply()
            }
        }
    private fun previousGlassAccent() = when (oldVisualStyle) {
        "Frost" -> preferences.getString("frost_accent_color", "535A99")
        "Margin" -> preferences.getString("margin_accent_color", "00AEEC")
        "Classic", null -> preferences.getString("accent_color", null)
        else -> null
    }
    var accentColor: String
        get() = customThemeId?.let { preferences.getString("theme_accent:$it", null) }
            ?: if (visualStyle == VisualStyle.Liquid) previousGlassAccent()
                ?: preferences.getString(VisualStyle.Liquid.accentPreferenceKey, glassPalette.accent)
                ?: glassPalette.accent
            else preferences.getString(visualStyle.accentPreferenceKey, visualStyle.defaultAccent) ?: visualStyle.defaultAccent
        set(value) {
            val customId = customThemeId
            if (customId == null && visualStyle == VisualStyle.Liquid && oldVisualStyle != VisualStyle.Liquid.name) {
                visualStyle = VisualStyle.Liquid
            }
            preferences.edit().putString(customId?.let { "theme_accent:$it" } ?: visualStyle.accentPreferenceKey, value).apply()
        }
    internal var scriptFontSettings: ScriptFontSettings
        get() = ScriptFontSettings.restore(preferences.getString("app_font", null),
            preferences.getString("app_font_chinese", null), preferences.getString("app_font_latin", null))
        set(value) {
            preferences.edit()
                .putString("app_font_chinese", value.chinese.encode())
                .putString("app_font_latin", value.latin.encode())
                .apply()
        }
    var customThemeId: String?
        get() = preferences.getString("custom_theme",null)
        set(value) { preferences.edit().apply { if (value == null) remove("custom_theme") else putString("custom_theme",value) }.apply() }
    fun customAccent(pack: ThemePack) = preferences.getString("theme_accent:${pack.id}",pack.accent) ?: pack.accent
    fun forgetThemeAccent(id: String) { preferences.edit().remove("theme_accent:$id").apply() }
    var visualStyle: VisualStyle
        get() = VisualStyle.fromStored(preferences.getString("visual_style", null))
        set(value) {
            val editor = preferences.edit().putString("visual_style", value.name)
                .putString("glass_palette", glassPalette.name).putFloat("glass_transparency", glassTransparency)
            previousGlassAccent()?.let { editor.putString(VisualStyle.Liquid.accentPreferenceKey, it) }
            editor.apply()
        }
    var reduceMotion: Boolean
        get() = preferences.getBoolean("reduce_motion", false)
        set(value) { preferences.edit().putBoolean("reduce_motion", value).apply() }
    var autoHideNavigation: Boolean
        get() = preferences.getBoolean("auto_hide_navigation", true)
        set(value) { preferences.edit().putBoolean("auto_hide_navigation", value).apply() }
    var textScale: Float
        get() = preferences.getFloat("text_scale", 1f).takeIf { it.isFinite() }?.coerceIn(.5f, 1.5f) ?: 1f
        set(value) { preferences.edit().putFloat("text_scale", value.takeIf { it.isFinite() }?.coerceIn(.5f, 1.5f) ?: 1f).apply() }
    var recommendationLines: Int
        get() = preferences.getInt("recommendation_lines", 4).coerceIn(2, 6)
        set(value) { preferences.edit().putInt("recommendation_lines", value.coerceIn(2, 6)).apply() }
    var recommendationMediaPercent: Int
        get() = preferences.getInt("recommendation_media_percent", 75).coerceIn(50, 100)
        set(value) { preferences.edit().putInt("recommendation_media_percent", value.coerceIn(50, 100)).apply() }
    var imageQuality: ImageQuality
        get() = ImageQuality.entries.firstOrNull { it.name == preferences.getString("image_quality",null) } ?: ImageQuality.High
        set(value) { preferences.edit().putString("image_quality",value.name).apply() }
    var interfaceScale: Float
        get() = preferences.getFloat("interface_scale", DEFAULT_INTERFACE_SCALE)
            .takeIf { it.isFinite() }?.coerceIn(.5f, 1.5f) ?: DEFAULT_INTERFACE_SCALE
        set(value) {
            val scale = value.takeIf { it.isFinite() }?.coerceIn(.5f, 1.5f) ?: DEFAULT_INTERFACE_SCALE
            preferences.edit().putFloat("interface_scale", scale).apply()
        }
    fun profileCover(uid: String): String = preferences.getString("profile_cover:$uid", "").orEmpty()
    fun setProfileCover(uid: String, value: String) { preferences.edit().putString("profile_cover:$uid", value).apply() }
    fun searchHistory(): List<String> = runCatching {
        val array = JSONArray(preferences.getString("search_history", "[]"))
        (0 until array.length()).map { array.getString(it) }
    }.getOrDefault(emptyList())
    internal fun forumSearchHistory(forum: String): List<String> = runCatching {
        val history = JSONArray(preferences.getString("forum_search:$forum", "[]"))
        (0 until history.length()).map { history.getString(it) }
    }.getOrDefault(emptyList())
    internal fun rememberForumSearch(forum: String, query: String) {
        val history = (listOf(query) + forumSearchHistory(forum)).distinct().take(20)
        preferences.edit().putString("forum_search:$forum", JSONArray(history).toString()).apply()
    }
    internal fun clearForumSearchHistory(forum: String) {
        preferences.edit().remove("forum_search:$forum").apply()
    }

    fun rememberSearch(query: String) { preferences.edit().putString("search_history", JSONArray((listOf(query) + searchHistory()).distinct().take(20)).toString()).apply() }
    fun clearSearchHistory() { preferences.edit().remove("search_history").apply() }
    fun removeHistory(ids: Set<String>): List<ThreadItem> = synchronized(readingLock) {
        history().filterNot { it.id in ids }.also {
            preferences.edit().putString("history", encodeThreads(it)).apply()
            savedHistory = it
        }
    }
    fun clearHistory() = synchronized(readingLock) {
        preferences.edit().remove("history").apply()
        savedHistory = emptyList()
    }

    fun history(): List<ThreadItem> = synchronized(readingLock) {
        savedHistory ?: readThreads("history").also { savedHistory = it }
    }

    fun rememberThread(thread: ThreadItem): List<ThreadItem> = synchronized(readingLock) {
        val current = history()
        if (current.firstOrNull() == thread && current.size <= ReadingHistoryLimit) return@synchronized current
        (sequenceOf(thread) + current.asSequence()).distinctBy(ThreadItem::id).take(ReadingHistoryLimit).toList().also {
            preferences.edit().putString("history", encodeThreads(it)).apply()
            savedHistory = it
        }
    }

    fun draft(key: String): String = preferences.getString("draft:$key", "").orEmpty()
    fun draftUncertain(key: String): Boolean = preferences.getBoolean("draft_uncertain:$key", false)

    fun setDraftUncertain(key: String, value: Boolean) {
        preferences.edit().putBoolean("draft_uncertain:$key", value).apply()
    }

    fun saveDraft(key: String, value: String) {
        preferences.edit().apply { if (value.isBlank()) remove("draft:$key") else putString("draft:$key", value) }.apply()
    }

    // Commit on IO before dispatch, atomically saving both body and uncertainty.
    suspend fun commitDraft(key: String, value: String, uncertain: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        preferences.edit().apply {
            if (value.isBlank()) remove("draft:$key") else putString("draft:$key", value)
            putBoolean("draft_uncertain:$key", uncertain)
        }.commit()
    }

    fun commentImages(key: String): List<DraftImage> = runCatching {
        DraftAttachments.decode(JSONArray(preferences.getString("draft_images:$key", "[]")), DraftAttachments.ReplyLimit)
    }.getOrDefault(emptyList())

    internal fun commentAttachmentUris(): Set<String> = preferences.all.asSequence()
        .filter { it.key.startsWith("draft_images:") }.mapNotNull { it.value as? String }
        .flatMap { encoded ->
            runCatching { DraftAttachments.decode(JSONArray(encoded), DraftAttachments.ReplyLimit) }
                .getOrDefault(emptyList()).asSequence()
        }.map(DraftImage::uri).toSet()

    fun saveCommentDraft(key: String, text: String, images: List<DraftImage>) {
        preferences.edit().writeCommentDraft(key, text, images).apply()
    }

    suspend fun commitCommentDraft(key: String, text: String, images: List<DraftImage>, uncertain: Boolean = false,
        movedFrom: String? = null): Boolean = withContext(Dispatchers.IO) {
        preferences.edit().apply {
            writeCommentDraft(key, text, images)
            putBoolean("draft_uncertain:$key", uncertain)
            if (movedFrom != null) {
                writeCommentDraft(movedFrom, "", emptyList())
                remove("draft_uncertain:$movedFrom")
            }
        }.commit()
    }

    private fun android.content.SharedPreferences.Editor.writeCommentDraft(key: String, text: String,
        images: List<DraftImage>) = apply {
        if (text.isBlank()) remove("draft:$key") else putString("draft:$key", text)
        if (images.isEmpty()) remove("draft_images:$key") else putString("draft_images:$key", DraftAttachments.encode(images).toString())
    }

    fun cloudWrite(owner: String): CloudWriteState? = CloudWriteState.restore(owner, preferences.getString("cloud_write:$owner", "").orEmpty())
    suspend fun commitCloudWrite(owner: String, state: CloudWriteState?): Boolean = withContext(Dispatchers.IO) {
        preferences.edit().apply {
            if (state == null) remove("cloud_write:$owner") else putString("cloud_write:$owner", state.encode())
        }.commit()
    }

    fun recentForums(): List<String> = runCatching {
        val array = JSONArray(preferences.getString("forums", "[]"))
        (0 until array.length()).map { array.getString(it) }
    }.getOrDefault(emptyList())

    fun rememberForum(name: String, current: List<String>): List<String> {
        val forums = (listOf(name) + current).distinctBy { it.lowercase() }.take(12)
        if (forums != current || lastForum != name) {
            preferences.edit().putString("forums", JSONArray(forums).toString()).putString("last_forum", name).apply()
        }
        return forums
    }

    fun bookmarks(): List<ThreadItem> = synchronized(readingLock) {
        savedBookmarks ?: readThreads("bookmarks").also { savedBookmarks = it }
    }

    internal fun toggleBookmark(thread: ThreadItem): List<ThreadItem>? = synchronized(readingLock) {
        val current = bookmarks()
        val next = if (current.any { it.id == thread.id }) current.filterNot { it.id == thread.id }
            else if (current.size < BookmarkLimit) listOf(thread) + current else return@synchronized null
        preferences.edit().putString("bookmarks", encodeThreads(next)).apply()
        savedBookmarks = next
        next
    }

    internal fun readingBackup(includeHistory: Boolean): ReadingBackup = synchronized(readingLock) {
        ReadingBackup(bookmarks(), if (includeHistory) history() else null)
    }

    internal fun restoreReadingBackup(backup: ReadingBackup): ReadingBackupMerge = synchronized(readingLock) {
        val merged = backup.mergeWith(bookmarks(), history())
        if (merged.addedBookmarks == 0 && merged.addedHistory == 0) return@synchronized merged
        val changes = buildMap {
            if (merged.addedBookmarks > 0) put("bookmarks", encodeThreads(merged.bookmarks))
            if (merged.addedHistory > 0) put("history", encodeThreads(merged.history))
        }
        val before = changes.keys.associateWith { preferences.getString(it, null) }
        // Persist all affected collections in one edit. Keep the previous in-memory view if the commit fails.
        val committed = preferences.edit().apply { changes.forEach { (key, value) -> putString(key, value) } }.commit()
        if (!committed) {
            preferences.edit().apply { before.forEach { (key, value) -> putString(key, value) } }.apply()
            throw java.io.IOException("无法保存阅读备份")
        }
        savedBookmarks = merged.bookmarks
        savedHistory = merged.history
        merged
    }

    internal fun appearanceBackup(themes: List<ThemePack>): AppearanceBackup {
        val fonts = scriptFontSettings
        val values = buildMap<String, Any> {
            put("theme", theme.name)
            put("visual_style", visualStyle.name)
            put("glass_palette", glassPalette.name)
            put("glass_transparency", glassTransparency)
            put("navigation_fade_enabled", navigationFadeEnabled)
            navigationFadeTransparency?.let { put("navigation_fade_transparency", it) }
            put("large_text", largeText)
            put("rich_effects", richEffects)
            put("reduce_motion", reduceMotion)
            put("auto_hide_navigation", autoHideNavigation)
            put("show_decorative_badges", showDecorativeBadges)
            put("text_scale", textScale)
            put("interface_scale", interfaceScale)
            put("image_quality", imageQuality.name)
            put("feed_image_quality", feedImageQuality.name)
            put("recommendation_lines", recommendationLines)
            put("recommendation_media_percent", recommendationMediaPercent)
            (fonts.chinese as? FontSelection.BuiltIn)?.let { put("app_font_chinese", it.encode()) }
            (fonts.latin as? FontSelection.BuiltIn)?.let { put("app_font_latin", it.encode()) }
            VisualStyle.entries.forEach { style ->
                val default = if (style == VisualStyle.Liquid) previousGlassAccent() ?: glassPalette.accent else style.defaultAccent
                put(style.accentPreferenceKey, preferences.getString(style.accentPreferenceKey, null) ?: default)
            }
        }
        return AppearanceBackup(values, themes, customThemeId, themes.associate { it.id to customAccent(it) })
    }

    internal fun restoreAppearance(data: AppearanceBackup, themes: ThemePackStore) = synchronized(themes) {
        val additions = data.additions(themes.all())
        val installed = mutableListOf<String>()
        val changes = buildMap<String, Any?> {
            put("navigation_fade_transparency", null)
            putAll(data.values)
            put("custom_theme", data.active)
            data.accents.forEach { (id, value) -> put("theme_accent:$id", value) }
        }
        try {
            additions.forEach { themes.save(it); installed.add(it.id) }
            val after = themes.all()
            check(after.containsAll(data.themes))
            commitBackup(changes)
            after
        } catch (failure: Exception) {
            installed.forEach { id -> runCatching { themes.delete(id) } }
            throw failure
        }
    }

    internal fun portableDrafts(owner: String) = collectDrafts(owner, preferences.all)

    @Synchronized internal fun restorePrivate(data: PrivateBackup, owner: String, oldChats: String, newChats: String?): Int {
        val missing = data.missingDrafts(owner, preferences.all)
        val changes = missing.toMutableMap()
        if (newChats != null) {
            check(chatState(owner) == oldChats)
            changes["chat_v1:$owner"] = newChats
        }
        commitBackup(changes)
        return missing.size
    }

    private fun commitBackup(changes: Map<String, Any?>) {
        if (changes.isEmpty()) return
        val current = preferences.all
        val before = changes.keys.associateWith { current[it] }
        fun edit(values: Map<String, Any?>) = preferences.edit().apply {
            values.forEach { (key, value) ->
                when (value) {
                    null -> remove(key)
                    is String -> putString(key, value)
                    is Float -> putFloat(key, value)
                    is Boolean -> putBoolean(key, value)
                    is Int -> putInt(key, value)
                    else -> error("无法保存此设置")
                }
            }
        }
        if (!edit(changes).commit()) {
            edit(before).apply()
            throw java.io.IOException("本机存储不可用")
        }
    }

    private fun readThreads(key: String): List<ThreadItem> =
        ThreadStorage.decodeList(preferences.getString(key, "[]").orEmpty())

    private fun encodeThreads(threads: List<ThreadItem>): String =
        JSONArray(threads.map(ThreadStorage::encode)).toString()
}
