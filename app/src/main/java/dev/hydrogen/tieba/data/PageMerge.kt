package dev.hydrogen.tieba.data

/** Keep existing entries and the server's order. A duplicate-only page reuses the old list. */
internal fun <T> List<T>.appendUnique(page: List<T>, key: (T) -> String): List<T> {
    if (page.isEmpty()) return this
    val seen = HashSet<String>(size + page.size)
    for (item in this) seen.add(key(item))
    val additions = page.filter { seen.add(key(it)) }
    return if (additions.isEmpty()) this else this + additions
}
