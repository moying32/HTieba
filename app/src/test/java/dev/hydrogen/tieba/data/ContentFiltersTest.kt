package dev.hydrogen.tieba.data

import org.junit.Assert.*
import org.junit.Test

class ContentFiltersTest {
    private val thread = ThreadItem("10", "标题", "DeepSeek", author = Person("20", "同名用户"))

    @Test fun filteringUsesStableAuthorIdentifiersAndExactForums() {
        val rules = ContentFilters(users = mapOf("20" to "旧昵称"), forums = setOf("minecraft"), threads = setOf("30"))
        assertTrue(rules.hides(thread))
        assertFalse(rules.hides(thread.copy(author = Person("21", "旧昵称"))))
        assertFalse(rules.hides(thread.copy(author = Person("", "旧昵称"))))
        assertTrue(rules.hides(thread.copy(author = Person(), forum = " Minecraft ")))
        assertFalse(rules.hides(thread.copy(author = Person(), forum = "Minecraft交流")))
        assertTrue(rules.hides(thread.copy(id = "30", author = Person())))
    }

    @Test fun preferencesRoundTripChineseNamesAndSpecialCharacters() {
        val rules = ContentFilters(mapOf("20" to "吧友\"甲\n乙"), setOf("中文吧名", "DeepSeek"), setOf("10", "30"))
        assertEquals(rules, ContentFilters.decode(rules.encode()))
        assertEquals(ContentFilters(), ContentFilters.decode("{}"))
        assertEquals(ContentFilters(), ContentFilters.decode("not-json"))
        assertTrue(ContentFilters.decode("""{"forums":[null,"",3],"threads":[{},null]}""").forums.isEmpty())
    }

    @Test fun removingRulesRestoresItemsWithoutChangingOriginalFeedOrOrder() {
        val original = listOf(thread, thread.copy(id = "11", author = Person("21")))
        val rules = ContentFilters(threads = setOf("10"))
        assertEquals(listOf("11"), original.filterNot(rules::hides).map { it.id })
        assertEquals(listOf("10", "11"), original.filterNot(rules.restoreThread("10")::hides).map { it.id })
    }

    @Test fun legacyIdsStillFilterAndCanBeIndividuallyRestored() {
        val rules = ContentFilters.decode("""{"threads":["10","11"],"users":{"20":"用户"},"forums":["其他吧"]}""")
        assertEquals(listOf("10", "11"), rules.threads.toList())
        assertTrue(rules.threadTitles.isEmpty())
        val restored = rules.restoreThread("10")
        assertFalse(restored.hides(thread.copy(author = Person())))
        assertTrue(restored.hides(thread)) // Its author is independently blocked.
        assertEquals(setOf("11"), restored.threads)
        assertEquals(rules.users, restored.users)
        assertEquals(rules.forums, restored.forums)
    }

    @Test fun hidingByIdWorksWithoutSummaryAndDuplicateKeepsTitleAndOrder() {
        val empty = ContentFilters()
        assertSame(empty, empty.hideThread(" ", "忽略"))
        val rules = empty.hideThread(" 10 ", " ").hideThread("11", "另一帖")
        assertTrue(rules.hides(thread))
        assertNull(rules.threadTitles["10"])
        val withTitle = rules.hideThread("10", " 标题\"甲\" ")
        assertEquals(listOf("11", "10"), withTitle.threads.toList())
        assertEquals("标题\"甲\"", withTitle.threadTitles["10"])
        assertSame(withTitle, withTitle.hideThread("10", ""))
        val roundTrip = ContentFilters.decode(withTitle.encode())
        assertEquals(withTitle, roundTrip)
        assertEquals(withTitle.threads.toList(), roundTrip.threads.toList())
        assertEquals(mapOf("11" to "另一帖"), withTitle.restoreThread("10").threadTitles)
    }

    @Test fun clearingOrEvictingHiddenPostsClearsOnlyTheirMetadata() {
        val existing = (1..1000).map(Int::toString)
        val rules = ContentFilters(users = mapOf("20" to "作者"), forums = setOf("某吧"),
            threads = existing.toSet(), threadTitles = mapOf("999" to "保留", "1000" to "最旧"))
        val added = rules.hideThread("1001", "新增")
        assertEquals(1000, added.threads.size)
        assertEquals("1001", added.threads.first())
        assertFalse("1000" in added.threads)
        assertEquals(mapOf("999" to "保留", "1001" to "新增"), added.threadTitles)
        assertEquals(ContentFilters(users = rules.users, forums = rules.forums), added.restoreAllThreads())
    }

    @Test fun invalidOrOrphanedTitlesDoNotDisableExistingIds() {
        val rules = ContentFilters.decode("""{"threads":["10","11","12"],"threadTitles":{"10":{},"11":" ","12":" 有效 ","13":"孤立"}}""")
        assertEquals(setOf("10", "11", "12"), rules.threads)
        assertEquals(mapOf("12" to "有效"), rules.threadTitles)
        assertTrue(rules.hides(thread))
        assertEquals(setOf("10"), ContentFilters.decode("""{"threads":["10"],"threadTitles":[]}""").threads)
    }

    @Test fun commentRulesMatchTextAcrossPartsWithoutHidingTheOriginalPost() {
        val rules = ContentFilters().addCommentKeyword("发广告", false).addCommentKeyword("offer[0-9]+", true)
        val post = PostItem("51", 2, Person(), listOf(ContentPart(text = "发"), ContentPart(text = "广告")), 0, 0, 0)
        assertTrue(rules.hidesComment(post))
        assertFalse(rules.hidesComment(post.copy(floor = 1)))
        assertTrue(rules.hidesComment(post.copy(floor = 1), nested = true))
        assertTrue(rules.hidesComment(post.copy(content = listOf(ContentPart(text = "OFFER42")))))
        assertFalse(rules.hidesComment(post.copy(content = listOf(ContentPart(link = "https://example.org/offer42")))))
        assertFalse(rules.hides(thread.copy(title = "发广告")))
    }

    @Test fun invalidOrDuplicateRulesAreRejectedWithoutLosingExistingFilters() {
        val rules = ContentFilters(threads = setOf("10")).addCommentKeyword("  正常规则  ", false)
        assertNotNull(rules.commentKeywordError("(?=a)", true))
        assertNotNull(rules.commentKeywordError("正常规则", false))
        assertNotNull(rules.commentKeywordError("a".repeat(CommentKeyword.MaxLength + 1), false))
        val restored = ContentFilters.decode(rules.encode())
        assertEquals(rules, restored)
        val mixed = ContentFilters.decode("""{"threads":["10"],"commentKeywords":[null,{"text":"[","regex":true},{"text":"保留"}]}""")
        assertEquals(setOf("10"), mixed.threads)
        assertEquals(listOf("保留"), mixed.commentKeywords.map { it.text })
    }
}
