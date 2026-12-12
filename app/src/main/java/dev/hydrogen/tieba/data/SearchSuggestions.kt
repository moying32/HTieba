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

internal object SearchSuggestionProtocol {
    fun query(word: String, forum: Boolean): ByteArray {
        val common = ChatProto.encode(n(1, 2), s(2, "12.35.1.0"))
        return ChatProto.encode(b(1, ChatProto.encode(b(1, common), s(2, word), s(3, if (forum) "1" else "0"))))
    }

    fun parse(bytes: ByteArray): List<String> {
        val response = ChatProto.parse(bytes)
        val error = ChatProto.parse(response.bytes(1))
        if (error.number(1) != 0L) throw IOException(error.text(2).ifBlank { "搜索建议暂不可用" })
        if (response.none { it.number == 2 }) throw IOException("贴吧未返回搜索建议")
        return ChatProto.parse(response.bytes(2)).filter { it.number == 2 }
            .map { it.bytes?.toString(Charsets.UTF_8).orEmpty().trim() }
            .filter { it.isNotBlank() && it.length <= 120 }.distinct().take(8)
    }
}

internal suspend fun TiebaApi.searchSuggestions(word: String, forum: Boolean): List<String> {
    val requestBody = SearchSuggestionProtocol.query(word, forum).toRequestBody(null)
    val body = MultipartBody.Builder().setType(MultipartBody.FORM).addFormDataPart("data", "file", requestBody).build()
    val request = Request.Builder().url("${NativeProtocol.APP_HOST}/c/s/searchSug?cmd=309438&format=protobuf")
        .header("User-Agent", "bdtb for Android 12.35.1.0").header("Accept", "application/octet-stream").post(body).build()
    return SearchSuggestionProtocol.parse(executeBinary(request))
}

internal fun parsePublicUid(input: String, allowBare: Boolean = false): String? {
    val value = input.trim()
    val uid = if (allowBare && value.all { it in '0'..'9' }) value else {
        Regex("""(?i)(?:贴吧\s*ID|用户\s*ID|百度\s*UID|(?<![\w?&/])UID)\s*[:：=]\s*([0-9]{1,19})(?![0-9])""")
            .find(value)?.groupValues?.get(1) ?: Regex("""(?i)https://tieba\.baidu\.com/[^\s]*?[?&]uid=([0-9]{1,19})(?=[&#\s]|$)""")
            .find(value)?.groupValues?.get(1)
    }
    val shareUid = Regex("""#([0-9]{5,12})#""").find(value)?.groupValues?.get(1)
    return (uid ?: shareUid)?.toLongOrNull()?.takeIf { it > 0 }?.toString()
}
