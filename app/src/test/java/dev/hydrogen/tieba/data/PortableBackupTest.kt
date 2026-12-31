package dev.hydrogen.tieba.data

import dev.hydrogen.tieba.ui.Conversation
import dev.hydrogen.tieba.ui.ConversationBackup
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PortableBackupTest {
    @Test fun downloadListExcludesUnrelatedAndIncompleteFiles() {
        assertTrue(isSavedImage("HTieBa_139.jpg", "image/jpeg", 158))
        assertFalse(isSavedImage("other.jpg", "image/jpeg", 158))
        assertFalse(isSavedImage("HTieBa_139.apk", "application/octet-stream", 158))
        assertFalse(isSavedImage("HTieBa_139.jpg", "image/jpeg", 0))
    }

    private val pack = ThemePackCodec.example
    private val settings = mapOf<String, Any>(
        "large_text" to false, "rich_effects" to true, "navigation_fade_enabled" to false,
        "reduce_motion" to true, "auto_hide_navigation" to false, "show_decorative_badges" to true,
        "theme" to "Dark", "visual_style" to "Liquid", "glass_palette" to "Mist",
        "glass_transparency" to .7f, "text_scale" to 1.5f, "interface_scale" to .5f,
        "image_quality" to "Original", "feed_image_quality" to "Low", "recommendation_lines" to 4,
        "recommendation_media_percent" to 75, "app_font_chinese" to "SourceHanSerif", "app_font_latin" to "Inter"
    ) + VisualStyle.entries.associate { it.accentPreferenceKey to it.defaultAccent }
    private val snapshot = AppearanceBackup(settings, listOf(pack), pack.id, mapOf(pack.id to "00AB3C"))
    private fun rejects(block: () -> Unit) = assertTrue(runCatching(block).isFailure)

    @Test fun settingsAndCustomThemesRoundTrip() {
        val bytes = AppearanceCodec.encode(snapshot)
        assertEquals(snapshot, AppearanceCodec.read(bytes.inputStream()))
        assertEquals(pack.name, snapshot.styleName)
        assertEquals(listOf(pack), snapshot.additions(emptyList()))
        assertTrue(snapshot.additions(listOf(pack)).isEmpty())
        rejects { snapshot.additions(listOf(pack.copy(name = "另一主题"))) }
        rejects { snapshot.additions(List(20) { pack.copy(id = "theme-$it") }) }
    }

    private val layout = DiscoveryLayout(HomeTab.entries.reversed(), setOf(HomeTab.Messages, HomeTab.Compose),
        DiscoveryOption.entries.associateWith { it != DiscoveryOption.Recommendation })

    @Test fun prePixelBackupLeavesNewerLocalSettingsAlone() {
        val historical = snapshot.copy(values = settings - "pixel_accent_color")
        val restored = AppearanceCodec.read(AppearanceCodec.encode(historical).inputStream())
        val local = layout.preferences() + ("pixel_accent_color" to "123ABC")
        val merged = local + restored.preferenceChanges()
        assertEquals(historical, restored)
        local.forEach { (key, value) -> assertEquals(value, merged[key]) }
        rejects { AppearanceCodec.encode(historical.copy(values = historical.values + ("visual_style" to "Pixel"))) }
        rejects { AppearanceCodec.encode(historical.copy(values = historical.values - "liquid_accent_color")) }
    }

    @Test fun motionSpeedIsOptionalAndContinuous() {
        fun roundTrip(data: AppearanceBackup) = AppearanceCodec.read(AppearanceCodec.encode(data).inputStream())
        assertFalse(roundTrip(snapshot).preferenceChanges().containsKey("motion_speed"))
        for (speed in listOf(.1f, .73456f, 1f, 2f)) {
            val data = snapshot.copy(values = settings + ("motion_speed" to speed), layout = layout)
            assertEquals(speed, roundTrip(data).preferenceChanges()["motion_speed"])
        }
        for (bad in listOf(0f, .099f, 2.01f, "1.2")) {
            rejects { roundTrip(snapshot.copy(values = settings + ("motion_speed" to bad))) }
        }
    }

    @Test fun layoutAndColorsRestoreFromFileWithoutAccountPreferences() {
        val file = kotlin.io.path.createTempFile(suffix = ".json").toFile()
        try {
            val data = snapshot.copy(layout = layout)
            file.writeBytes(AppearanceCodec.encode(data))
            val restored = file.inputStream().use(AppearanceCodec::read)
            assertEquals(data, restored)
            val changes = restored.preferenceChanges()
            assertEquals("Profile,Messages,Compose,Browse,Feed", changes["navigation_order"])
            assertEquals(setOf("Messages", "Compose"), changes["hidden_navigation"])
            assertEquals(true, changes["wallpaper_colors"])
            assertEquals(true, changes["colored_header"])
            assertEquals(false, changes["show_feed_recommendation"])
            assertEquals(true, changes["followed_forum_grid"])
            assertFalse("pinned_followed_forums" in changes)
            assertFalse("account_read_only" in changes)
        } finally { file.delete() }
    }

    @Test fun layoutPreservesFullyHiddenNavigationAndChoosesAnEnabledFeed() {
        for (hidden in listOf(emptySet(), HomeTab.entries.toSet())) {
            val data = snapshot.copy(layout = layout.copy(hidden = hidden))
            assertEquals(data, AppearanceCodec.read(AppearanceCodec.encode(data).inputStream()))
        }
        assertTrue(layout.selectFollowing(false))
        val both = layout.copy(options = layout.options + (DiscoveryOption.Recommendation to true))
        assertTrue(both.selectFollowing(true))
        assertFalse(both.selectFollowing(false))
        assertFalse(both.copy(options = both.options + (DiscoveryOption.Following to false)).selectFollowing(true))
    }

    @Test fun invalidLayoutCannotReachTheRestoreEdit() {
        val json = AppearanceCodec.encode(snapshot.copy(layout = layout)).decodeToString()
        fun invalid(change: (JSONObject) -> Unit) {
            val root = JSONObject(json)
            change(root)
            rejects { AppearanceCodec.read(root.toString().byteInputStream()) }
        }
        invalid { it.put("version", 1) }
        invalid { it.remove("layout") }
        invalid { it.getJSONObject("settings").remove("pixel_accent_color") }
        invalid { it.getJSONObject("layout").put("navigation_order", "Feed,Feed,Browse,Profile,Compose") }
        invalid { it.getJSONObject("layout").put("navigation_order", "Feed,Profile") }
        invalid { it.getJSONObject("layout").getJSONArray("hidden_navigation").put("Invalid") }
        invalid { it.getJSONObject("layout").getJSONArray("hidden_navigation").put("Messages") }
        invalid { it.getJSONObject("layout").put("show_feed_following", false) }
        invalid { it.getJSONObject("layout").put("wallpaper_colors", "true") }
        invalid { it.getJSONObject("layout").put("pinned_followed_forums", "1:private") }
        invalid { it.getJSONObject("layout").remove("feed_floating_refresh") }
    }

    @Test fun settingsRejectNonPortableKeysAndInvalidValues() {
        for ((key, value) in mapOf("installation_id" to "bad", "legacy_private_chat" to true, "theme" to "unknown",
            "text_scale" to .49f, "interface_scale" to 1.51f, "glass_transparency" to -1, "recommendation_lines" to 7,
            "rich_effects" to 1, "app_font_latin" to "imported:unknown", "navigation_fade_transparency" to 1.01)) {
            rejects { AppearanceCodec.encode(snapshot.copy(values = settings + (key to value))) }
        }
        rejects { AppearanceCodec.encode(snapshot.copy(active = "missing")) }
        rejects { AppearanceCodec.encode(snapshot.copy(themes = listOf(pack, pack))) }
        rejects { AppearanceCodec.encode(snapshot.copy(accents = mapOf(pack.id to "xyz"))) }
    }

    @Test fun filesHaveSizeDepthAndTrailingDataChecks() {
        rejects { AppearanceCodec.read(ByteArray(1024 * 1024 + 1).inputStream()) }
        rejects { backupJson("[".repeat(4000).toByteArray()) }
        rejects { backupJson("{} garbage".toByteArray()) }
        rejects { backupJson("{]".toByteArray()) }
        rejects { backupJson(byteArrayOf(-1)) }
        val root = JSONObject(String(AppearanceCodec.encode(snapshot))).put("version", 2)
        rejects { AppearanceCodec.read(root.toString().byteInputStream()) }
    }

    @Test fun collectOnlySameAccountUnsentPlainText() {
        val post = PublishingDraft("9", "测试", "标题", "内容")
        val prefs = mapOf("draft:publish:9" to post.encode(), "draft:9:45:" to "回复", "draft:90:2:" to "other",
            "draft:9:1:2" to "unknown", "draft_uncertain:9:1:2" to true, "draft:9:5:2:4" to "photo",
            "draft_images:9:5:2:4" to "[{}]", "draft:chat:9:private:1" to "private", "draft:9:99::4" to "invalid")
        assertEquals(listOf(PortableDraft("publish", "内容", "测试", "标题"), PortableDraft("45:", "回复")), collectDrafts("9", prefs))
        assertTrue(collectDrafts("9", mapOf("draft:publish:9" to post.copy(uncertain = true).encode())).isEmpty())
        assertTrue(collectDrafts("9", mapOf("draft:publish:9" to post.copy(images = listOf(DraftImage("content://local"))).encode())).isEmpty())
        rejects { collectDrafts("guest", prefs) }
    }

    @Test fun mergePreservesOwnerAndUncertainMarkersAndIsIdempotent() {
        val data = PrivateBackup("9", listOf(PortableDraft("34:5:6", "回复"), PortableDraft("7:", "主楼")), null)
        val existing = mapOf("draft_uncertain:9:7:" to true)
        val first = data.missingDrafts("9", existing)
        assertEquals(mapOf("draft:9:34:5:6" to "回复"), first)
        assertTrue(data.missingDrafts("9", existing + first).isEmpty())
        rejects { data.missingDrafts("90", existing) }
        rejects { PortableDraft("chat:34:5", "invalid").validate() }
    }

    @Test fun encryptedArchiveBindsOwnerAndDetectsTampering() {
        val data = PrivateBackup("9", listOf(PortableDraft("34:5:6", "文字草稿测试")), null)
        val password = "regression-only-091".toCharArray()
        val encrypted = PrivateBackupCodec.encode(data, password)
        assertFalse(String(encrypted).contains("文字草稿测试"))
        assertFalse(encrypted.contentEquals(PrivateBackupCodec.encode(data, password)))
        assertEquals(data, PrivateBackupCodec.read(encrypted.inputStream(), password, "9"))
        rejects { PrivateBackupCodec.read(encrypted.inputStream(), password, "10") }
        rejects { PrivateBackupCodec.read(encrypted.inputStream(), "wrong-password".toCharArray(), "9") }
        encrypted[encrypted.lastIndex] = (encrypted.last().toInt() xor 1).toByte()
        rejects { PrivateBackupCodec.read(encrypted.inputStream(), password, "9") }
        rejects { PrivateBackupCodec.read(encrypted.take(23).toByteArray().inputStream(), password, "9") }
    }

    @Test fun chatArchiveOmitsPrivateMetadataAndRevokedMessages() {
        val message = ChatMessage("12", "22", "正文", 1600000000, 1, image = "image-reference", msgKey = "private-key")
        val chat = Conversation("22", Person("22", "测试"), messages = listOf(message, message.copy(id = "13", revoked = true),
            message.copy(id = "ack:1"), message.copy(id = "14", text = "withdrawn"), message.copy(id = "15", text = "", recalledIds = listOf("14"))))
        val archive = ConversationBackup.export(listOf(chat))
        assertFalse(archive.toString().contains("private-key"))
        assertFalse(archive.toString().contains("image-reference"))
        val imported = ConversationBackup.read(archive)
        assertEquals("12", imported.single().messages.single().id)
        assertTrue(ConversationBackup.missing(listOf(chat), imported).isEmpty())
        assertEquals(1, ConversationBackup.missing(listOf(chat.copy(room = ChatRoom("22", "群"))), imported).size)
        assertTrue(ConversationBackup.missing(List(100) { chat.copy(id = "1$it") }, imported).isEmpty())
    }

    @Test fun chatRestoreAppendsWithoutReserializingExistingRows() {
        val raw = """{"metadata":{"schema":7},"conversations":[{"id":"22","name":"原会话",
            "room":{"id":"22","name":"原群","futureRole":"owner"},"messages":[{"id":"1","sender":"33",
            "futureMessage":{"values":[null,1,true]}}],"futureConversation":[8,9]}]}"""
        val existing = Conversation("22", Person("22", "备份中的旧群"), room = ChatRoom("22", "旧群"))
        val incoming = Conversation("22", Person("22", "新增私信"))
        val (updated, added) = ConversationBackup.appendMissing(raw, listOf(existing, incoming))
        assertEquals(listOf(incoming), added)
        val after = JSONObject(requireNotNull(updated))
        val oldRow = after.getJSONArray("conversations").getJSONObject(0)
        assertEquals(7, after.getJSONObject("metadata").getInt("schema"))
        assertEquals("原会话", oldRow.getString("name"))
        assertEquals("[8,9]", oldRow.getJSONArray("futureConversation").toString())
        assertEquals("owner", oldRow.getJSONObject("room").getString("futureRole"))
        assertEquals("[null,1,true]", oldRow.getJSONArray("messages").getJSONObject(0)
            .getJSONObject("futureMessage").getJSONArray("values").toString())
        assertEquals(listOf("group:22", "private:22"), ConversationBackup.storedChats(after).map(Conversation::key))
        assertNull(ConversationBackup.appendMissing(updated, listOf(existing, incoming)).first)
    }

    @Test fun chatRestoreRejectsCorruptOrDuplicateExistingRecords() {
        val incoming = Conversation("22", Person("22", "新增会话"))
        val duplicate = """{"id":"10","name":"原会话"}"""
        rejects { ConversationBackup.appendMissing("""{"conversations":[42]}""", listOf(incoming)) }
        rejects { ConversationBackup.appendMissing("""{"conversations":[$duplicate,$duplicate]}""", listOf(incoming)) }
    }

}
