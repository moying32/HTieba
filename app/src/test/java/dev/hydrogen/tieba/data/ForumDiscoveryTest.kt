package dev.hydrogen.tieba.data

import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ForumDiscoveryTest {
    @Test fun ranksFollowedForumsByHistoryAndUsesRecencyForTies() {
        val forums = listOf(ForumItem("1", "A"), ForumItem("2", "B"), ForumItem("3", "C"))
        val history = listOf(ThreadItem("1", "帖子", "b"), ThreadItem("2", "帖子", "D"))
        assertEquals(listOf("B", "C", "A"), orderFollowedForums(forums, history, listOf("C", "A")).map { it.name })
    }

    @Test fun followedBatchChecksForumIdentityAndRotatesUnfinishedForums() = runBlocking {
        val queue = (1..5).map { FollowedForumCursor(ForumItem(it.toString(), "吧$it")) }
        val batch = readFollowedForumBatch(queue) { cursor ->
            if (cursor.forum.id == "2") throw IOException("暂时失败")
            val id = cursor.forum.id
            ForumPage(cursor.forum.name, 0, listOf(ThreadItem(id, "帖子", cursor.forum.name),
                ThreadItem("999", "无关帖子", "其他吧")), 1, id == "1", if (id == "3") "100" else id)
        }
        assertEquals(listOf("1", "4"), batch.threads.map { it.id })
        assertEquals(listOf("2", "3", "5", "1"), batch.remaining.map { it.forum.id })
        assertEquals(2, batch.failures)
        assertEquals(2, batch.remaining.last().page)
    }

    @Test fun readsOfficialPopularityCardsInTheirOriginalOrder() {
        val html = """
            <a class=ba_href href="/f?kw=Outside"></a>
            <div id=ba_list>
              <a class="ba_href clearfix" href="/f?kw=%E6%9C%89%E6%96%99"><p class=ba_desc>简介</p></a>
              <a class="ba_href clearfix" href="/f?kw=Next"></a>
              <a class=ba_href href="https://example.com/f?kw=Other"></a>
            </div>
        """.trimIndent()
        val forums = parseRankedForums(html)
        assertEquals(listOf("有料", "Next"), forums.map { it.name })
        assertEquals("简介", forums.first().description)
    }

    @Test fun preparesModerationRequestsWithoutALiveAccount() {
        val forum = ManagedForum("42", "测试", "吧主")
        val thread = ThreadItem("123", "示例", "测试", forumId = "42")
        val pin = moderationRequest(forum, thread, ForumPostAction.Pin)
        assertEquals("/c/c/bawu/committop", pin.path)
        assertEquals("set", pin.fields["ntn"])
        assertEquals("123", pin.fields["z"])
        assertEquals("", moderationRequest(forum, thread, ForumPostAction.Unpin).fields["ntn"])
        assertNull(moderationRequest(forum, thread, ForumPostAction.Unfeature).fields["ntn"])
        assertEquals("0", moderationRequest(forum, thread, ForumPostAction.Delete).fields["is_frs_mask"])
        assertTrue(runCatching { moderationRequest(forum, thread.copy(forumId = "43"), ForumPostAction.Delete) }.isFailure)
    }

    @Test fun distinguishesThreadsAndRepliesInTheRecycleBin() {
        val result = parseForumRecycle(JSONObject("""
            {"data":{"thread_list":[
              {"thread_info":{"tid":10,"title":"主题"},"post_info":{},"sub_post_info":{},"is_frs_mask":1},
              {"thread_info":{"tid":10,"title":"主题"},"post_info":{"pid":20,"abstract":"回复"},"sub_post_info":{}}
            ],"page":{"has_more":false}}}
        """.trimIndent()))
        assertEquals(listOf("10:0", "10:20"), result.posts.map { it.key })
        assertEquals(listOf("主题", "回复"), result.posts.map { it.title })
        assertTrue(result.posts.first().hidden)
        assertFalse(result.hasMore)
    }

    @Test fun parsesBlockListAndPaginationLocally() {
        val result = parseForumBlocks(JSONObject("""
            {"data":{"content":"<li><a attr-uid='123' attr-nn='某吧友' attr-blockday='3'></a></li>",
            "page":{"pn":1,"total_page":2,"have_next":1,"total_count":21}}}
        """.trimIndent()))
        assertEquals(listOf(ForumBlock("123", "某吧友", 3)), result.users)
        assertTrue(result.hasMore)
    }
}
