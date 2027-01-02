package dev.hydrogen.tieba.data

import java.io.IOException
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONObject
import org.json.JSONArray
import org.jsoup.Jsoup

internal data class ManagedForum(val id: String, val name: String, val role: String)
internal data class ForumBlock(val userId: String, val name: String, val days: Int)
internal data class ForumBlockPage(val users: List<ForumBlock>, val hasMore: Boolean)
internal data class RemovedForumPost(val threadId: String, val replyId: String, val title: String, val hidden: Boolean) {
    val key get() = "$threadId:$replyId"
}
internal data class ForumRecyclePage(val posts: List<RemovedForumPost>, val hasMore: Boolean)

internal enum class ForumPostAction(val label: String) {
    Pin("置顶帖子"), Unpin("取消置顶"), Feature("加精"), Unfeature("取消精华"), Delete("删除帖子"),
}

internal enum class OfficialModerationPage(val label: String, val path: String) {
    Members("成员与吧务权限", "/bawu2/platform/listMember"),
    PostLog("帖子操作日志", "/bawu2/platform/listPostLog"),
    UserLog("人员操作日志", "/bawu2/platform/listUserLog"),
}

internal fun OfficialModerationPage.url(forum: ManagedForum): String =
    (NativeProtocol.WEB_HOST + path).toHttpUrl().newBuilder()
        .addQueryParameter("word", forum.name).addQueryParameter("ie", "utf-8").build().toString()

internal data class ModerationRequest(val path: String, val fields: Map<String, String>)

internal fun moderationRequest(forum: ManagedForum, thread: ThreadItem, action: ForumPostAction): ModerationRequest {
    require(forum.id.toLongOrNull()?.let { it > 0 } == true && thread.id.toLongOrNull()?.let { it > 0 } == true)
    require(thread.forum.equals(forum.name, ignoreCase = true) && (thread.forumId.isBlank() || thread.forumId == forum.id)) {
        "目标帖子不在当前管理的吧"
    }
    val base = mapOf("fid" to forum.id, "z" to thread.id, "word" to forum.name)
    return when (action) {
        ForumPostAction.Pin, ForumPostAction.Unpin -> ModerationRequest("/c/c/bawu/committop",
            base + mapOf("is_member_top" to "0", "ntn" to if (action == ForumPostAction.Pin) "set" else ""))
        ForumPostAction.Feature, ForumPostAction.Unfeature -> ModerationRequest("/c/c/bawu/commitgood",
            if (action == ForumPostAction.Feature) base + mapOf("ntn" to "set", "cid" to "0") else base)
        ForumPostAction.Delete -> ModerationRequest("/c/c/bawu/delthread", base + ("is_frs_mask" to "0"))
    }
}

internal suspend fun TiebaApi.moderationAccess(owner: String, name: String): Pair<ManagedForum, ForumPage> {
    val session = verifiedSession(owner)
    val forum = forum(name, 1, ForumSort.Newest)
    if (forum.forumId.toLongOrNull()?.let { it > 0 } != true) throw IOException("贴吧没有返回有效的吧 ID")
    val role = checkModerationRole(forum.forumId, session)
    return ManagedForum(forum.forumId, forum.name, role) to forum
}

private suspend fun TiebaApi.checkModerationRole(forumId: String, session: WriteSession): String {
    val user = profile(session.owner)
    val portrait = user.portrait.substringBefore('?')
    if (portrait.isBlank()) throw IOException("无法确认当前账号的吧务身份")
    val root = moderationWeb("/mo/q/getAuthToolPerm", mapOf("forum_id" to forumId, "portrait" to portrait), session)
    return when (root.optJSONObject("data")?.optJSONObject("user")?.optString("role_type")) {
        "manager", "profess_admin" -> "吧主"
        "assist", "fourth_admin" -> "小吧主"
        else -> throw IOException("当前账号在该吧没有帖子管理权限")
    }
}

internal suspend fun TiebaApi.moderateForumPost(
    owner: String, forum: ManagedForum, thread: ThreadItem, action: ForumPostAction,
) {
    val request = moderationRequest(forum, thread, action)
    val session = writeSession(owner)
    checkModerationRole(forum.id, session)
    this.request(request.path, request.fields + ("tbs" to session.tbs), authenticated = true, session = session)
    session.requireCurrent()
}

internal suspend fun TiebaApi.blockForumAuthor(
    owner: String, forum: ManagedForum, thread: ThreadItem, days: Int, reason: String,
) {
    moderationRequest(forum, thread, ForumPostAction.Delete)
    require(days in setOf(1, 3, 10) && reason.isNotBlank() && reason.length <= 60)
    val uid = thread.author.id
    require(uid.toLongOrNull()?.let { it > 0 } == true && uid != owner) { "请选择有效的吧友账号" }
    val session = writeSession(owner)
    checkModerationRole(forum.id, session)
    val portrait = profile(uid).portrait.substringBefore('?')
    if (portrait.isBlank()) throw IOException("贴吧没有返回目标用户的身份标识")
    request("/c/c/bawu/commitprison", mapOf("fid" to forum.id, "word" to "-", "z" to "6",
        "portrait" to portrait, "day" to days.toString(), "reason" to reason, "is_loop_ban" to "0",
        "ntn" to "banid", "tbs" to session.tbs), authenticated = true, session = session)
    session.requireCurrent()
}

