package dev.hydrogen.tieba.data

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

internal const val MaxImportedFontMiB = 64

internal data class ImportedFont(val id: String, val name: String, val file: File)

/** Fonts are app-private copies; no URI permissions are needed after import. */
internal class ImportedFontStore(
    private val directory: File,
    private val maxBytes: Long = MaxImportedFontMiB * 1024L * 1024,
    private val maxFonts: Int = 12,
) {
    fun all(): List<ImportedFont> = directory.listFiles().orEmpty().mapNotNull { file ->
        val match = storedName.matchEntire(file.name) ?: return@mapNotNull null
        if (!file.isFile) return@mapNotNull null
        ImportedFont(match.groupValues[1], match.groupValues[2], file)
    }.sortedWith(compareBy({ it.name }, { it.id }))

    fun import(name: String?, input: InputStream, validate: (File) -> Boolean): ImportedFont {
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("无法创建字体目录")
        val staged = File.createTempFile("import-", ".part", directory)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val header = ByteArray(12)
            var read = 0
            while (read < header.size) {
                val count = input.read(header, read, header.size - read)
                if (count <= 0) throw FontImportException(unsupported)
                read += count
            }
            val extension = when {
                header.copyOf(4).contentEquals(byteArrayOf(0, 1, 0, 0)) -> "ttf"
                header.copyOf(4).contentEquals(byteArrayOf(79, 84, 84, 79)) -> "otf" // OTTO
                else -> throw FontImportException(unsupported)
            }
            staged.outputStream().buffered().use { output ->
                var written = header.size.toLong()
                if (written > maxBytes) throw FontImportException(tooLarge)
                output.write(header)
                digest.update(header)
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val count = input.read(buffer)
                    if (count <= 0) break
                    written += count
                    if (written > maxBytes) throw FontImportException(tooLarge)
                    digest.update(buffer, 0, count)
                    output.write(buffer, 0, count)
                }
            }
            val id = digest.digest().joinToString("") { "%02x".format(it) }
            val fonts = all()
            if (fonts.any { it.id == id }) throw FontImportException("这个字体已经添加。")
            if (fonts.size >= maxFonts) throw FontImportException("最多添加 $maxFonts 个字体，请先移除一个。")
            if (!validate(staged)) throw FontImportException("无法加载这个字体，请选择未损坏的 TTF 或 OTF 文件。")
            val label = displayLabel(name)
            val file = File(directory, "$id--$label.$extension")
            if (!staged.renameTo(file)) throw IOException("无法保存字体")
            return ImportedFont(id, label, file)
        } finally {
            staged.delete()
        }
    }

    fun remove(id: String) {
        val file = all().firstOrNull { it.id == id }?.file ?: return
        if (!file.delete() && file.exists()) throw IOException("无法移除字体")
    }

    private companion object {
        val storedName = Regex("([a-f0-9]{64})--(.+)\\.(ttf|otf)")
        const val unsupported = "请选择有效的 TTF 或 OTF 字体文件。"
        const val tooLarge = "字体文件超过 $MaxImportedFontMiB MB，请选择较小的文件。"

        fun displayLabel(name: String?): String = name.orEmpty()
            .replace(Regex("\\.(ttf|otf)$", RegexOption.IGNORE_CASE), "")
            .filterNot { it in "/\\:*?\"<>|" || it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() || it == '\u2028' || it == '\u2029' }
            .trim().take(44).trimEnd { Character.isHighSurrogate(it) || it.isWhitespace() }
            .ifBlank { "自定义字体" }
    }
}

internal class FontImportException(message: String) : IOException(message)
