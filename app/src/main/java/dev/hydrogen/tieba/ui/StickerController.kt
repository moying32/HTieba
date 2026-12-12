package dev.hydrogen.tieba.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.hydrogen.tieba.data.ImageSource
import dev.hydrogen.tieba.data.SavedSticker
import dev.hydrogen.tieba.data.StickerCollection
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal class StickerController(private val collection: StickerCollection, private val scope: CoroutineScope) {
    var entries by mutableStateOf<List<SavedSticker>>(emptyList())
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    fun reload() = run { collection.load() }

    fun save(id: String, source: ImageSource, onComplete: (String) -> Unit) = run(onComplete, "已收藏到表情") {
        collection.add(id, source)
    }

    fun remove(id: String, onComplete: (String) -> Unit = {}) = run(onComplete, "已移除表情") {
        collection.remove(id)
    }

    private fun run(onComplete: (String) -> Unit = {}, success: String? = null, update: suspend () -> List<SavedSticker>) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            val feedback = try {
                entries = update()
                success
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                val message = (failure as? IOException)?.message?.takeIf { it.any { c -> c.code > 127 } }
                    ?: "暂时无法更新表情收藏，请重试"
                error = message
                message
            } finally { busy = false }
            feedback?.let(onComplete)
        }
    }
}
