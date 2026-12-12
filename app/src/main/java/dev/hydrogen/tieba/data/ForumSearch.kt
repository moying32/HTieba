package dev.hydrogen.tieba.data

import dev.hydrogen.tieba.data.CommunityParser.clean
import dev.hydrogen.tieba.data.CommunityParser.number
import dev.hydrogen.tieba.data.CommunityParser.objects
import dev.hydrogen.tieba.data.CommunityParser.text
import java.io.IOException
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject

enum class ForumSearchOrder(val label: String, internal val code: String) {
    Recent("按时间", "1"), Relevance("按相关度", "2"),
}

data class ForumSearchScope(
    val name: String,
    val id: String,
    val order: ForumSearchOrder = ForumSearchOrder.Recent,
    val topicsOnly: Boolean = false,
    val history: List<String> = emptyList(),
)

data class ForumSearchMatch(val thread: ThreadItem, val targetId: String, val nested: Boolean) {
    val key get() = "${thread.id}:$targetId"
}

internal data class ForumSearchPage(val matches: List<ForumSearchMatch>, val hasMore: Boolean)

internal suspend fun TiebaApi.searchForum(query: String, scope: ForumSearchScope, page: Int): ForumSearchPage {
    val referer = "${NativeProtocol.WEB_HOST}/mo/q/hybrid-usergrow-search/searchGlobal".toHttpUrl().newBuilder()
        .addQueryParameter("entryPage", "frs")
        .addQueryParameter("forumName", scope.name)
        .addQueryParameter("forumId", scope.id)
        .build().toString()
    val fields = mapOf("word" to query, "fname" to scope.name, "pn" to page.toString(), "rn" to "20",
        "st" to scope.order.code, "tt" to if (scope.topicsOnly) "1" else "2", "ct" to "2")
    return parseForumSearch(webGet("/mo/q/search/thread", fields, referer), scope, page)
}

internal fun parseForumSearch(response: JSONObject, scope: ForumSearchScope, page: Int): ForumSearchPage {
    val body = response.optJSONObject("data") ?: throw IOException("贴吧未返回吧内搜索结果")
    val matches = objects(body.optJSONArray("post_list")).mapNotNull { item ->
        val threadId = number(item, "tid", "thread_id")?.takeIf { it > 0 }?.toString() ?: return@mapNotNull null
        val forumId = number(item, "forum_id", "fid")?.takeIf { it > 0 }?.toString().orEmpty()
        val forumName = text(item, "forum_name").ifBlank { text(item.optJSONObject("forum_info"), "forum_name") }
        val inForum = if (scope.id.isNotBlank() && forumId.isNotBlank()) forumId == scope.id
            else forumName.equals(scope.name, ignoreCase = true)
        if (!inForum) return@mapNotNull null

        val mainPost = item.optJSONObject("main_post")
        val nestedId = number(item, "cid")?.takeIf { it > 0 }?.toString().orEmpty()
        val isReply = item.optInt("type") == 2 || mainPost != null || nestedId.isNotEmpty()
        if (scope.topicsOnly && isReply) return@mapNotNull null
        val target = if (nestedId.isNotEmpty()) nestedId else if (isReply) {
            number(item, "pid")?.takeIf { it > 0 }?.toString() ?: return@mapNotNull null
        } else ""
        val user = item.optJSONObject("user")
        val author = if (user == null) Person() else IdentityParser.person(JSONObject(user.toString())
            .put("id", text(user, "user_id", "id"))
            .put("name_show", text(user, "show_nickname", "name_show", "user_name")))
        val title = clean(text(mainPost, "title").ifBlank { text(item, "title") }).ifBlank { "无标题帖子" }
        ForumSearchMatch(ThreadItem(id = threadId, title = title, forum = scope.name,
            forumId = forumId.ifBlank { scope.id }, author = author, excerpt = clean(text(item, "content")),
            timestamp = number(item, "time") ?: 0, repliesKnown = false, likesKnown = false), target, nestedId.isNotEmpty())
    }.distinctBy { it.key }
    return ForumSearchPage(matches, CommunityParser.more(body, page, false))
}
