package dev.hydrogen.tieba.data

import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/** Device-local feed and comment filtering; never presented as a server blacklist. */
data class ContentFilters(
    val users: Map<String, String> = emptyMap(),
    val forums: Set<String> = emptySet(),
    val threads: Set<String> = emptySet(),
    val threadTitles: Map<String, String> = emptyMap(),
    val commentKeywords: List<CommentKeyword> = emptyList(),
) {
    private val normalizedForums = forums.mapTo(HashSet(forums.size)) { it.lowercase(Locale.ROOT) }

    fun hides(thread: ThreadItem): Boolean = thread.id in threads ||
        (thread.author.id.isNotBlank() && thread.author.id in users) ||
        (normalizedForums.isNotEmpty() && thread.forum.trim().lowercase(Locale.ROOT) in normalizedForums)

    fun hidesComment(post: PostItem, nested: Boolean = false): Boolean {
        if ((!nested && post.floor == 1) || commentKeywords.isEmpty()) return false
        val body = post.content.joinToString(separator = "") { it.text }
        if (body.isBlank()) return false
        return commentKeywords.any { rule ->
            rule.pattern?.matcher(body)?.find() ?: body.contains(rule.text, ignoreCase = true)
        }
    }

    fun commentKeywordError(input: String, regex: Boolean): String? {
        if (input.isBlank()) return "请输入评论屏蔽词"
        if (input.trim().length > CommentKeyword.MaxLength) return "每条规则最多 ${CommentKeyword.MaxLength} 个字符"
        val rule = CommentKeyword.parse(input, regex) ?: return "正则表达式无效或包含不支持的语法"
        if (rule in commentKeywords) return "这条规则已存在"
        if (commentKeywords.size >= CommentKeyword.MaxRules) return "最多保存 ${CommentKeyword.MaxRules} 条规则"
        return null
    }

    fun addCommentKeyword(input: String, regex: Boolean): ContentFilters {
        if (commentKeywords.size >= CommentKeyword.MaxRules) return this
        val rule = CommentKeyword.parse(input, regex) ?: return this
        return if (rule in commentKeywords) this else copy(commentKeywords = commentKeywords + rule)
    }

    fun hideThread(id: String, title: String): ContentFilters {
        val key = id.trim()
        if (key.isEmpty()) return this
        val cleanTitle = title.trim()
        if (key in threads) {
            return if (cleanTitle.isBlank() || threadTitles[key] == cleanTitle) this
            else copy(threadTitles = threadTitles + (key to cleanTitle))
        }
        val updated = (setOf(key) + threads).take(MaxHiddenThreads).toSet()
        val retainedTitles = threadTitles.filterKeys { it in updated }
        return copy(threads = updated, threadTitles = if (cleanTitle.isBlank()) retainedTitles
            else retainedTitles + (key to cleanTitle))
    }

    fun restoreThread(id: String): ContentFilters {
        val key = id.trim()
        return copy(threads = threads - key, threadTitles = threadTitles - key)
    }

    fun restoreAllThreads(): ContentFilters = copy(threads = emptySet(), threadTitles = emptyMap())

    fun encode(): String = JSONObject().put("users", JSONObject(users))
        .put("forums", JSONArray(forums.toList())).put("threads", JSONArray(threads.toList()))
        .put("threadTitles", JSONObject(threadTitles))
        .put("commentKeywords", JSONArray().apply {
            commentKeywords.forEach { put(JSONObject().put("text", it.text).put("regex", it.regex)) }
        }).toString()

    companion object {
        private const val MaxHiddenThreads = 1000

        fun decode(value: String): ContentFilters = runCatching {
            val raw = JSONObject(value)
            val people = raw.optJSONObject("users") ?: JSONObject()
            fun strings(key: String): Set<String> {
                val array = raw.optJSONArray(key) ?: return emptySet()
                return (0 until array.length()).mapNotNull { array.opt(it) as? String }
                    .map(String::trim).filter(String::isNotBlank).toSet()
            }
            val threads = strings("threads")
            val titles = raw.optJSONObject("threadTitles")
            val keywords = raw.optJSONArray("commentKeywords")
            ContentFilters(
                commentKeywords = (0 until (keywords?.length() ?: 0)).asSequence()
                    .mapNotNull { keywords?.optJSONObject(it) }
                    .mapNotNull { rule -> (rule.opt("text") as? String)?.let { CommentKeyword.parse(it, rule.opt("regex") == true) } }
                    .distinct().take(CommentKeyword.MaxRules).toList(),
                users = people.keys().asSequence().filter(String::isNotBlank)
                    .associateWith { people.optString(it).ifBlank { it } },
                forums = strings("forums"),
                threads = threads,
                threadTitles = threads.mapNotNull { id ->
                    (titles?.opt(id) as? String)?.trim()?.takeIf(String::isNotBlank)?.let { id to it }
                }.toMap(),
            )
        }.getOrDefault(ContentFilters())
    }
}
