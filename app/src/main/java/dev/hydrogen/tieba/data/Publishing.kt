package dev.hydrogen.tieba.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import okio.ForwardingSink
import okio.buffer
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.FileNotFoundException

data class DraftImage(val uri: String, val code: String = "",
    val stage: UploadStage = if (code.isBlank()) UploadStage.Queued else UploadStage.Uploaded,
    val percent: Int = 0, val error: String? = null)
internal object DraftAttachments {
    const val ReplyLimit = 3
    const val PostLimit = 9
    private val imageCode = Regex("#\\(pic,[0-9a-fA-F]{32,64},[1-9][0-9]{0,3},[1-9][0-9]{0,3}\\)\n")

    fun encode(images: List<DraftImage>): JSONArray = JSONArray(images.map { image ->
        JSONObject().put("uri", image.uri).put("code", image.code)
    })

    fun decode(array: JSONArray?, limit: Int): List<DraftImage> = CommunityParser.objects(array)
        .map { item -> DraftImage(item.optString("uri"), item.optString("code").takeIf(imageCode::matches).orEmpty()) }
        .filter { it.uri.startsWith("content://") }.distinctBy { it.uri }.take(limit)

    fun content(text: String, images: List<DraftImage>): String {
        require(images.all { imageCode.matches(it.code) }) { "有图片尚未确认上传，请重试" }
        return buildString {
            append(text.trim())
            if (images.isNotEmpty() && isNotEmpty()) append('\n')
            images.forEach { append(it.code) }
        }
    }
}

data class PublishingDraft(val owner: String, val forum: String = "", val title: String = "", val text: String = "",
    val images: List<DraftImage> = emptyList(), val sending: Boolean = false, val progress: String = "",
    val error: String? = null, val uncertain: Boolean = false) {
    fun encode(): String = JSONObject().put("forum", forum).put("title", title).put("text", text).put("uncertain", uncertain)
        .put("images", DraftAttachments.encode(images)).toString()
    companion object {
        fun decode(owner: String, value: String, forum: String): PublishingDraft = runCatching {
            val o = JSONObject(value)
            PublishingDraft(owner, o.optString("forum").take(50), o.optString("title").take(90), o.optString("text").take(10000),
                DraftAttachments.decode(o.optJSONArray("images"), DraftAttachments.PostLimit), uncertain = o.optBoolean("uncertain"))
        }.getOrDefault(PublishingDraft(owner, forum))
    }
}

/** Keep both the confirmation affordance and the actual submission guard in sync. */
internal fun PublishingDraft.missingPublishInput(): String? = when {
    forum.trim().removeSuffix("吧").isBlank() -> "先选择要发布到的吧"
    title.isBlank() -> "还需要填写帖子标题"
    text.isBlank() && images.isEmpty() -> "写点正文，或加一张图片"
    else -> null
}

