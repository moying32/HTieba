package dev.hydrogen.tieba.ui

import java.net.URI
import java.net.URLDecoder

internal const val LinkInputLimit = 4096

internal sealed interface TiebaLink {
    data class Thread(val id: String) : TiebaLink
    data class Forum(val name: String) : TiebaLink
}

private val candidate = Regex("""(?:(?<![\w./:@?=&%-])https?://|^\s*tieba\.baidu\.com/)[^\s<>“”«»【】！，。；]+""", RegexOption.IGNORE_CASE)
private val threadPath = Regex("""/p/([0-9]{1,19})/?""")

internal fun parseTiebaLink(input: String): TiebaLink? = candidate.findAll(input.take(LinkInputLimit)).firstNotNullOfOrNull { match ->
    val value = match.value.trimStart().trimEnd(')', ']', '}', '.', ',', ';', '!', '）', '》')
    val uri = runCatching { URI(if (value.contains("://") && !value.startsWith("tieba.baidu.com/", true)) value else "https://$value") }.getOrNull()
        ?: return@firstNotNullOfOrNull null
    if (!uri.host.equals("tieba.baidu.com", ignoreCase = true) || uri.rawUserInfo != null || uri.port != -1 ||
        !uri.rawAuthority.equals("tieba.baidu.com", ignoreCase = true)) return@firstNotNullOfOrNull null
    val path = uri.rawPath ?: return@firstNotNullOfOrNull null
    val threadId = threadPath.matchEntire(path)?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it > 0 }
    if (threadId != null) return@firstNotNullOfOrNull TiebaLink.Thread(threadId.toString())
    if (path != "/f") return@firstNotNullOfOrNull null
    uri.rawQuery?.split('&')?.firstOrNull { it.startsWith("kw=") }?.substringAfter('=')?.let {
        URLDecoder.decode(it, "UTF-8").trim().takeIf { name -> name.isNotBlank() }?.let(TiebaLink::Forum)
    }
}
