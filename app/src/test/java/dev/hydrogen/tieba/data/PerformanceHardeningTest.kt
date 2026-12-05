package dev.hydrogen.tieba.data

import java.io.IOException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class PerformanceHardeningTest {
    @Test fun pageMergeKeepsFirstOccurrenceAndReusesListWhenNoRowsAreAdded() {
        val first = ThreadItem("10", "本地状态", "测试", liked = true)
        val second = ThreadItem("20", "第二帖", "测试")
        val current = listOf(first)
        assertSame(current, current.appendUnique(emptyList(), ThreadItem::id))
        assertSame(current, current.appendUnique(listOf(first.copy(liked = false)), ThreadItem::id))
        assertEquals(listOf(first, second), current.appendUnique(listOf(first.copy(liked = false), second, second), ThreadItem::id))
        assertEquals(listOf(second, first), emptyList<ThreadItem>().appendUnique(listOf(second, first, second), ThreadItem::id))
    }

    @Test fun damagedStoredRowsWillNotDiscardOtherHistoryOrBookmarks() {
        val threads = ThreadStorage.decodeList("""[{"id":"1","title":"第一帖"},null,17,{"title":"缺 ID"},{"id":"2"},{"id":"1","title":"重复"},{"id":3},{"id":"4","title":"正常"}]""")
        assertEquals(listOf("1", "2", "3", "4"), threads.map(ThreadItem::id))
        assertEquals(listOf("第一帖", "", "", "正常"), threads.map(ThreadItem::title))
        assertTrue(ThreadStorage.decodeList("broken").isEmpty())
        val oversized = (1..1010).joinToString(prefix = "[", postfix = "]") { """{"id":"$it"}""" }
        assertEquals("1000", ThreadStorage.decodeList(oversized).last().id)
    }

    @Test fun responseLimitChecksDeclaredAndUnknownLengthsAndKeepsExactLimitBytes() {
        "你好".toResponseBody().use { assertEquals("你好", it.checkSize(6, "too big").string()) }
        "你好".toResponseBody().use {
            assertThrows(IOException::class.java) { it.checkSize(5, "too big") }
            assertEquals(6, it.source().buffer.size)
        }
        fun unknownLength(text: String) = object : ResponseBody() {
            private val bytes = Buffer().writeUtf8(text)
            override fun contentType() = "text/plain; charset=utf-8".toMediaType()
            override fun contentLength() = -1L
            override fun source() = bytes
        }
        unknownLength("你好").use { assertArrayEquals("你好".toByteArray(), it.checkSize(6, "too big").bytes()) }
        unknownLength("你好").use { assertThrows(IOException::class.java) { it.checkSize(5, "too big") } }
    }
}