internal suspend fun TiebaApi.uploadImage(context: Context, localUri: String, session: WriteSession, onProgress: (Int) -> Unit): String = withContext(Dispatchers.IO) {
    currentCoroutineContext().ensureActive()
    session.requireCurrent()
    val uri = Uri.parse(localUri)
    require(uri.scheme == "content") { "请选择系统相册中的图片" }
    val resolver = context.contentResolver
    val (bytes, width, height) = try {
        val header = resolver.openInputStream(uri)?.use { it.readNBytesCompat(21) }
            ?: throw IOException("无法读取这张图片，请重新选择")
        val gif = PublishingImageFormat.gifSize(header)
        when {
            gif != null -> {
                val original = resolver.openInputStream(uri)?.use { it.readNBytesCompat(PublishingImageFormat.MaxBytes + 1) }
                    ?: throw IOException("无法读取这张 GIF，请重新选择")
                require(original.size <= PublishingImageFormat.MaxBytes) { "GIF 最大支持 8 MiB，请先压缩再添加" }
                require(PublishingImageFormat.gifSize(original) == gif && original.last().toInt() == 0x3b) { "GIF 文件不完整，请重新选择" }
                ImageUploadBytes(original, gif.first, gif.second)
            }
            PublishingImageFormat.isAnimatedWebp(header) ->
                throw IOException("暂不支持上传 WebP 动图，请转换成 GIF 后再试")
            else -> context.encodeStaticUpload(uri)
        }
    } catch (error: SecurityException) {
        throw IOException("原图片读取权限已失效，请移除后从系统相册重新选择", error)
    } catch (error: FileNotFoundException) {
        throw IOException("原图片已移动、删除或暂不可用，请移除后重新选择", error)
    }
    currentCoroutineContext().ensureActive()
    require(bytes.size <= PublishingImageFormat.MaxBytes) { "图片处理后超过 8 MiB，请先缩小图片" }
    val form = FormBody.Builder().add("pic", Base64.encodeToString(bytes, Base64.NO_WRAP)).build()
    val body = UploadProgressBody(form, onProgress)
    session.requireCurrent()
    val data = JSONObject(execute(Request.Builder().url("${NativeProtocol.WEB_HOST}/mo/q/cooluploadpic?type=ajax")
        .header("Cookie", session.cookies).header("Referer", "https://tieba.baidu.com/")
        .header("User-Agent", "Mozilla/5.0 (Linux; Android 12) HydrogenTieba").post(body).build()))
    if (data.has("no") || data.has("error_code")) NativeProtocol.ensureSuccess(data)
    val error = CommunityParser.text(data, "errorMsg")
    if (error.isNotBlank()) throw IOException(error.take(160))
    uploadedImageCode(data, width, height)
        ?: throw IOException("百度未返回可用于发帖的图片标识，图片未加入正文，请重试")
}

private val uploadImageInfo = Regex("([0-9a-fA-F]{32,64}),([1-9][0-9]{0,3}),([1-9][0-9]{0,3})(?:,(?:true|false))?")
private val uploadImagePath = Regex("/([0-9a-fA-F]{32,64})(?:\\.[a-zA-Z]+)?$")

internal fun uploadedImageCode(data: JSONObject, width: Int, height: Int): String? {
    uploadImageInfo.matchEntire(CommunityParser.text(data, "imageInfo").trim())?.let { match ->
        val (id, uploadedWidth, uploadedHeight) = match.destructured
        return "#(pic,$id,$uploadedWidth,$uploadedHeight)\n"
    }
    // The preview URL can wrap the original image in a query parameter.
    val id = sequenceOf("imageBaseSrc", "imageSrc").firstNotNullOfOrNull { key ->
        val path = CommunityParser.text(data, key).substringBefore('?').substringBefore('#')
        uploadImagePath.find(path)?.groupValues?.get(1)
    } ?: return null
    return "#(pic,$id,$width,$height)\n"
}

private data class ImageUploadBytes(val bytes: ByteArray, val width: Int, val height: Int)

internal object PublishingImageFormat {
    const val MaxBytes = 8 * 1024 * 1024
    const val MaxSide = 2048

    fun gifSize(header: ByteArray): Pair<Int, Int>? {
        if (header.size < 6 || header.decodeToString(0, 6) !in listOf("GIF87a", "GIF89a")) return null
        require(header.size >= 13) { "GIF 文件不完整，请重新选择" }
        fun dimension(index: Int) = (header[index].toInt() and 255) or ((header[index + 1].toInt() and 255) shl 8)
        val width = dimension(6)
        val height = dimension(8)
        require(width in 1..MaxSide && height in 1..MaxSide) { "GIF 的宽和高均需在 2048 像素以内" }
        return width to height
    }

    fun isAnimatedWebp(header: ByteArray): Boolean = header.size >= 21 &&
        header.decodeToString(0, 4) == "RIFF" && header.decodeToString(8, 16) == "WEBPVP8X" &&
        (header[20].toInt() and 0x02) != 0
}

internal fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray = ByteArrayOutputStream().use { output ->
    val buffer = ByteArray(minOf(limit, 16 * 1024))
    while (output.size() < limit) {
        val count = read(buffer, 0, minOf(buffer.size, limit - output.size()))
        if (count < 0) break
        output.write(buffer, 0, count)
    }
    output.toByteArray()
}

