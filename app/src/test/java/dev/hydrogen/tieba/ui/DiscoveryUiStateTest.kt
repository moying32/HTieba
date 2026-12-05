package dev.hydrogen.tieba.ui

import dev.hydrogen.tieba.data.DiscoveryPage
import dev.hydrogen.tieba.data.ForumItem
import org.junit.Assert.*
import org.junit.Test

class DiscoveryUiStateTest {
    private val empty = DiscoveryPage(emptyList(), emptyList())
    private val guest = DiscoveryPage(emptyList(), listOf(ForumItem("1", "摄影")))

    @Test fun invalidationRejectsLateCompletionsEvenBeforeNextAccountLoads() {
        val gate = DiscoveryRequestGate()
        val old = gate.next()
        gate.invalidate()
        assertFalse(gate.accepts(old))
        val current = gate.next()
        assertTrue(gate.accepts(current))
        assertFalse(gate.accepts(old))
        val afterFollow = gate.next()
        assertFalse(gate.accepts(current))
        assertTrue(gate.accepts(afterFollow))
    }

    @Test fun emptySuccessAndGuestRecommendationsAreNotReloadedOnEveryVisit() {
        for (page in listOf(empty, guest)) {
            val result = DiscoveryUiState().start(false)!!.success(page)
            assertNull(result.start(false))
            assertNotNull(result.start(true))
            assertTrue(result.showEmptySections)
        }
    }

    @Test fun failureIsNotAnEmptyResultAndRetryIsExplicit() {
        val loading = DiscoveryUiState().start(false)!!
        assertNull(loading.start(true))
        assertFalse(loading.showEmptySections)
        val failed = loading.failure("离线")
        assertFalse(failed.showEmptySections)
        assertFalse(failed.hasContent)
        assertNull(failed.start(false))
        val retry = failed.start(true)!!
        assertNull(retry.error)
        assertTrue(retry.loading)
    }

    @Test fun confirmedFollowUpdatesOnlyMyRowsEvenWhenTheRefreshFails() {
        val cached = DiscoveryUiState(page = guest)
        val followed = cached.afterFollow("1", "摄影", true)
        val offline = followed.start(true)!!.failure("离线")
        assertEquals(guest.recommended, offline.page!!.followed)
        assertSame(guest.recommended, offline.page.recommended)
        assertEquals(1, offline.afterFollow("1", "摄影", true).page!!.followed.size)
        val unfollowed = offline.afterFollow("1", "摄影", false)
        assertTrue(unfollowed.page!!.followed.isEmpty())
        assertSame(guest.recommended, unfollowed.page.recommended)
        assertNull(DiscoveryUiState().afterFollow("1", "摄影", true).page)
    }

    @Test fun refreshFailureKeepsCurrentRowsUntilSuccessfulReplacement() {
        val cached = DiscoveryUiState(page = guest)
        val loading = cached.start(true)!!
        assertSame(guest, loading.page)
        val failed = loading.failure("离线")
        assertSame(guest, failed.page)
        assertTrue(failed.hasContent)
        assertFalse(failed.showEmptySections)
        assertFalse(failed.start(true)!!.success(empty).hasContent)
    }
}
