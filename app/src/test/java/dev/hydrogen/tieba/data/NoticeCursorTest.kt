package dev.hydrogen.tieba.data

import org.junit.Assert.*
import org.junit.Test

class NoticeCursorTest {
    private fun sample(id: String, time: Long) = Notice(id, "123", "456", Person("123"), "", "", time = time)

    @Test fun firstPollDoesNotNotifyAboutOldMessages() {
        val first = NoticeCursor.poll(null, listOf(sample("1", 10)), 20)
        assertTrue(first.fresh.isEmpty())
        assertEquals(10L, first.next.time)
        val again = NoticeCursor.poll(first.next, listOf(sample("1", 10), sample("0", 9)), 30)
        assertTrue(again.fresh.isEmpty())
    }

    @Test fun sameSecondArrivalsAreDeduplicatedWithoutMovingBackwards() {
        val cursor = NoticeCursor(10, setOf("1"))
        val result = cursor.advance(listOf(sample("1", 10), sample("2", 10), sample("2", 10), sample("older", 5)))
        assertEquals(listOf("2"), result.fresh.map { it.id })
        assertEquals(setOf("1", "2"), result.next.keys)
        assertEquals(result.next, result.next.advance(emptyList()).next)
        assertEquals(result.next, result.next.advance(listOf(sample("old", 1))).next)
    }

    @Test fun emptyBaselineAndNewerPoll() {
        val first = NoticeCursor.poll(null, emptyList(), 10)
        val changed = first.next.advance(listOf(sample("2", 9), sample("3", 12)))
        assertEquals(listOf("3"), changed.fresh.map { it.id })
        assertEquals(12L, changed.next.time)
        assertTrue(changed.next.advance(listOf(sample("3", 12))).fresh.isEmpty())
    }

    @Test fun likesWithSamePostAndSecondFromDifferentPeople() {
        val first = sample("456", 10)
        val next = first.copy(person = Person("567"))
        val baseline = NoticeCursor.poll(null, listOf(first), 20, NoticeKind.Like)
        val delta = baseline.next.advance(listOf(first, next, next), NoticeKind.Like)
        assertEquals(listOf(next), delta.fresh)
        assertTrue(delta.next.advance(listOf(next, first), NoticeKind.Like).fresh.isEmpty())
    }

    @Test fun normalizeMillisecondsAndIgnoreCorruptRows() {
        val first = NoticeCursor.poll(null, listOf(sample("1", 1700000000000)), 1700000001)
        assertEquals(1700000000L, first.next.time)
        val result = first.next.advance(listOf(sample("1", 1700000000), sample("2", Long.MAX_VALUE),
            sample("", 1700000002).copy(threadId = ""), sample("3", 1700000003)))
        assertEquals(listOf("3"), result.fresh.map { it.id })
        assertEquals(1700000003L, result.next.time)
    }

    @Test fun logoutAccountSwitchOrDisabledCancelsDelivery() {
        val account = AccountState(loggedIn = true, uid = "42")
        assertTrue(noticeOwnerActive("42", account, "42"))
        assertFalse(noticeOwnerActive("42", account, null))
        assertFalse(noticeOwnerActive("42", account.copy(uid = "43"), "42"))
        assertFalse(noticeOwnerActive("42", account.copy(loggedIn = false), "42"))
    }
}
