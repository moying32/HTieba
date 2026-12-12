package dev.hydrogen.tieba.data

import java.io.ByteArrayInputStream
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class ReadingBackupTest {
    @get:Rule val files = TemporaryFolder()

    private fun read(json: String) = ReadingBackupCodec.read(json.byteInputStream())
    private fun roundTrip(file: ReadingBackup) = ReadingBackupCodec.read(ReadingBackupCodec.encode(file).inputStream())
    private fun post(id: String, title: String = "帖子 $id") = ThreadItem(id, title, "电脑")
    private fun json(id: String = "57") = """{"format":"dev.hydrogen.tieba.reading-backup","version":1,"bookmarks":[{"id":"$id","title":"测试","forum":"电脑"}]}"""

    @Test fun exportHasOnlyReadingFieldsAndHistoryIsOptional() {
        val thread = post("57", "含引号、emoji：\"🍵\"").copy(excerpt = "private draft", author = Person(id = "123", avatar = "https://example.com/avatar"),
            images = listOf("https://example.com/image"))
        val snapshot = ReadingBackup(listOf(thread), listOf(post("80")))
        val raw = JSONObject(ReadingBackupCodec.encode(snapshot).decodeToString())
        assertEquals(setOf("format", "version", "bookmarks", "history"), raw.keys().asSequence().toSet())
        assertEquals(setOf("id", "title", "forum"), raw.getJSONArray("bookmarks").getJSONObject(0).keys().asSequence().toSet())
        val restored = roundTrip(snapshot)
        assertEquals(thread.title, restored.bookmarks.single().title)
        assertFalse(restored.bookmarks.single().likesKnown)
        assertEquals("80", restored.history!!.single().id)
        assertNull(roundTrip(snapshot.copy(history = null)).history)
    }

    @Test fun mergePreservesExistingEntriesAndSkipsDuplicatesEvenOnRepeat() {
        val file = ReadingBackup(listOf(post("1", "备份标题"), post("2"), post("2")), listOf(post("3")))
        val current = listOf(post("1", "设备上的标题").copy(excerpt = "已有摘要"))
        val merged = file.mergeWith(current, listOf(post("4")))
        assertEquals(current.single(), merged.bookmarks.first())
        assertEquals(listOf("1", "2"), merged.bookmarks.map(ThreadItem::id))
        assertEquals(listOf("4", "3"), merged.history.map(ThreadItem::id))
        assertEquals(2, merged.duplicates)
        assertEquals(1, merged.addedBookmarks)
        assertEquals(1, merged.addedHistory)
        val repeat = file.mergeWith(merged.bookmarks, merged.history)
        assertEquals(0, repeat.addedBookmarks + repeat.addedHistory)
        assertEquals(4, repeat.duplicates)
    }

    @Test fun capacityPreservesExistingRows() {
        val current = (1..BookmarkLimit).map { post(it.toString()) }
        val history = (1..ReadingHistoryLimit - 1).map { post(it.toString()) }
        val merged = ReadingBackup(listOf(post("5001")), listOf(post("5002"), post("5003"))).mergeWith(current, history)
        assertEquals(current, merged.bookmarks)
        assertEquals(history + post("5002"), merged.history)
        assertEquals(2, merged.overflow)
    }

    @Test fun rejectsMalformedUnknownOversizedAndDeepFilesBeforeRestore() {
        for (invalid in listOf("{}", json("0"), json("9999999999999999999"), json("-1"), json() + " trailing",
            json().replace("\"version\":1", "\"version\":2"), json().replace("\"version\":1", "\"version\":\"1\""),
            json().replace("\"title\":\"测试\"", "\"title\":null"), json().replace("\"forum\":\"电脑\"", "\"forum\":\"电脑\",\"BDUSS\":\"sample\""),
            "[".repeat(12000) + "0" + "]".repeat(12000))) {
            assertThrows(ReadingBackupFormatException::class.java) { read(invalid) }
        }
        assertThrows(ReadingBackupFormatException::class.java) {
            ReadingBackupCodec.read(ByteArrayInputStream(ByteArray(4 * 1024 * 1024 + 1)))
        }
        assertThrows(ReadingBackupFormatException::class.java) {
            ReadingBackupCodec.read(byteArrayOf(0xc3.toByte(), 0x28).inputStream())
        }
    }

    @Test fun fileRoundTripAndRepeatedImportPreserveCurrentRecords() {
        val file = files.newFile("reading-backup.json")
        val archive = ReadingBackup(listOf(post("1001", "中文收藏")), listOf(post("1002", "中文历史")))
        file.outputStream().use { it.write(ReadingBackupCodec.encode(archive)) }
        val restored = file.inputStream().use(ReadingBackupCodec::read)
        assertEquals(archive.bookmarks.single().title, restored.bookmarks.single().title)
        val initial = listOf(post("1000"))
        val first = restored.mergeWith(initial, emptyList())
        val again = restored.mergeWith(first.bookmarks, first.history)
        assertEquals(listOf("1000", "1001"), again.bookmarks.map(ThreadItem::id))
        assertEquals(listOf("1002"), again.history.map(ThreadItem::id))
        assertEquals(0, again.addedBookmarks + again.addedHistory)
        assertEquals(2, again.duplicates)
    }

    @Test fun acceptsAFileWithBomAndValidChineseText() {
        val file = read("\uFEFF${json()}")
        assertEquals("测试", file.bookmarks.single().title)
        assertEquals("电脑", file.bookmarks.single().forum)
    }
}
