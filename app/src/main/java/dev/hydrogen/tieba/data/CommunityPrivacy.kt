package dev.hydrogen.tieba.data

import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import dev.hydrogen.tieba.data.ChatProto.b
import dev.hydrogen.tieba.data.ChatProto.n
import dev.hydrogen.tieba.data.ChatProto.s
import dev.hydrogen.tieba.data.ChatProto.number
import dev.hydrogen.tieba.data.ChatProto.text

internal data class BlacklistPermissions(val follow: Boolean, val interact: Boolean, val chat: Boolean) {
    val active get() = follow || interact || chat
    fun label(): String = listOfNotNull("关注".takeIf { follow }, "互动".takeIf { interact },
        "私信".takeIf { chat }).joinToString("、")
}

internal data class CloudBlacklistEntry(val uid: String, val name: String, val permissions: BlacklistPermissions)
internal data class CloudBlacklistSnapshot(val entries: List<CloudBlacklistEntry>, val complete: Boolean) {
    fun confirms(uid: String, desired: BlacklistPermissions): Boolean {
        if (!complete) return false
        val entry = entries.firstOrNull { it.uid == uid }
        return if (desired.active) entry?.permissions == desired else entry == null
    }
}

internal fun validCommunityUid(value: String): Boolean =
    value.toLongOrNull()?.let { it > 0 && it.toString() == value } == true

internal object CommunityPrivacyProtocol {
    const val clientVersion = "22.13.1.1"

    fun blacklist(data: JSONObject): CloudBlacklistSnapshot {
        if (data.optString("error_code") != "0") throw IOException("百度未返回明确的黑名单读取结果")
        val items = data.optJSONArray("user_perm_list") ?: throw IOException("百度未返回可确认的黑名单列表")
        val entries = linkedMapOf<String, CloudBlacklistEntry>()
        var complete = true
        for (index in 0 until items.length()) {
            val item = items.optJSONObject(index)
            val uid = item?.optString("uid").orEmpty()
            val flags = item?.optJSONObject("perm_list")
            fun flag(key: String): Boolean? = when (flags?.optString(key)) { "0" -> false; "1" -> true; else -> null }
            val follow = flag("follow")
            val interact = flag("interact")
            val chat = flag("chat")
            if (!validCommunityUid(uid) || follow == null || interact == null || chat == null) {
                complete = false
                continue
            }
            val permissions = BlacklistPermissions(follow, interact, chat)
            val name = item?.optString("name_show").orEmpty().ifBlank { item?.optString("user_name").orEmpty() }
            val entry = CloudBlacklistEntry(uid, name.ifBlank { "吧友" }, permissions)
            if (entries.putIfAbsent(uid, entry)?.permissions?.let { it != permissions } == true) {
                complete = false
            }
        }
        return CloudBlacklistSnapshot(entries.values.toList(), complete)
    }

    fun setRequest(uid: String, bduss: String, permissions: BlacklistPermissions): ByteArray {
        require(validCommunityUid(uid) && bduss.isNotBlank())
        fun permission(key: Int, enabled: Boolean) = n(key, if (enabled) 1 else 2)
        val common = ChatProto.encode(n(1, 2), s(2, clientVersion), s(10, bduss))
        val flags = ChatProto.encode(permission(1, permissions.follow), permission(2, permissions.interact), permission(3, permissions.chat))
        return ChatProto.encode(b(1, ChatProto.encode(b(1, common), n(2, uid.toLong()), b(3, flags))))
    }

    fun checkSetResponse(bytes: ByteArray) {
        val envelope = ChatProto.parse(bytes)
        val error = envelope.singleOrNull { it.number == 1 && it.wire == 2 }
            ?: throw IOException("百度未返回明确的黑名单更新回执")
        val fields = ChatProto.parse(error.bytes)
        val code = fields.number(1)
        if (code != 0L) throw TiebaRejectedException(code.toString(), fields.text(2).ifBlank { "百度拒绝更新黑名单" })
    }
}

internal suspend fun TiebaApi.cloudBlacklist(session: WriteSession): CloudBlacklistSnapshot {
    val result = request("/c/u/user/userBlackPage", mapOf("_client_version" to CommunityPrivacyProtocol.clientVersion),
        authenticated = true, session = session)
    session.requireCurrent()
    return withContext(Dispatchers.Default) { CommunityPrivacyProtocol.blacklist(result) }
}

internal suspend fun TiebaApi.setCloudBlacklist(session: WriteSession, uid: String, permissions: BlacklistPermissions) {
    require(session.owner != uid)
    session.requireCurrent()
    val body = MultipartBody.Builder().setType(MultipartBody.FORM)
        .addFormDataPart("data", "file", CommunityPrivacyProtocol.setRequest(uid, session.bduss, permissions).toRequestBody(null)).build()
    val request = Request.Builder().url("${NativeProtocol.APP_HOST}/c/c/user/setUserBlack?cmd=309697")
        .header("User-Agent", "bdtb for Android ${CommunityPrivacyProtocol.clientVersion}")
        .header("Accept", "application/octet-stream").post(body).build()
    CommunityPrivacyProtocol.checkSetResponse(executeBinary(request))
}

internal data class PendingBlacklistChange(val uid: String, val permissions: BlacklistPermissions) {
    fun encode() = JSONObject().put("uid", uid).put("follow", permissions.follow)
        .put("interact", permissions.interact).put("chat", permissions.chat).toString()

    companion object {
        fun decode(value: String): PendingBlacklistChange? = runCatching {
            val json = JSONObject(value)
            val uid = json.getString("uid")
            require(validCommunityUid(uid))
            PendingBlacklistChange(uid, BlacklistPermissions(json.getBoolean("follow"), json.getBoolean("interact"), json.getBoolean("chat")))
        }.getOrNull()
    }
}
