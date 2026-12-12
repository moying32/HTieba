package dev.hydrogen.tieba.data

import android.content.Context
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

class StickerFileProvider : FileProvider()

internal data class SavedSticker(val id: String, val uri: String)

internal fun ImageSource.stickerId(): String? {
    val addresses = listOf(original, high, medium, preview).map(IdentityParser::imageUrl).filter(String::isNotBlank)
    val identity = addresses.firstNotNullOfOrNull(::imageId)?.substringBeforeLast('.') ?: addresses.firstOrNull() ?: return null
    return MessageDigest.getInstance("SHA-256").digest(identity.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}

internal class StickerCollection(private val context: Context, private val local: LocalStore) {
    private val directory = File(context.filesDir, "stickers")
    private val indexed = context.getSharedPreferences("saved_stickers", Context.MODE_PRIVATE)

    suspend fun load(): List<SavedSticker> = withContext(Dispatchers.IO) {
        val files = index()
        discardUnused(files)
        files.map(::sticker)
    }

    suspend fun add(id: String, source: ImageSource): List<SavedSticker> = withContext(Dispatchers.IO) {
        val files = index()
        if (files.any { it.nameWithoutExtension == id }) return@withContext files.map(::sticker)
        if (files.size >= Limit) throw IOException("最多收藏 $Limit 个表情，请先移除一个")
        require(id.matches(Regex("[a-f0-9]{64}")))
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("无法创建表情收藏目录")
        val stored = directory.listFiles().orEmpty().firstOrNull { isStickerFile(it) && it.nameWithoutExtension == id }
        val file = stored ?: download(id, source)
        val updated = listOf(file) + files
        try { commit(updated) } catch (error: IOException) {
            if (stored == null) file.delete()
            throw error
        }
        updated.map(::sticker)
    }

    suspend fun remove(id: String): List<SavedSticker> = withContext(Dispatchers.IO) {
        val files = index().filterNot { it.nameWithoutExtension == id }
        commit(files)
        discardUnused(files)
        files.map(::sticker)
    }

    private suspend fun download(id: String, source: ImageSource): File {
        val downloaded = ImageDownload.fetch(source, directory, PublishingImageFormat.MaxBytes.toLong())
        try {
            val header = downloaded.file.inputStream().use { it.readNBytesCompat(21) }
            if (PublishingImageFormat.isAnimatedWebp(header)) throw IOException("暂不支持收藏 WebP 动图，可使用 GIF 动图")
            if (downloaded.format.extension == "gif") {
                try { PublishingImageFormat.gifSize(header) }
                catch (invalid: IllegalArgumentException) { throw IOException(invalid.message, invalid) }
                java.io.RandomAccessFile(downloaded.file, "r").use { file ->
                    file.seek(file.length() - 1)
                    if (file.read() != 0x3b) throw IOException("GIF 文件不完整，请重试")
                }
            }
            val result = File(directory, "$id.${downloaded.format.extension}")
            if (!downloaded.file.renameTo(result)) throw IOException("无法写入本机表情，请检查存储空间")
            return result
        } finally { downloaded.file.delete() }
    }

    private fun index(): List<File> {
        val names = JSONArray(indexed.getString("files", "[]"))
        return (0 until names.length()).mapNotNull { i ->
            val filename = names.optString(i)
            if (!stickerFilename.matches(filename)) null else File(directory, filename).takeIf(::isStickerFile)
        }.distinctBy { it.nameWithoutExtension }.take(Limit)
    }

    private fun commit(files: List<File>) {
        if (!indexed.edit().putString("files", JSONArray(files.map(File::getName)).toString()).commit())
            throw IOException("无法保存表情收藏，请检查存储空间")
    }

    private fun discardUnused(files: List<File>) {
        val inDraft = local.commentAttachmentUris()
        val favorites = files.toSet()
        directory.listFiles().orEmpty().forEach { file ->
            if (isStickerFile(file) && file !in favorites && sticker(file).uri !in inDraft) file.delete()
            if (file.name.startsWith("h2-image-") && file.extension == "download") file.delete()
        }
    }

    private fun isStickerFile(file: File) = stickerFilename.matches(file.name) && file.isFile && file.length() > 0

    private fun sticker(file: File) = SavedSticker(file.nameWithoutExtension,
        FileProvider.getUriForFile(context, "${context.packageName}.stickers", file).toString())

    companion object {
        private const val Limit = 40
        private val stickerFilename = Regex("[a-f0-9]{64}\\.(jpg|png|gif|webp|avif)")
    }
}
