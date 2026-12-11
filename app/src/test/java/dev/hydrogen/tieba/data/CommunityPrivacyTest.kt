package dev.hydrogen.tieba.data

import dev.hydrogen.tieba.data.ChatProto.bytes
import dev.hydrogen.tieba.data.ChatProto.number
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class CommunityPrivacyTest {
    @Test fun incompleteListCannotConfirmRemoval() {
        val response = JSONObject("""{"error_code":0,"user_perm_list":[{"uid":"4","perm_list":{"follow":1,"interact":"0","chat":"1"}},{"uid":"9","perm_list":{}}]}""")
        val result = CommunityPrivacyProtocol.blacklist(response)
        assertFalse(result.complete)
        assertFalse(result.confirms("4", BlacklistPermissions(true, false, true)))
        assertFalse(result.confirms("9", BlacklistPermissions(false, false, false)))
    }

    @Test fun conflictingDuplicateCannotConfirmWriteInEitherOrder() {
        val enabled = """{"uid":"4","perm_list":{"follow":1,"interact":0,"chat":1}}"""
        val different = """{"uid":"4","perm_list":{"follow":0,"interact":0,"chat":1}}"""
        val desired = BlacklistPermissions(true, false, true)
        fun parse(entries: String) = CommunityPrivacyProtocol.blacklist(
            JSONObject("""{"error_code":0,"user_perm_list":[$entries]}""")
        )
        assertTrue(parse("$enabled,$enabled").confirms("4", desired))
        assertFalse(parse("$enabled,$different").confirms("4", desired))
        assertFalse(parse("$different,$enabled").confirms("4", desired))
    }

    @Test fun missingArrayCannotBeConfusedWithConfirmedEmptyList() {
        assertThrows(IOException::class.java) { CommunityPrivacyProtocol.blacklist(JSONObject("""{"error_code":0}""")) }
        val empty = CommunityPrivacyProtocol.blacklist(JSONObject("""{"error_code":0,"user_perm_list":[]}"""))
        assertTrue(empty.confirms("9", BlacklistPermissions(false, false, false)))
    }

    @Test fun setPacketUsesExplicitAllowAndDisallowAndUid() {
        val request = CommunityPrivacyProtocol.setRequest("2147483648", "fixture", BlacklistPermissions(true, false, true))
        val data = ChatProto.parse(ChatProto.parse(request).bytes(1))
        assertEquals(2147483648L, data.number(2))
        val flags = ChatProto.parse(data.bytes(3))
        assertEquals(listOf(1L, 2L, 1L), (1..3).map { flags.number(it) })
        assertThrows(IOException::class.java) { CommunityPrivacyProtocol.checkSetResponse(byteArrayOf()) }
        val rejected = ChatProto.encode(ChatProto.b(1, ChatProto.encode(ChatProto.n(1, 7))))
        assertThrows(TiebaRejectedException::class.java) { CommunityPrivacyProtocol.checkSetResponse(rejected) }
    }

    @Test fun pendingRestoresCompleteDesiredStateAndRejectsBrokenRecords() {
        val change = PendingBlacklistChange("42", BlacklistPermissions(false, true, true))
        assertEquals(change, PendingBlacklistChange.decode(change.encode()))
        assertNull(PendingBlacklistChange.decode("""{"uid":"42","follow":false}"""))
        assertFalse(validCommunityUid("+42"))
    }
}
