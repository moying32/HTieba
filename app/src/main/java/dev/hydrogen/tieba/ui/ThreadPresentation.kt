package dev.hydrogen.tieba.ui

import dev.hydrogen.tieba.data.ContentPart
import dev.hydrogen.tieba.data.IdentitySurface
import dev.hydrogen.tieba.data.Person
import dev.hydrogen.tieba.ui.theme.ThreadTokens

/** The same sequence drives LazyColumn and explicit position requests. */
internal object ThreadRows {
    const val RefreshError = "refresh-error"
    const val Heading = "heading"
    const val Poll = "poll"
    const val Sort = "reply-sort"
    const val Earlier = "earlier-replies"
    const val Loading = "loading"
    const val Empty = "empty"
    const val Footer = "footer"
    fun postKey(id: String) = "post:$id"

    fun keys(root: String?, replies: List<String>, hasTitle: Boolean, hasRefreshError: Boolean,
        loading: Boolean, canLoadEarlier: Boolean, hasPoll: Boolean = false): List<String> = buildList {
        if (hasRefreshError) add(RefreshError)
        if (root != null) add(postKey(root)) else if (hasTitle) add(Heading)
        if (hasPoll) add(Poll)
        if (root != null || replies.isNotEmpty()) add(Sort)
        if (canLoadEarlier) add(Earlier)
        when {
            root == null && replies.isEmpty() -> add(if (loading) Loading else Empty)
            else -> {
                replies.forEach { add(postKey(it)) }
                add(Footer)
            }
        }
    }

    fun position(keys: List<String>, target: String, jumpedPage: Boolean): Int? = when {
        target.isNotBlank() -> keys.indexOf(postKey(target)).takeIf { it >= 0 }
        jumpedPage -> keys.indexOf(Earlier).coerceAtLeast(0)
        else -> 0
    }
}

internal data class DetailIdentities(val visible: List<String>, val all: List<String>)

internal fun detailIdentities(person: Person, isOriginalAuthor: Boolean, showBadges: Boolean): DetailIdentities {
    val labels = buildList {
        if (isOriginalAuthor) add("楼主")
        add(person.role)
        add(person.levelName.ifBlank { person.level.takeIf { it > 0 }?.let { "等级 $it" }.orEmpty() })
        if (showBadges) person.badges.filter { IdentitySurface.Post in it.surfaces }.forEach {
            add(it.label.trim().takeUnless { label -> label.isBlank() || label == "贴吧徽章" } ?: it.name)
        }
    }.map(String::trim).filter(String::isNotBlank).distinct()
    return DetailIdentities(labels.take(ThreadTokens.MaxBadges), labels)
}

internal fun ContentPart.isPostThumbnail() = image.isNotBlank() && !isVideo && video.isBlank()
internal fun previewRatio(ratio: Float): Float = if (!ratio.isFinite() || ratio <= 0f) 1f
    else ratio.coerceIn(ThreadTokens.PortraitLimit, ThreadTokens.LandscapeLimit)
internal fun thumbnailLabel(part: ContentPart): String? = when {
    listOf(part.image, part.imageSource?.original.orEmpty()).any { it.substringBefore('?').substringBefore('#').endsWith(".gif", ignoreCase = true) } -> "GIF"
    part.ratio.isFinite() && part.ratio > 0f && part.ratio < ThreadTokens.PortraitLimit -> "长图"
    else -> null
}
