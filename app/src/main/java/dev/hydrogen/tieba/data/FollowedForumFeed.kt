package dev.hydrogen.tieba.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

internal data class FollowedForumCursor(val forum: ForumItem, val page: Int = 1)

internal fun orderFollowedForums(
    forums: List<ForumItem>, history: List<ThreadItem>, recentForums: List<String>,
): List<ForumItem> {
    val visits = history.groupingBy { it.forum.trim().lowercase() }.eachCount()
    val recency = recentForums.mapIndexed { index, name -> name.trim().lowercase() to index }.toMap()
    return forums.distinctBy { it.name.trim().lowercase() }.sortedWith(
        compareByDescending<ForumItem> { visits[it.name.trim().lowercase()] ?: 0 }
            .thenBy { recency[it.name.trim().lowercase()] ?: Int.MAX_VALUE },
    )
}

internal data class FollowedForumBatch(
    val threads: List<ThreadItem>, val remaining: List<FollowedForumCursor>,
    val failures: Int, val firstError: Exception?,
)

internal suspend fun readFollowedForumBatch(
    queue: List<FollowedForumCursor>,
    readPage: suspend (FollowedForumCursor) -> ForumPage,
): FollowedForumBatch = coroutineScope {
    val batch = queue.take(4)
    val reads = batch.map { cursor ->
        async {
            try {
                val page = readPage(cursor)
                val sameForum = if (cursor.forum.id.isNotBlank() && page.forumId.isNotBlank())
                    cursor.forum.id == page.forumId else cursor.forum.name.equals(page.name, ignoreCase = true)
                check(sameForum) { "返回的帖子与关注吧不一致" }
                Result.success(page)
            } catch (e: CancellationException) {
                throw e
            } catch (e: LoginExpiredException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }.awaitAll()
    val threads = ArrayList<ThreadItem>()
    val next = ArrayList<FollowedForumCursor>()
    val failed = ArrayList<FollowedForumCursor>()
    var firstError: Exception? = null
    for ((cursor, result) in batch.zip(reads)) {
        val page = result.getOrNull()
        if (page == null) {
            failed += cursor
            if (firstError == null) firstError = result.exceptionOrNull() as? Exception
        } else {
            threads += page.threads.filter { it.forum.equals(page.name, ignoreCase = true) }
            if (page.hasMore && page.threads.isNotEmpty()) next += cursor.copy(page = cursor.page + 1)
        }
    }
    FollowedForumBatch(threads, failed + queue.drop(batch.size) + next, failed.size, firstError)
}
