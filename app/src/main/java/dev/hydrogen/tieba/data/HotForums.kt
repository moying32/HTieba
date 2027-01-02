package dev.hydrogen.tieba.data

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import org.jsoup.Jsoup

internal data class ForumRanking(val category: String, val forums: List<ForumItem>)

private const val ForumDirectory = "https://tieba.baidu.com/f/index/forumpark"

internal fun parseRankedForums(html: String): List<ForumItem> =
    Jsoup.parse(html, ForumDirectory).select("#ba_list a.ba_href").mapNotNull { link ->
        val address = link.absUrl("href").toHttpUrlOrNull() ?: return@mapNotNull null
        if (address.scheme != "https" || address.host != "tieba.baidu.com" || address.encodedPath != "/f") return@mapNotNull null
        val name = address.queryParameter("kw")?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        val avatar = link.selectFirst("img.ba_pic")?.absUrl("src").orEmpty().takeIf { it.startsWith("https://") }.orEmpty()
        ForumItem("", name, avatar, link.selectFirst(".ba_desc")?.text().orEmpty())
    }.distinctBy { it.name }.take(5)

internal suspend fun TiebaApi.hotForumRankings(): List<ForumRanking> = coroutineScope {
    val sections = listOf(Triple("游戏", "0", "1"), Triple("体育迷", "275", "0"), Triple("小说", "161", "0"))
    val results = sections.map { (category, id, type) ->
        async {
            try {
                val url = ForumDirectory.toHttpUrl().newBuilder()
                    .addQueryParameter("pcn", category).addQueryParameter("pci", id)
                    .addQueryParameter("ct", type).addQueryParameter("rn", "20").addQueryParameter("pn", "1").build()
                val request = Request.Builder().url(url)
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/131.0.0.0 Safari/537.36")
                    .build()
                val forums = parseRankedForums(execute(request))
                if (forums.isEmpty()) throw IOException("百度贴吧暂未返回${category}榜单")
                ForumRanking(category, forums)
            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                ForumRanking(category, emptyList())
            }
        }
    }.awaitAll()
    if (results.all { it.forums.isEmpty() }) throw IOException("百度贴吧热门吧榜单暂时无法读取")
    results
}
