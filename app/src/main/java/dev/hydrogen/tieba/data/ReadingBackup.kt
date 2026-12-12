package dev.hydrogen.tieba.data

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener

internal const val BookmarkLimit = 1000
internal const val ReadingHistoryLimit = 100

internal data class ReadingBackup(val bookmarks: List<ThreadItem>, val history: List<ThreadItem>? = null)

internal data class ReadingBackupMerge(
    val bookmarks: List<ThreadItem>,
    val history: List<ThreadItem>,
    val addedBookmarks: Int,
    val addedHistory: Int,
    val duplicates: Int,
    val overflow: Int,
)

internal fun ReadingBackup.mergeWith(bookmarks: List<ThreadItem>, history: List<ThreadItem>): ReadingBackupMerge {
    val newBookmarks = additions(bookmarks, this.bookmarks)
    val importedHistory = this.history.orEmpty()
    val newHistory = additions(history, importedHistory)
    val acceptedBookmarks = newBookmarks.take((BookmarkLimit - bookmarks.size).coerceAtLeast(0))
    val acceptedHistory = newHistory.take((ReadingHistoryLimit - history.size).coerceAtLeast(0))
    return ReadingBackupMerge(bookmarks + acceptedBookmarks, history + acceptedHistory,
        acceptedBookmarks.size, acceptedHistory.size,
        this.bookmarks.size + importedHistory.size - newBookmarks.size - newHistory.size,
        newBookmarks.size + newHistory.size - acceptedBookmarks.size - acceptedHistory.size)
}

private fun additions(current: List<ThreadItem>, incoming: List<ThreadItem>): List<ThreadItem> {
    val ids = current.mapTo(mutableSetOf(), ThreadItem::id)
    return incoming.filter { ids.add(it.id) }
}

/** Only portable reading entries are serialized. The wire format never sees preference keys or media URLs. */
internal class ReadingBackupFormatException(message: String) : IOException(message)

internal object ReadingBackupCodec {
    private const val Format = "dev.hydrogen.tieba.reading-backup"
    private const val Version = 1
    private const val MaxBytes = 4 * 1024 * 1024
    private const val MaxTitle = 512
    private const val MaxForum = 128

    fun encode(backup: ReadingBackup): ByteArray = JSONObject()
        .put("format", Format)
        .put("version", Version)
        .put("bookmarks", encodeRows(backup.bookmarks, BookmarkLimit))
        .apply { backup.history?.let { put("history", encodeRows(it, ReadingHistoryLimit)) } }
        .toString().toByteArray(Charsets.UTF_8)

    fun read(input: InputStream): ReadingBackup {
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count == -1) break
            if (bytes.size() + count > MaxBytes) throw ReadingBackupFormatException("备份文件超过 4 MB")
            bytes.write(buffer, 0, count)
        }
        val text = try {
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes.toByteArray())).toString().removePrefix("\uFEFF")
        } catch (_: java.nio.charset.CharacterCodingException) {
            throw invalidBackup()
        }
        checkDepth(text)
        return try {
            val tokens = JSONTokener(text)
            val file = tokens.nextValue() as? JSONObject ?: throw invalidBackup()
            if (tokens.nextClean() != '\u0000' || file.opt("format") != Format) throw invalidBackup()
            val version = file.opt("version")
            if (version !is Int) throw invalidBackup()
            if (version != Version) throw ReadingBackupFormatException("此备份格式的版本暂不支持")
            if (!file.hasOnly("format", "version", "bookmarks", "history")) throw invalidBackup()
            ReadingBackup(decodeRows(file.getJSONArray("bookmarks"), BookmarkLimit),
                if (file.has("history")) decodeRows(file.getJSONArray("history"), ReadingHistoryLimit) else null)
        } catch (_: JSONException) {
            throw invalidBackup()
        }
    }

    private fun encodeRows(rows: List<ThreadItem>, limit: Int): JSONArray = JSONArray().apply {
        rows.asSequence().filter { validId(it.id) }.distinctBy(ThreadItem::id).take(limit).forEach { row ->
            put(JSONObject().put("id", row.id)
                .put("title", row.title.take(MaxTitle).dropTrailingSurrogate())
                .put("forum", row.forum.take(MaxForum).dropTrailingSurrogate()))
        }
    }

    private fun decodeRows(rows: JSONArray, limit: Int): List<ThreadItem> {
        if (rows.length() > limit) throw invalidBackup()
        return List(rows.length()) { index ->
            val row = rows.getJSONObject(index)
            val id = row.opt("id") as? String ?: throw invalidBackup()
            val title = row.opt("title") as? String ?: throw invalidBackup()
            val forum = row.opt("forum") as? String ?: throw invalidBackup()
            if (!row.hasOnly("id", "title", "forum") || !validId(id) ||
                title.length > MaxTitle || forum.length > MaxForum) throw invalidBackup()
            ThreadItem(id, title.ifBlank { "帖子 $id" }, forum, likesKnown = false, repliesKnown = false)
        }
    }

    // Bound nesting before handing untrusted input to the recursive JSON parser.
    private fun checkDepth(json: String) {
        var depth = 0
        var inString = false
        var escaped = false
        for (character in json) {
            if (inString) {
                when {
                    escaped -> escaped = false
                    character == '\\' -> escaped = true
                    character == '"' -> inString = false
                }
            } else when (character) {
                '"' -> inString = true
                '{', '[' -> if (++depth > 3) throw invalidBackup()
                '}', ']' -> if (--depth < 0) throw invalidBackup()
                '\'', '/', '#', '\u0000' -> throw invalidBackup()
            }
        }
        if (inString || depth != 0) throw invalidBackup()
    }

    private fun JSONObject.hasOnly(vararg allowed: String) = keys().asSequence().all { it in allowed }
    private fun validId(id: String) = id.length in 1..19 && id[0] != '0' && id.all { it in '0'..'9' } && id.toLongOrNull() != null
    private fun String.dropTrailingSurrogate() = if (lastOrNull()?.isHighSurrogate() == true) dropLast(1) else this
    private fun invalidBackup() = ReadingBackupFormatException("文件不是有效的氢贴吧阅读备份")
}
