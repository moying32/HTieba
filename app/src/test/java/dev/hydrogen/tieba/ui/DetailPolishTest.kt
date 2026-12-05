package dev.hydrogen.tieba.ui

import dev.hydrogen.tieba.data.*
import org.junit.Assert.*
import org.junit.Test

class DetailPolishTest {
    private val search = PanelState(1L, PanelKind.Search, loading = false, page = 2, hasMore = true, query = "摄影",
        results = SearchPage(forums = listOf(ForumItem("", "摄影")), page = 2), searchKind = SearchKind.Forum)

    @Test fun repeatedSubmitKeepsResultsAndIgnoresTheSecondActivation() {
        assertSame(search, search.forSearch("摄影", SearchKind.Forum))
        assertNull(search.beginPanelLoad(true).forSearch("摄影", SearchKind.Forum))
        val fresh = search.forSearch("摄影", SearchKind.User)!!
        assertEquals(0, fresh.page)
        assertTrue(fresh.results.forums.isEmpty())
        assertNull(search.forSearch(" ", SearchKind.Thread))
        assertNull(search.copy(kind = PanelKind.User).forSearch("摄影", SearchKind.Forum))
    }

    @Test fun newSearchDoesNotInheritEitherError() {
        val failed = search.copy(error = "刷新失败", searchAppendError = "下一页失败")
        val result = failed.forSearch("相机", SearchKind.Forum)!!
        assertNull(result.error); assertNull(result.searchAppendError)
        assertEquals("相机", result.query)
    }

    @Test fun refreshAndPageRetryOwnIndependentErrorsWithoutDroppingRows() {
        val cached = search.failedPanelLoad(true, "刷新失败")
        val append = cached.beginPanelLoad(false)
        assertEquals("刷新失败", append.error); assertNull(append.searchAppendError)
        val failed = append.failedPanelLoad(false, "下一页失败")
        assertEquals("刷新失败", failed.error); assertEquals("下一页失败", failed.searchAppendError)
        assertSame(search.results, failed.results)
        val retry = failed.beginPanelLoad(true)
        assertNull(retry.error); assertEquals("下一页失败", retry.searchAppendError)
        assertEquals(2, retry.page)
    }

    @Test fun unnamedIdsStayDistinctAndOverlappingPagesDoNotHideLaterRows() {
        val incoming = SearchPage(forums = listOf(ForumItem("", "摄影"), ForumItem("", "相机")), page = 3, hasMore = true)
        val result = search.results.withNext(incoming, false)
        assertEquals(listOf("摄影", "相机"), result.forums.map { it.name }); assertTrue(result.hasMore)
        val overlap = result.withNext(incoming, false)
        assertTrue(overlap.hasMore)
        val last = overlap.withNext(SearchPage(forums = listOf(ForumItem("42", "相机"), ForumItem("8", "旅行"))), false)
        assertEquals(listOf("摄影", "相机", "旅行"), last.forums.map { it.name })
        assertEquals("42", last.forums[1].id); assertFalse(last.hasMore)
        assertTrue(result.withNext(SearchPage(hasMore = true), true).hasMore)
        assertEquals(listOf("相机"), result.withNext(SearchPage(forums = listOf(ForumItem("42", "相机"))), true).forums.map { it.name })
    }

    @Test fun distinctKnownForumIdsSurviveEvenWithMatchingNames() {
        val known = listOf(ForumItem("1", "摄影"), ForumItem("2", "摄影"))
        val merged = SearchPage().withNext(SearchPage(forums = known), true)
        assertEquals(known, merged.forums)
    }

    @Test fun explicitSearchScopeWinsOverBareNumericThreadShortcut() {
        for (kind in SearchKind.entries) {
            assertEquals("123456", searchThreadTarget("https://tieba.baidu.com/p/123456?see_lz=1", kind))
            assertNull(searchThreadTarget("非链接 tieba.baidu.com/p/123456", kind))
            assertEquals(if (kind == SearchKind.Thread) "123456" else null, searchThreadTarget("123456", kind))
        }
    }

    @Test fun unmeasuredOrStaleListGeometryNeverAdvancesPagination() {
        assertFalse(shouldOfferNextPage(-1, 0)); assertFalse(shouldOfferNextPage(0, 0))
        assertFalse(shouldOfferNextPage(12, 8)); assertFalse(shouldOfferNextPage(5, 9))
        assertTrue(shouldOfferNextPage(6, 9)); assertTrue(shouldOfferNextPage(0, 1))
    }

    @Test fun publishReadinessExplainsExactlyTheNextMissingInput() {
        val blank = PublishingDraft("local")
        assertEquals("先选择要发布到的吧", blank.copy(forum = " 吧 ").missingPublishInput())
        val forum = blank.copy(forum = "摄影吧")
        assertEquals("还需要填写帖子标题", forum.copy(title = " ").missingPublishInput())
        val titled = forum.copy(title = "周末散步")
        assertEquals("写点正文，或加一张图片", titled.missingPublishInput())
        assertNull(titled.copy(text = "下过雨").missingPublishInput())
        assertNull(titled.copy(images = listOf(DraftImage("content://example/1"))).missingPublishInput())
    }
}
