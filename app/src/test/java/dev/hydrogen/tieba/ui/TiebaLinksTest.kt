package dev.hydrogen.tieba.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TiebaLinksTest {
    @Test fun handlesBrowserSharesAndBarePostLinks() {
        val thread = TiebaLink.Thread("11187491253")
        assertEquals(thread, parseTiebaLink("【贴吧】分享的帖子\nhttps://tieba.baidu.com/p/11187491253?share=1。"))
        assertEquals(thread, parseTiebaLink("tieba.baidu.com/p/11187491253"))
        assertEquals(thread, parseTiebaLink("http://TIEBA.BAIDU.COM/p/11187491253/#abc"))
        assertEquals(TiebaLink.Forum("氢贴吧"), parseTiebaLink("https://tieba.baidu.com/f?kw=%E6%B0%A2%E8%B4%B4%E5%90%A7"))
    }

    @Test fun rejectsUntrustedHostsAndMalformedPaths() {
        listOf(
            "https://not-tieba.baidu.com/p/11187491253",
            "https://tieba.baidu.com.attacker.example/p/11187491253",
            "https://attacker.example/?next=https://tieba.baidu.com/p/11187491253",
            "https://attacker.example@tieba.baidu.com/p/11187491253",
            "https://tieba.baidu.com/p/11187491253spam",
            "https://tieba.baidu.com/p/0",
            "https://tieba.baidu.com/f?kw=%invalid"
        ).forEach { assertNull(it, parseTiebaLink(it)) }
    }
}
