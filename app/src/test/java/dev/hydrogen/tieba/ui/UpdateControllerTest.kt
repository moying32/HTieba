package dev.hydrogen.tieba.ui

import dev.hydrogen.tieba.data.AppRelease
import dev.hydrogen.tieba.data.AppVersion
import dev.hydrogen.tieba.data.UpdateFailure
import dev.hydrogen.tieba.data.UpdateSource
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Test

class UpdateControllerTest {
    @Test fun transportExceptionDetailsStayOutOfUi() {
        assertEquals("检查更新失败，请检查网络后重试", checkFailure(IOException("private/path?token=sample")))
    }

    @Test fun updateFailureUsesApplicationMessage() {
        val error = UpdateFailure("更新包大小无效").apply { initCause(IOException("private details")) }
        assertEquals("更新包大小无效", checkFailure(error))
    }

    private fun checkFailure(failure: Exception): String? = runBlocking {
        val source = object : UpdateSource {
            override suspend fun fetch() = throw failure
            override suspend fun download(release: AppRelease, progress: (Long, Long) -> Unit): File = error("Unexpected download")
            override suspend fun verify(file: File, release: AppRelease) = error("Unexpected verification")
        }
        val controller = UpdateController(this, source, requireNotNull(AppVersion.parse("0.9.3")), { null }, {})
        controller.check()
        yield()
        controller.error
    }
}
