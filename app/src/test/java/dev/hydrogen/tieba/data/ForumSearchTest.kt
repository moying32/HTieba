package dev.hydrogen.tieba.data

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ForumSearchTest {
    private val scope = ForumSearchScope("示例", "20")
    private val response = JSONObject("""
        {"no":0,"data":{"has_more":1,"post_list":[
          {"tid":100,"pid":1001,"forum_id":20,"forum_name":"示例","title":"<em>示例</em>帖子","content":"正文"},
          {"tid":100,"pid":1002,"forum_id":20,"forum_name":"示例","main_post":{"title":"示例帖子"},"content":"回帖"},
          {"tid":100,"pid":1002,"cid":1003,"forum_id":20,"main_post":{"title":"示例帖子"},"content":"楼中楼"},
          {"tid":100,"pid":1002,"cid":1003,"forum_id":20,"main_post":{"title":"示例帖子"},"content":"重复楼中楼"},
          {"tid":101,"forum_id":21,"forum_name":"示例","title":"其他吧"},
          {"tid":102,"forum_name":"示例","title":"只有吧名"},
          {"tid":103,"title":"未知归属"},
          {"tid":0,"forum_id":20,"title":"无效帖子"}
        ]}}
    """.trimIndent())

    @Test fun keepsDistinctMatchesAndRejectsOtherForums() {
        val result = parseForumSearch(response, scope, 1)
        assertEquals(listOf("100:", "100:1002", "100:1003", "102:"), result.matches.map { it.key })
        assertEquals("示例帖子", result.matches.first().thread.title)
        assertTrue(result.matches[2].nested)
        assertTrue(result.hasMore)
    }

    @Test fun topicsOnlyKeepsTopicsEvenWhenServerReturnsReplies() {
        val result = parseForumSearch(response, scope.copy(topicsOnly = true), 1)
        assertEquals(listOf("100", "102"), result.matches.map { it.thread.id })
    }

    @Test fun emptyPageKeepsServerPaginationAndMalformedResponseFails() {
        val result = parseForumSearch(JSONObject("""{"data":{"post_list":[],"has_more":1}}"""), scope, 2)
        assertTrue(result.matches.isEmpty())
        assertTrue(result.hasMore)
        assertTrue(runCatching { parseForumSearch(JSONObject(), scope, 2) }.isFailure)
    }
}

class GlassDefaultTest {
    @Test fun newInstallUsesInkGlass() {
        assertEquals(VisualStyle.Liquid, VisualStyle.fromStored(null))
        assertEquals(GlassPalette.Ink, GlassPalette.fromStored(null, null))
        assertEquals("006E97", GlassPalette.fromStored(null, null).accent)
    }

    @Test fun explicitAndLegacyChoicesSurvive() {
        assertEquals(VisualStyle.Pixel, VisualStyle.fromStored("Pixel"))
        assertEquals(GlassPalette.Mist, GlassPalette.fromStored("Mist", null))
        assertEquals(GlassPalette.Mist, GlassPalette.fromStored(null, "Frost"))
        assertEquals(GlassPalette.Pine, GlassPalette.fromStored(null, "Classic"))
        assertEquals(GlassPalette.Ink, GlassPalette.fromStored(null, "Margin"))
    }
}