internal fun parseForumBlocks(root: JSONObject): ForumBlockPage {
    val data = root.getJSONObject("data")
    val page = data.getJSONObject("page")
    val content = data.getString("content")
    val users = Jsoup.parseBodyFragment(content).select("a[attr-uid]").mapNotNull { node ->
        val uid = node.attr("attr-uid").takeIf { it.toLongOrNull()?.let { id -> id > 0 } == true } ?: return@mapNotNull null
        ForumBlock(uid, node.attr("attr-nn").ifBlank { node.attr("attr-un").ifBlank { uid } },
            node.attr("attr-blockday").toIntOrNull() ?: 0)
    }.distinctBy { it.userId }
    if (users.isEmpty() && page.optInt("total_count") > 0 && page.optInt("pn") == 1) {
        throw IOException("未能识别百度返回的封禁列表")
    }
    val more = page.optBoolean("have_next") || page.optInt("have_next") == 1 ||
        page.optInt("pn") in 1 until page.optInt("total_page")
    return ForumBlockPage(users, more)
}

internal suspend fun TiebaApi.forumBlocks(owner: String, forum: ManagedForum, page: Int): ForumBlockPage {
    val session = verifiedSession(owner)
    return parseForumBlocks(moderationWeb("/mo/q/bawublock", mapOf("fn" to "-", "fid" to forum.id,
        "word" to forum.name, "is_ajax" to "1", "pn" to page.toString()), session))
}

internal suspend fun TiebaApi.unblockForumUser(owner: String, forum: ManagedForum, target: ForumBlock) {
    require(target.userId.toLongOrNull()?.let { it > 0 } == true)
    val session = writeSession(owner)
    checkModerationRole(forum.id, session)
    moderationWeb("/mo/q/bawublockclear", mapOf("fn" to "-", "fid" to forum.id, "block_un" to "-",
        "block_uid" to target.userId, "tbs" to session.tbs), session, post = true)
    session.requireCurrent()
}

internal fun parseForumRecycle(root: JSONObject): ForumRecyclePage {
    val body = root.getJSONObject("data")
    val page = body.getJSONObject("page")
    val rows = body.optJSONArray("thread_list") ?: JSONArray()
    val posts = CommunityParser.objects(rows).mapNotNull { row ->
        val thread = row.optJSONObject("thread_info") ?: return@mapNotNull null
        val reply = row.optJSONObject("sub_post_info")?.takeIf { it.length() != 0 }
            ?: row.optJSONObject("post_info")?.takeIf { it.length() != 0 }
        val tid = thread.optString("tid")
        val pid = if (reply == null) "0" else reply.optString("pid")
        if (tid.toLongOrNull()?.let { it > 0 } != true ||
            (reply != null && pid.toLongOrNull()?.let { it > 0 } != true)) return@mapNotNull null
        RemovedForumPost(tid, pid, CommunityParser.text(reply, "abstract").ifBlank {
            CommunityParser.text(thread, "title", "abstract").ifBlank { "帖子 $tid" }
        }, row.optInt("is_frs_mask") == 1)
    }.distinctBy { it.key }
    if (rows.length() > 0 && posts.isEmpty()) throw IOException("未能识别贴吧回收站条目")
    return ForumRecyclePage(posts, page.optBoolean("has_more") || page.optInt("has_more") == 1)
}

internal suspend fun TiebaApi.forumRecycle(owner: String, forum: ManagedForum, page: Int): ForumRecyclePage {
    val session = verifiedSession(owner)
    return parseForumRecycle(moderationWeb("/mo/q/manage/getRecoverList", mapOf("rn" to "20", "forum_id" to forum.id,
        "pn" to page.toString(), "type" to "1", "sub_type" to "1"), session))
}

internal suspend fun TiebaApi.restoreForumPost(owner: String, forum: ManagedForum, item: RemovedForumPost) {
    require(item.threadId.toLongOrNull()?.let { it > 0 } == true && item.replyId.toLongOrNull()?.let { it >= 0 } == true)
    val session = writeSession(owner)
    checkModerationRole(forum.id, session)
    moderationWeb("/mo/q/bawurecoverthread", mapOf("tbs" to session.tbs, "fn" to forum.name, "fid" to forum.id,
        "tid_list[]" to item.threadId, "pid_list[]" to item.replyId, "type_list[]" to if (item.replyId == "0") "0" else "1",
        "is_frs_mask_list[]" to if (item.hidden) "1" else "0"), session, post = true)
    session.requireCurrent()
}

private suspend fun TiebaApi.moderationWeb(path: String, fields: Map<String, String>, session: WriteSession, post: Boolean = false): JSONObject {
    session.requireCurrent()
    val url = (NativeProtocol.WEB_HOST + path).toHttpUrl().newBuilder()
    if (!post) fields.forEach { (key, value) -> url.addQueryParameter(key, value) }
    val request = Request.Builder().url(url.build()).header("Cookie", session.cookies)
        .header("Accept", "application/json").header("Referer", "https://tieba.baidu.com/")
    if (post) request.post(FormBody.Builder().apply { fields.forEach { (key, value) -> add(key, value) } }.build())
    val root = try { JSONObject(execute(request.build())) }
    catch (_: org.json.JSONException) { throw IOException("百度未返回可识别的吧务结果，请在官方管理页查看") }
    session.requireCurrent()
    NativeProtocol.ensureSuccess(root)
    return root
}
