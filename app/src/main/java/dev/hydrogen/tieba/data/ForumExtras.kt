package dev.hydrogen.tieba.data

import dev.hydrogen.tieba.data.ChatProto.b
import dev.hydrogen.tieba.data.ChatProto.bytes
import dev.hydrogen.tieba.data.ChatProto.n
import dev.hydrogen.tieba.data.ChatProto.number
import dev.hydrogen.tieba.data.ChatProto.s
import dev.hydrogen.tieba.data.ChatProto.text
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

internal data class ForumBroadcast(val id: Long, val title: String, val content: String, val timestamp: Long, val threadId: String?)
internal data class ForumBroadcastPage(val posts: List<ForumBroadcast>, val nextBefore: Long?)

internal object ForumExtrasProtocol {
    fun sections(raw: JSONObject): List<ForumSection> {
        val tabs = raw.optJSONArray("frs_main_tab_list") ?: raw.optJSONObject("nav_tab_info")?.optJSONArray("tab")
        return CommunityParser.objects(tabs).mapNotNull { tab ->
            val id = tab.optInt("tab_id")
            val type = tab.optInt("tab_type")
            val name = tab.optString("tab_name").trim()
            // External and media-specific tabs have their own rendering contracts.
            if (id > 0 && type == 15 && tab.optInt("is_general_tab") == 1 && name.isNotBlank()) {
                ForumSection(id, type, name.take(80))
            } else null
        }.distinctBy { it.id }
    }

    fun sectionRequest(forumId: String, section: ForumSection, page: Int): ByteArray {
        require(validCommunityUid(forumId) && page > 0 && section.id > 0 && section.type == 15)
        val common = ChatProto.encode(n(1, 2), s(2, CommunityPrivacyProtocol.clientVersion))
        return ChatProto.encode(b(1, ChatProto.encode(b(1, common), n(2, section.id.toLong()), n(3, forumId.toLong()),
            n(4, page.toLong()), n(5, 20), s(11, section.name), n(12, 1), n(13, 0), n(14, 15))))
    }

    fun broadcastRequest(forumId: String, bduss: String, before: Long): ByteArray {
        require(validCommunityUid(forumId) && bduss.isNotBlank() && before >= 0)
        val common = ChatProto.encode(n(1, 2), s(2, CommunityPrivacyProtocol.clientVersion), s(10, bduss))
        return ChatProto.encode(b(1, ChatProto.encode(b(1, common), n(2, 1), n(4, 15),
            n(5, forumId.toLong()), n(7, before))))
    }

    fun sectionPage(payload: ByteArray, forumId: String, forum: String, page: Int): StreamPage {
        val data = responseData(payload)
        val threads = data.filter { it.number == 1 && it.wire == 2 }.mapNotNull { field ->
            val thread = ChatProto.parse(field.bytes)
            val id = thread.number(1)
            if (id <= 0 || thread.number(59) != 0L || thread.text(193).let { it.isNotBlank() && it != "0" }) return@mapNotNull null
            val title = thread.text(3).trim().ifBlank { "帖子 $id" }
            ThreadItem(id.toString(), title, forum, forumId = forumId,
                timestamp = thread.number(45).coerceAtLeast(0), repliesKnown = false, likesKnown = false)
        }.distinctBy { it.id }
        return StreamPage(threads, page, data.number(2) == 1L)
    }

    fun broadcasts(payload: ByteArray, before: Long): ForumBroadcastPage {
        val data = responseData(payload)
        val entries = data.filter { it.number == 1 && it.wire == 2 }.mapNotNull { field ->
            val item = ChatProto.parse(field.bytes)
            val id = item.number(1)
            if (id <= 0 || (before > 0 && id >= before)) return@mapNotNull null
            val threadId = ChatProto.parse(item.bytes(10)).number(1).takeIf { it > 0 }?.toString()
            ForumBroadcast(id, item.text(2).trim(), item.text(3).trim(), item.number(6), threadId)
        }.distinctBy { it.id }
        return ForumBroadcastPage(entries, entries.minOfOrNull { it.id })
    }

    private fun responseData(payload: ByteArray): List<ChatProto.Field> {
        if (payload.firstOrNull() == '{'.code.toByte()) {
            val json = JSONObject(payload.toString(Charsets.UTF_8))
            val code = json.optString("error_code")
            if (code.isNotBlank() && code != "0") throw TiebaRejectedException(code, json.optString("error_msg").ifBlank { "百度暂时无法加载此内容" })
            throw IOException("百度未返回可识别的列表")
        }
        val root = ChatProto.parse(payload)
        val error = ChatProto.parse(root.bytes(1))
        val code = error.number(1)
        if (code != 0L) throw TiebaRejectedException(code.toString(), error.text(2).ifBlank { "百度暂时无法加载此内容" })
        val data = root.singleOrNull { it.number == 2 && it.wire == 2 } ?: throw IOException("百度未返回列表数据")
        return ChatProto.parse(data.bytes)
    }
}

internal suspend fun TiebaApi.forumSection(forumId: String, forum: String, section: ForumSection, page: Int): StreamPage {
    val payload = forumProto("/c/f/frs/generalTabList", 309622, ForumExtrasProtocol.sectionRequest(forumId, section, page))
    return withContext(Dispatchers.Default) { ForumExtrasProtocol.sectionPage(payload, forumId, forum, page) }
}

internal suspend fun TiebaApi.forumBroadcasts(forumId: String, session: WriteSession, before: Long): ForumBroadcastPage {
    session.requireCurrent()
    val payload = forumProto("/c/f/forum/getForumBroadcastList", 309669,
        ForumExtrasProtocol.broadcastRequest(forumId, session.bduss, before))
    session.requireCurrent()
    return withContext(Dispatchers.Default) { ForumExtrasProtocol.broadcasts(payload, before) }
}

internal suspend fun TiebaApi.forumProto(path: String, command: Int, packet: ByteArray, host: String = NativeProtocol.WEB_HOST): ByteArray {
    val body = MultipartBody.Builder("-*_r1999").setType(MultipartBody.FORM)
        .addFormDataPart("data", "file", packet.toRequestBody(null)).build()
    val request = Request.Builder().url("$host$path?cmd=$command")
        .header("User-Agent", "bdtb for Android ${CommunityPrivacyProtocol.clientVersion}")
        .header("x_bd_data_type", "protobuf")
        .header("Accept", "application/octet-stream").post(body).build()
    return executeBinary(request)
}
