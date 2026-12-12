package dev.hydrogen.tieba.ui

import dev.hydrogen.tieba.data.ReplySort
import org.json.JSONObject

/** Android task state contains navigation identifiers only. Draft bodies stay in account-local storage. */
internal data class TaskCheckpoint(
    val owner: String,
    val tab: HomeTab,
    val thread: String = "",
    val post: String = "",
    val page: Int = 1,
    val offset: Int = 0,
    val authorOnly: Boolean = false,
    val sort: ReplySort = ReplySort.Ascending,
    val publishing: Boolean = false,
) {
    fun encode(): String = JSONObject().put("v", 1).put("owner", owner).put("tab", tab.name)
        .put("thread", thread).put("post", post).put("page", page).put("offset", offset)
        .put("authorOnly", authorOnly).put("sort", sort.name).put("publishing", publishing).toString()

    fun matches(uid: String): Boolean = owner == uid.ifBlank { "guest" }

    companion object {
        private fun valid(value: String) = value.isEmpty() || value.toLongOrNull()?.let { it > 0 && it.toString() == value } == true
        fun decode(raw: String?): TaskCheckpoint? = runCatching {
            if (raw == null || raw.length > 1024) return null
            val json = JSONObject(raw)
            require(json.getInt("v") == 1)
            TaskCheckpoint(json.getString("owner"), HomeTab.valueOf(json.getString("tab")),
                json.getString("thread"), json.getString("post"), json.getInt("page"), json.getInt("offset"),
                json.getBoolean("authorOnly"), ReplySort.valueOf(json.getString("sort")), json.getBoolean("publishing"))
                .also {
                    require(it.owner.isNotBlank() && it.tab != HomeTab.Compose && valid(it.thread) && valid(it.post))
                    require(it.page in 1..100000 && it.offset in -100000..1000000)
                    require(it.thread.isNotEmpty() || it.post.isEmpty())
                    require(!it.publishing || it.thread.isEmpty())
                }
        }.getOrNull()
    }
}
