package dev.hydrogen.tieba.data

import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

internal data class PublicActivityRecord(val topic: Boolean, val thread: String, val post: String, val forum: String,
    val title: String, val body: String, val timestamp: Long, val source: String = "百度贴吧") {
    fun matches(query: String) = query.isBlank() || listOf(title, body, forum).any { it.contains(query, ignoreCase = true) }
}

internal data class PublicActivityResult(val records: List<PublicActivityRecord>, val coverage: List<String>)
internal data class PublicActivitySummary(val hours: Map<Int, Int>, val months: Map<String, Int>,
    val forums: Map<String, Int>, val words: Map<String, Int>)

internal fun summarizePublicActivity(records: List<PublicActivityRecord>): PublicActivitySummary {
    val zone = ZoneId.of("Asia/Shanghai")
    val times = records.mapNotNull { record -> record.timestamp.takeIf { it in 1..4102444799 }?.let { Instant.ofEpochSecond(it).atZone(zone) } }
    val terms = Regex("""[a-zA-Z0-9]{2,}|[\p{IsHan}]+""")
    val words = records.asSequence().flatMap { row ->
        terms.findAll(row.body.lowercase(Locale.ROOT)).flatMap { match ->
            if (match.value[0].code > 127) match.value.windowed(2).asSequence() else sequenceOf(match.value)
        }
    }.groupingBy { it }.eachCount().filterValues { it > 1 }.entries
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).take(15).associate { it.toPair() }
    return PublicActivitySummary(times.groupingBy { it.hour }.eachCount().toSortedMap(),
        times.groupingBy { java.time.YearMonth.from(it).toString() }.eachCount().toSortedMap(reverseOrder()),
        records.map { it.forum }.filter(String::isNotBlank).groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(15)
            .associate { it.toPair() }, words)
}

internal fun exportPublicActivity(records: List<PublicActivityRecord>, csv: Boolean): String {
    fun csvField(value: String): String {
        val start = value.trimStart().firstOrNull()
        val safe = if (start in listOf('=', '+', '-', '@') || value.firstOrNull() in listOf('\t', '\r', '\n')) "'$value" else value
        return "\"${safe.replace("\"", "\"\"")}\""
    }
    return if (csv) buildString {
        appendLine("type,thread_id,post_id,forum,title,text,timestamp,source")
        records.forEach { row -> appendLine(listOf(if (row.topic) "thread" else "reply", row.thread, row.post, row.forum, row.title,
            row.body, if (row.timestamp > 0) row.timestamp.toString() else "", row.source).joinToString(",", transform = ::csvField)) }
    } else JSONArray(records.map { row -> JSONObject().put("type", if (row.topic) "thread" else "reply").put("thread_id", row.thread)
        .put("post_id", row.post).put("forum", row.forum).put("title", row.title).put("text", row.body)
        .put("source", row.source).put("timestamp", row.timestamp.takeIf { it > 0 } ?: JSONObject.NULL) }).toString(2)
}

private const val PublicReplySource = "eztb"

/** The index receives only a public UID and a page number. No account data is attached. */
internal suspend fun TiebaApi.indexedPublicReplies(uid: String, page: Int): List<PublicActivityRecord> {
    require(uid.toLongOrNull()?.let { it > 0 } == true && page in 1..5)
    val request = okhttp3.Request.Builder().url("https://zwrcjbwbskoa.sealosbja.site/user/posts?method=id&id=$uid&page=$page")
        .header("Accept", "application/json").header("Referer", "https://www.eztb.org/")
        .header("Origin", "https://www.eztb.org").build()
    val rows = JSONArray(execute(request))
    return CommunityParser.objects(rows).mapNotNull { item ->
        val thread = item.optString("threadId").takeIf(::validCommunityUid) ?: return@mapNotNull null
        val post = item.optString("cid").takeIf(::validCommunityUid)
            ?: item.optString("postId").takeIf(::validCommunityUid) ?: return@mapNotNull null
        PublicActivityRecord(false, thread, post, item.optString("forumName"),
            item.optString("title"), item.optString("content"), item.optLong("createTime"), PublicReplySource)
    }
}
