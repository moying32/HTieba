package dev.hydrogen.tieba.data

/** The first successful poll establishes a baseline. Unread flags alone are not stable event IDs. */
internal data class NoticeCursor(val time: Long, val keys: Set<String>) {
    fun advance(items: List<Notice>, kind: NoticeKind = NoticeKind.Reply): NoticeDelta {
        fun Notice.identity(): String {
            val key = id.ifBlank { if (threadId.isBlank()) return "" else "$threadId:$postId:${person.id}" }
            return if (kind == NoticeKind.Like) "$key:${person.id}" else key
        }
        val usable = items.map { if (it.time >= 1_000_000_000_000L) it.copy(time = it.time / 1000) else it }
            .filter { it.time in 1..253402300799L && it.identity().isNotBlank() }.distinctBy { it.time to it.identity() }
        val latest = maxOf(time, usable.maxOfOrNull { it.time } ?: 0L)
        val recent = usable.filter { it.time == latest }.map { it.identity() }.toSet()
        val next = NoticeCursor(latest, if (time == latest) keys + recent else recent)
        return NoticeDelta(next, usable.filter { it.time > time || it.time == time && it.identity() !in keys })
    }
    companion object {
        fun poll(previous: NoticeCursor?, items: List<Notice>, baselineSeconds: Long,
                 kind: NoticeKind = NoticeKind.Reply): NoticeDelta {
            val result = (previous ?: NoticeCursor(0, emptySet())).advance(items, kind)
            if (previous != null) return result
            // An empty first page can later be backfilled with older events.
            val baseline = if (result.next.time == 0L) NoticeCursor(baselineSeconds, emptySet()) else result.next
            return NoticeDelta(baseline, emptyList())
        }
    }
}
internal data class NoticeDelta(val next: NoticeCursor, val fresh: List<Notice>)

internal fun noticeOwnerActive(expected: String, current: AccountState, enabledFor: String?): Boolean =
    expected.isNotBlank() && current.loggedIn && current.uid == expected && enabledFor == expected
