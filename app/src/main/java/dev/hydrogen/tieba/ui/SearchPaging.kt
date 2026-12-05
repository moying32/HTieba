package dev.hydrogen.tieba.ui

import dev.hydrogen.tieba.data.ForumItem
import dev.hydrogen.tieba.data.SearchKind
import dev.hydrogen.tieba.data.SearchPage

internal fun ForumItem.searchKey() = if (id.isBlank()) "name:$name" else "id:$id"

private val threadLink = Regex("""(?:https?://)?tieba\.baidu\.com/p/([0-9]+)(?:[/?#].*)?""")
internal fun searchThreadTarget(query: String, scope: SearchKind): String? =
    threadLink.matchEntire(query)?.groupValues?.get(1) ?: query.takeIf {
        scope == SearchKind.Thread && it.length in 6..20 && it.all { c -> c in '0'..'9' }
    }

/** Keep first position, but upgrade a name-only match when a later page supplies its identity. */
private fun mergeForums(rows: List<ForumItem>): List<ForumItem> {
    val known = rows.filter { it.id.isNotBlank() }.associateBy { it.name }
    return rows.map { if (it.id.isBlank()) known[it.name] ?: it else it }.distinctBy { it.searchKey() }
}

internal fun SearchPage.withNext(next: SearchPage, refresh: Boolean): SearchPage {
    val base = if (refresh) SearchPage() else this
    val threads = (base.threads + next.threads).distinctBy { it.id }
    val forums = mergeForums(base.forums + next.forums)
    val users = (base.users + next.users).distinctBy { it.person.id }
    // Search paging is explicitly user-triggered: a duplicate page is not evidence of EOF.
    return next.copy(threads = threads, forums = forums, users = users)
}

/** A repeated submit is a refresh, not a new list. Ignore double activation while loading. */
internal fun PanelState.forSearch(query: String, scope: SearchKind): PanelState? = when {
    kind != PanelKind.Search || query.isBlank() -> null
    this.query == query && searchKind == scope -> takeUnless { loading }
    else -> copy(query = query, searchKind = scope, results = SearchPage(), page = 0, hasMore = false,
        loading = false, refreshing = false, error = null, searchAppendError = null, appendFailed = false)
}

internal fun PanelState.beginPanelLoad(refresh: Boolean): PanelState = copy(loading = true, refreshing = refresh,
    error = if (kind == PanelKind.Search && !refresh) error else null,
    searchAppendError = if (refresh) searchAppendError else null, appendFailed = false)

internal fun PanelState.failedPanelLoad(refresh: Boolean, message: String): PanelState =
    if (kind == PanelKind.Search && !refresh) copy(loading = false, refreshing = false, searchAppendError = message)
    else copy(loading = false, refreshing = false, error = message, appendFailed = !refresh)
