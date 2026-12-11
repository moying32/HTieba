package dev.hydrogen.tieba.data

import dev.hydrogen.tieba.data.ChatProto.b
import dev.hydrogen.tieba.data.ChatProto.bytes
import dev.hydrogen.tieba.data.ChatProto.encode
import dev.hydrogen.tieba.data.ChatProto.n
import dev.hydrogen.tieba.data.ChatProto.number
import dev.hydrogen.tieba.data.ChatProto.s
import dev.hydrogen.tieba.data.ChatProto.text
import java.io.IOException
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ForumExtrasProtocolTest {
    @Test fun onlyOrdinarySectionsAreListedOnce() {
        val response = JSONObject("""{"frs_main_tab_list":[
            {"tab_id":7,"tab_type":15,"is_general_tab":1,"tab_name":" 新闻 "},
            {"tab_id":7,"tab_type":15,"is_general_tab":1,"tab_name":"重复"},
            {"tab_id":8,"tab_type":15,"is_general_tab":0,"tab_name":"不是普通分区"},
            {"tab_id":9,"tab_type":10,"is_general_tab":1,"tab_name":"外部"}
        ]}""")
        assertEquals(listOf(ForumSection(7, 15, "新闻")), ForumExtrasProtocol.sections(response))
    }

    @Test fun requestIdentifiesTheSectionAndPage() {
        val packet = ForumExtrasProtocol.sectionRequest("122", ForumSection(7, 15, "新闻"), 3)
        val request = ChatProto.parse(ChatProto.parse(packet).bytes(1))
        assertEquals(7L, request.number(2))
        assertEquals(122L, request.number(3))
        assertEquals(3L, request.number(4))
        assertEquals("新闻", request.text(11))
    }

    @Test fun excludedRowsDoNotHideTheNextSectionPage() {
        val ad = b(1, encode(n(1, 20), n(59, 1)))
        val hidden = b(1, encode(n(1, 21), s(193, "1")))
        val response = encode(b(2, encode(ad, hidden, n(2, 1))))
        val page = ForumExtrasProtocol.sectionPage(response, "122", "测试", 2)
        assertTrue(page.threads.isEmpty())
        assertTrue(page.hasMore)
    }

    @Test fun broadcastsDropOverlappingRowsAndAdvanceTheCursor() {
        val duplicate = b(1, encode(n(1, 98)))
        val current = b(1, encode(n(1, 100)))
        val newer = b(1, encode(n(1, 102)))
        val withThread = b(1, encode(n(1, 97), b(10, encode(n(1, 654)))))
        val response = encode(b(2, encode(current, duplicate, newer, duplicate, withThread)))
        val page = ForumExtrasProtocol.broadcasts(response, 100)
        assertEquals(listOf(98L, 97L), page.posts.map { it.id })
        assertEquals("654", page.posts.last().threadId)
        assertEquals(97L, page.nextBefore)
    }

    @Test fun missingPayloadAndServiceDenialAreDistinctFromAnEmptyPage() {
        assertThrows(IOException::class.java) { ForumExtrasProtocol.broadcasts(byteArrayOf(), 0) }
        val denied = encode(b(1, encode(n(1, 5), s(2, "登录后查看"))))
        assertThrows(TiebaRejectedException::class.java) { ForumExtrasProtocol.broadcasts(denied, 0) }
        assertNull(ForumExtrasProtocol.broadcasts(encode(b(2, byteArrayOf())), 0).nextBefore)
    }
}
