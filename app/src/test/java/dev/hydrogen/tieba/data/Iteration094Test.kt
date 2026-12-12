package dev.hydrogen.tieba.data

import dev.hydrogen.tieba.data.ChatProto.b
import dev.hydrogen.tieba.data.ChatProto.s
import dev.hydrogen.tieba.ui.HomeTab
import dev.hydrogen.tieba.ui.NavigationPhysics
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class Iteration094Test {
    @Test fun ordinaryThreadsWithEmptyPollFieldsStayOrdinary() {
        assertNull(parseThreadPoll(JSONObject("""{"title":"","options_count":0,"is_polled":0}""")))
    }

    @Test fun liveSingleChoicePollPreservesOptionIdsAndVotes() {
        val poll = parseThreadPoll(JSONObject("""{"title":"投票","end_time":-1,"total_poll":4,
            "options":[{"id":1,"text":"甲","num":3},{"id":7,"text":"乙","num":1}]}"""))!!
        assertEquals(4L, poll.total)
        assertEquals(listOf(1, 7), poll.ballot!!.choices.map { it.id })
        assertFalse(poll.ballot.closed(999))
        assertTrue(poll.ballot.copy(endSeconds = 998).closed(999))
    }

    @Test fun suggestionsReadOnlyActualRepeatedStringsAndRemoveDuplicates() {
        val data = ChatProto.encode(s(2, "摄影"), s(2, "摄影"), s(2, "摄影棚"), s(4, "card"))
        assertEquals(listOf("摄影", "摄影棚"), SearchSuggestionProtocol.parse(ChatProto.encode(b(2, data))))
    }

    @Test fun sharedUserTextRecognizesUidWithoutOpeningBareThreadNumbers() {
        assertEquals("2670917106", parsePublicUid("分享用户 #2670917106#"))
        assertEquals("2670917106", parsePublicUid("贴吧 ID：2670917106"))
        assertEquals("2670917106", parsePublicUid("2670917106", allowBare = true))
        assertNull(parsePublicUid("11211020395"))
        assertNull(parsePublicUid("https://example.com/?uid=2670917106"))
    }

    @Test fun customizedDragNeverSelectsCompose() {
        val order = listOf(HomeTab.Messages, HomeTab.Compose, HomeTab.Browse)
        assertEquals(HomeTab.Browse, NavigationPhysics.configuredDestination(1.7f, 0f, order, HomeTab.Messages))
        assertEquals(HomeTab.Messages, NavigationPhysics.configuredDestination(1f, 0f, order, HomeTab.Messages))
    }

    @Test fun readonlyChecksUnusualMutationRoutesAndKeepsLoginAndReadRoutes() {
        assertTrue(AccountWritePolicy.isMutation("/c/c/post/addPollPost"))
        assertTrue(AccountWritePolicy.isMutation("/mo/q/chat/operateSpeech"))
        assertTrue(AccountWritePolicy.isMutation("/mo/q/cooluploadpic"))
        assertFalse(AccountWritePolicy.isMutation("/c/s/login"))
        assertFalse(AccountWritePolicy.isMutation("/c/f/pb/page"))
        assertFalse(AccountWritePolicy.isMutation("/c/s/searchSug"))
    }

    @Test fun publicExportEscapesQuoteAndFormulaAndLeavesUnknownTimesEmpty() {
        val row = PublicActivityRecord(false, "1", "2", "某吧", "标题\"", "=1+2", 0)
        val csv = exportPublicActivity(listOf(row), csv = true)
        assertTrue(csv.contains("\"标题\"\"\""))
        assertTrue(csv.contains("\"'=1+2\""))
        assertTrue(csv.trimEnd().endsWith(",\"\",\"百度贴吧\""))
        assertTrue(summarizePublicActivity(listOf(row)).hours.isEmpty())
    }
}
