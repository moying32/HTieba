package dev.hydrogen.tieba.data

import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/** Device-local feed filtering; never presented as a server blacklist. */
data class ContentFilters(
    val users: Map<String, String> = emptyMap(),
    val forums: Set<String> = emptySet(),
    val threads: Set<String> = emptySet(),
    val threadTitles: Map<String, String> = emptyMap(),
) {
    private val normalizedForums = forums.mapTo(HashSet(forums.size)) { it.lowercase(Locale.ROOT) }

    fun hides(thread: ThreadItem): Boolean = thread.id in threads ||
        (thread.author.id.isNotBlank() && thread.author.id in users) ||
        (normalizedForums.isNotEmpty() && thread.forum.trim().lowercase(Locale.ROOT) in normalizedForums)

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
        .put("threadTitles", JSONObject(threadTitles)).toString()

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
            ContentFilters(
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