private fun Context.encodeStaticUpload(uri: Uri): ImageUploadBytes {
    val resolver = contentResolver
    val maxSide = PublishingImageFormat.MaxSide
    val bitmap = if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            val scale = (maxSide.toFloat() / maxOf(info.size.width, info.size.height)).coerceAtMost(1f)
            decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    } else {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true; inSampleSize = 1 }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        options.inJustDecodeBounds = false
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > maxSide) options.inSampleSize *= 2
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IOException("无法读取这张图片，请重新选择")
    }
    try {
        val format = if (bitmap.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        return ByteArrayOutputStream().use { output ->
            if (!bitmap.compress(format, 88, output)) throw IOException("无法处理这张图片，请重新选择")
            ImageUploadBytes(output.toByteArray(), bitmap.width, bitmap.height)
        }
    } finally {
        bitmap.recycle()
    }
}

internal suspend fun TiebaApi.publish(forum: String, fid: String, title: String, content: String, owner: String, beforeSubmit: suspend () -> Unit): String {
    val session = try { writeSession(owner) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { throw CommentPreparationException(e) }
    beforeSubmit()
    val data = request("/c/c/thread/add", mapOf("fid" to fid, "kw" to forum, "title" to title, "content" to content,
        "anonymous" to "0", "can_no_forum" to "0", "is_feedback" to "0", "new_vcode" to "1", "is_ntitle" to "0",
        "is_pictxt" to "0", "tbs" to session.tbs), authenticated = true, session = session)
    return NativeProtocol.threadId(data).ifBlank { throw IOException("服务端未确认新帖编号，请先到我的帖子核对，避免重复发布") }
}

/** Reports bytes written to the HTTP sink, not server acknowledgement. */
internal class UploadProgressBody(private val delegate: RequestBody, private val progress: (Int) -> Unit) : RequestBody() {
    override fun contentType() = delegate.contentType()
    override fun contentLength() = delegate.contentLength()
    override fun writeTo(sink: BufferedSink) {
        val total = contentLength()
        var sent = 0L
        var last = -1
        progress(0)
        val counting = object : ForwardingSink(sink) {
            override fun write(source: okio.Buffer, byteCount: Long) {
                super.write(source, byteCount)
                sent += byteCount
                val percent = if (total > 0) ((sent * 100L / total).toInt()).coerceIn(0, 100) else 0
                if (percent != last) { last = percent; progress(percent) }
            }
        }.buffer()
        delegate.writeTo(counting)
        counting.flush()
    }
}

/** Sequential queue with a durable checkpoint after each confirmed upload. */
internal class PublishingUploadQueue(initial: List<DraftImage>) {
    var images = initial.toList()
        private set
    var activeIndex = -1
        private set

    suspend fun run(
        upload: suspend (DraftImage, Int) -> String,
        persist: suspend (List<DraftImage>) -> Boolean,
        changed: (List<DraftImage>, Int) -> Unit,
    ): List<DraftImage> {
        for (index in images.indices) {
            currentCoroutineContext().ensureActive()
            if (images[index].code.isNotBlank()) continue
            activeIndex = index
            images = images.mapIndexed { i, image -> if (i == index) image.copy(stage = UploadStage.Preparing, percent = 0, error = null) else image }
            changed(images, index)
            val code = upload(images[index], index)
            if (code.isBlank()) throw IOException("百度未确认图片上传结果，请重试")
            images = images.mapIndexed { i, image -> if (i == index) image.copy(code = code, stage = UploadStage.Uploaded, percent = 100) else image }
            changed(images, index)
            // Cancellation cannot erase an upload whose identifier is already known.
            withContext(NonCancellable) {
                if (!persist(images)) throw IOException("无法保存图片上传结果，已停止发布，请检查存储空间")
            }
            activeIndex = -1
            currentCoroutineContext().ensureActive()
        }
        return images
    }
}
