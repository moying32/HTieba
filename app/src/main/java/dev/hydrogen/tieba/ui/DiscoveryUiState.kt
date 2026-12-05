package dev.hydrogen.tieba.ui

import dev.hydrogen.tieba.data.DiscoveryPage
import dev.hydrogen.tieba.data.ForumItem

/** A successful empty response belongs to this account just as much as a populated page. */
internal data class DiscoveryUiState(
    val page: DiscoveryPage? = null,
    val loading: Boolean = false,
    val error: String? = null,
) {
    val hasContent: Boolean get() = page?.let { it.followed.isNotEmpty() || it.recommended.isNotEmpty() } == true
    val showEmptySections: Boolean get() = page != null && !loading && error == null

    fun start(manual: Boolean): DiscoveryUiState? = when {
        loading || (!manual && (page != null || error != null)) -> null
        else -> copy(loading = true, error = null)
    }

    /** Apply only a server-confirmed write by this account; keep unrelated rows while refreshing. */
    fun afterFollow(id: String, name: String, followed: Boolean): DiscoveryUiState {
        val current = page ?: return DiscoveryUiState()
        fun matches(row: ForumItem) = row.id == id || (row.id.isBlank() && row.name == name)
        val rows = when {
            !followed -> current.followed.filterNot(::matches)
            current.followed.any(::matches) -> current.followed
            else -> listOf(current.recommended.firstOrNull(::matches) ?: ForumItem(id, name)) + current.followed
        }
        return DiscoveryUiState(current.copy(followed = rows))
    }

    fun success(result: DiscoveryPage) = DiscoveryUiState(page = result)
    fun failure(message: String) = copy(loading = false, error = message)
}

/** Ignore late reads after logout, confirmed expiry, failed verification or a newer refresh. */
internal class DiscoveryRequestGate {
    private var revision = 0L
    fun next(): Long = ++revision
    fun invalidate() { ++revision }
    fun accepts(request: Long) = request == revision
}
