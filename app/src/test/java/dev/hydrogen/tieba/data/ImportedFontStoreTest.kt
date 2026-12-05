package dev.hydrogen.tieba.data

import java.io.File
import java.io.IOException
import java.io.InputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ImportedFontStoreTest {
    @get:Rule val folder = TemporaryFolder()

    private fun sample(otf: Boolean = false, size: Int = 20, variant: Byte = 0): ByteArray =
        ByteArray(size).also { bytes ->
            (if (otf) "OTTO".toByteArray() else byteArrayOf(0, 1, 0, 0)).copyInto(bytes)
            bytes[bytes.lastIndex] = variant
        }

    @Test fun `copies both formats and persists safe labels without needing the original`() {
        val base = folder.newFolder()
        val store = ImportedFontStore(base)
        val input = folder.newFile().apply { writeBytes(sample()) }
        val ttf = input.inputStream().use { store.import("..\\示例字体.TTF", it) { staged ->
            staged.readBytes().contentEquals(input.readBytes())
        } }
        input.delete()
        val otf = store.import("另一个字体.otf", sample(otf = true).inputStream()) { true }
        assertEquals("..示例字体", ttf.name)
        assertEquals("ttf", ttf.file.extension)
        assertEquals("otf", otf.file.extension)
        assertEquals(base, ttf.file.parentFile)
        assertEquals(setOf(ttf, otf), ImportedFontStore(base).all().toSet())
        store.remove(ttf.id)
        assertFalse(ttf.file.exists())
        assertEquals(listOf(otf), ImportedFontStore(base).all())
    }

    @Test fun `rejects unsupported or damaged data without persisting a file`() {
        val base = folder.newFolder()
        val store = ImportedFontStore(base)
        assertThrows(FontImportException::class.java) {
            store.import("假字体.ttf", ByteArray(20).inputStream()) { error("wrong format reached validation") }
        }
        assertThrows(FontImportException::class.java) {
            store.import("截断.ttf", sample(size = 8).inputStream()) { error("truncated font reached validation") }
        }
        assertThrows(FontImportException::class.java) { store.import(null, sample().inputStream()) { false } }
        assertTrue(base.list().orEmpty().isEmpty())
    }

    @Test fun `deduplicates content and enforces a cap on saved fonts`() {
        val base = folder.newFolder()
        val store = ImportedFontStore(base, maxFonts = 1)
        val existing = store.import("字体一.ttf", sample().inputStream()) { true }
        val duplicate = assertThrows(FontImportException::class.java) {
            store.import("另一个文件名.otf", sample().inputStream()) { true }
        }
        assertTrue(duplicate.message.orEmpty().contains("已经添加"))
        val limit = assertThrows(FontImportException::class.java) {
            store.import(null, sample(variant = 7).inputStream()) { true }
        }
        assertTrue(limit.message.orEmpty().contains("最多添加"))
        assertEquals(listOf(existing), store.all())
        assertEquals(1, base.list().orEmpty().size)
    }

    @Test fun `enforces the size limit while streaming and cleans up partial copies`() {
        val base = folder.newFolder()
        val store = ImportedFontStore(base, maxBytes = 32L)
        assertThrows(FontImportException::class.java) {
            store.import(null, sample(size = 33).inputStream()) { error("oversize font reached validation") }
        }
        val truncated = object : InputStream() {
            val header = sample(size = 12).inputStream()
            override fun read(): Int = header.read().takeIf { it >= 0 } ?: throw IOException("provider disconnected")
        }
        assertThrows(IOException::class.java) { store.import(null, truncated) { true } }
        assertTrue(base.list().orEmpty().isEmpty())
        assertEquals(32L, store.import(null, sample(size = 32).inputStream()) { true }.file.length())
    }
}
