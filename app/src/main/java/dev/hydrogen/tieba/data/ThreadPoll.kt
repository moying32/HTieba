package dev.hydrogen.tieba.data

import dev.hydrogen.tieba.data.ChatProto.b
import dev.hydrogen.tieba.data.ChatProto.bytes
import dev.hydrogen.tieba.data.ChatProto.n
import dev.hydrogen.tieba.data.ChatProto.number
import dev.hydrogen.tieba.data.ChatProto.s
import dev.hydrogen.tieba.data.ChatProto.text
import java.io.IOException
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

internal fun parseThreadPoll(data: JSONObject?): PollInfo? {
    data ?: return null
    val options = CommunityParser.objects(data.optJSONArray("options"))
    val title = CommunityParser.text(data, "title")
    if (options.isEmpty() && title.isBlank()) return null
    val labels = options.map { CommunityParser.text(it, "text", "title", "option") }
    val choices = options.mapIndexedNotNull { index, option ->
        val id = CommunityParser.number(option, "id")?.takeIf { it in 1..Int.MAX_VALUE }?.toInt() ?: return@mapIndexedNotNull null
        PollChoice(id, labels[index].ifBlank { "选项 ${index + 1}" }, CommunityParser.number(option, "num")?.takeIf { it >= 0 })
    }.distinctBy { it.id }
    val ballot = if (choices.isNotEmpty() && choices.size == options.size) PollBallot(choices,
        data.optInt("is_multi") == 1, data.optInt("is_polled") == 1,
        data.optString("polled_value").split(',').mapNotNull { it.trim().toIntOrNull() }.toSet(),
        data.optLong("end_time"), CommunityParser.number(data, "status")?.toInt()) else null
    return PollInfo(title, labels,
        CommunityParser.number(data, "total_poll", "total_num"), ballot)
}

internal suspend fun TiebaApi.submitPoll(thread: ThreadItem, selection: Set<Int>, session: WriteSession) {
    val ballot = requireNotNull(thread.poll?.ballot)
    check(!ballot.voted && !ballot.closed(System.currentTimeMillis() / 1000)) { "此投票已结束或已经参与" }
    require(selection.isNotEmpty() && (ballot.multiple || selection.size == 1) && selection.all { id -> ballot.choices.any { it.id == id } })
    val forumId = thread.forumId.toLongOrNull()?.takeIf { it > 0 } ?: throw IOException("贴吧未返回投票所属的吧")
    val data = ChatProto.encode(n(1, thread.id.toLong()), s(2, selection.sorted().joinToString(",")), n(4, forumId))
    val parameters = sortedMapOf("BDUSS" to session.bduss, "_client_type" to "2", "_client_version" to "12.35.1.0",
        "timestamp" to System.currentTimeMillis().toString())
    session.cookies.split(';').firstOrNull { it.trim().startsWith("STOKEN=") }
        ?.substringAfter('=')?.takeIf { it.isNotBlank() }?.let { parameters["stoken"] = it }
    val body = MultipartBody.Builder().setType(MultipartBody.FORM).apply {
        parameters.forEach { (name, value) -> addFormDataPart(name, value) }
        addFormDataPart("sign", NativeProtocol.sign(parameters))
        addFormDataPart("data", "file", ChatProto.encode(b(1, data)).toRequestBody(null))
    }.build()
    session.requireCurrent()
    val request = Request.Builder().url("${NativeProtocol.APP_HOST}/c/c/post/addPollPost?cmd=309006&format=protobuf")
        .header("User-Agent", "bdtb for Android 12.35.1.0").header("Cookie", session.cookies)
        .header("client_user_token", session.owner).header("x_bd_data_type", "protobuf")
        .header("Accept", "application/octet-stream").post(body).build()
    val response = ChatProto.parse(executeBinary(request))
    for (field in listOf(1, 2)) {
        val status = ChatProto.parse(response.bytes(field))
        val code = status.number(1)
        if (code != 0L) throw TiebaRejectedException(code.toString(), status.text(2).ifBlank { "贴吧拒绝了投票请求" })
    }
}
