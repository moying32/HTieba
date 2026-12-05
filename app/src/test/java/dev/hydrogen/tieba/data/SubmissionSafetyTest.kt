package dev.hydrogen.tieba.data

import kotlinx.coroutines.*
import okhttp3.FormBody
import okio.Buffer
import okio.ForwardingSink
import okio.buffer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class SubmissionSafetyTest {
    @Test fun attachmentsRestoreTheirOrderAndRetryInvalidIdentifiers() {
        val first = DraftImage("content://photos/1", "#(pic,${"a".repeat(32)},1280,720)\n")
        val second = DraftImage("content://photos/2", "#(pic,bad,640,480)\n")
        val third = DraftImage("content://photos/3", "#(pic,${"c".repeat(32)},640,480)\n")
        val stored = DraftAttachments.encode(listOf(first, second, first, DraftImage("file:///local/image"), third))
        val restored = DraftAttachments.decode(stored, DraftAttachments.ReplyLimit)
        assertEquals(listOf(first, DraftImage(second.uri), third), restored)
        assertEquals("正文 👍\n" + first.code + third.code, DraftAttachments.content(" 正文 👍 ", listOf(first, third)))
        assertEquals(first.code, DraftAttachments.content(" ", listOf(first)))
        assertEquals("正文 👍", DraftAttachments.content(" 正文 👍 ", emptyList()))
        assertThrows(IllegalArgumentException::class.java) { DraftAttachments.content("回复", restored) }
    }

    @Test fun uploadResponseUsesConfirmedImageInfoOverTheProxiedPreview() {
        val id = "1234567890abcdef".repeat(3)
        val response = JSONObject()
            .put("imageInfo", "$id,192,144,false")
            .put("imageSrc", "https://gss3.bdstatic.com/timg?src=https%3A%2F%2Ftiebapic.baidu.com%2Fforum%2Fpic%2Fitem%2F$id.jpg")
        assertEquals("#(pic,$id,192,144)\n", uploadedImageCode(response, 384, 288))
        assertNull(uploadedImageCode(response.put("imageInfo", "$id,0,144,false"), 384, 288))
        assertEquals("#(pic,$id,384,288)\n", uploadedImageCode(
            response.put("imageBaseSrc", "https://tiebapic.baidu.com/forum/pic/item/$id.jpg?size=full"), 384, 288,
        ))
    }

    @Test fun gifDimensionsUseUnsignedBytesAndRejectOversizedFiles() {
        val gif = "GIF89a".encodeToByteArray() + byteArrayOf(0, 8, -1, 0, 0, 0, 0)
        assertEquals(2048 to 255, PublishingImageFormat.gifSize(gif))
        assertNull(PublishingImageFormat.gifSize("notGif".encodeToByteArray()))
        assertThrows(IllegalArgumentException::class.java) { PublishingImageFormat.gifSize(gif.copyOf(6)) }
        gif[6] = 1
        assertThrows(IllegalArgumentException::class.java) { PublishingImageFormat.gifSize(gif) }
    }

    @Test fun animatedWebpIsDistinguishedFromWebpWithTransparency() {
        val header = "RIFF0000WEBPVP8X0000".encodeToByteArray() + byteArrayOf(0x10)
        assertFalse(PublishingImageFormat.isAnimatedWebp(header))
        header[20] = 0x12
        assertTrue(PublishingImageFormat.isAnimatedWebp(header))
        assertFalse(PublishingImageFormat.isAnimatedWebp(header.copyOf(20)))
    }

    @Test fun submissionWaitsForDurableMarker() = runBlocking {
        val attempt = SubmissionAttempt()
        val events = mutableListOf<String>()
        attempt.beforeDispatch {
            events += "persist"
            assertFalse(attempt.dispatched)
            yield()
            true
        }
        events += "network"
        assertTrue(attempt.dispatched)
        assertEquals(listOf("persist", "network"), events)
    }

    @Test fun failedDurabilityPreventsDispatch() = runBlocking {
        val attempt = SubmissionAttempt()
        try { attempt.beforeDispatch { false }; fail("must not dispatch") } catch (_: IOException) { }
        assertFalse(attempt.dispatched)
        assertFalse(attempt.uncertain(IOException()))
    }

    @Test fun persistenceExceptionPreventsDispatch() = runBlocking {
        val attempt = SubmissionAttempt()
        try { attempt.beforeDispatch { throw IOException("storage") }; fail() } catch (_: IOException) { }
        assertFalse(attempt.dispatched)
    }

    @Test fun cancellationDuringPersistenceNeverStartsNetwork() = runBlocking {
        val attempt = SubmissionAttempt()
        val worker = launch(start = CoroutineStart.UNDISPATCHED) {
            attempt.beforeDispatch { currentCoroutineContext().cancel(); true }
            fail("network must not run after cancellation")
        }
        worker.join()
        assertTrue(worker.isCancelled)
        assertFalse(attempt.dispatched)
    }

    @Test fun transportFailureAndCancellationAfterDispatchRemainUncertain() = runBlocking {
        val attempt = SubmissionAttempt()
        attempt.beforeDispatch { true }
        assertTrue(attempt.uncertain(IOException("timeout")))
        assertTrue(attempt.uncertain(CancellationException()))
        assertFalse(attempt.uncertain(TiebaRejectedException("5", "拒绝")))
        assertFalse(attempt.uncertain(CommentPreparationException(IOException())))
        assertFalse(attempt.uncertain(LoginExpiredException()))
        assertFalse(attempt.uncertain(IllegalArgumentException()))
    }

    @Test fun allPreflightFailuresAreSafeToRetry() {
        val attempt = SubmissionAttempt()
        listOf(IOException(), CancellationException(), IllegalArgumentException()).forEach { assertFalse(attempt.uncertain(it)) }
    }

    @Test fun acknowledgedWriteStillNeedsReviewIfReadbackExpires() = runBlocking {
        val attempt = SubmissionAttempt()
        attempt.beforeDispatch { true }; attempt.serverAcknowledged()
        assertTrue(attempt.uncertain(LoginExpiredException()))
        assertTrue(attempt.uncertain(TiebaRejectedException("9", "回读失败")))
    }

    @Test fun attemptCannotDispatchTwice() = runBlocking {
        val attempt = SubmissionAttempt()
        attempt.beforeDispatch { true }
        var secondPersistence = false
        try { attempt.beforeDispatch { secondPersistence = true; true }; fail() } catch (_: IllegalStateException) { }
        assertFalse(secondPersistence)
    }

    @Test fun queueFailureKeepsFirstUploadAndRetryResumesAtMissingImage() = runBlocking {
        val source = (1..3).map { DraftImage("content://photos/$it") }
        val first = PublishingUploadQueue(source)
        val checkpoints = mutableListOf<List<DraftImage>>()
        try {
            first.run(upload = { _, i -> if (i == 1) throw IOException("offline") else "code-$i" },
                persist = { checkpoints += it; true }, changed = { _, _ -> })
            fail()
        } catch (_: IOException) { }
        assertEquals(1, first.activeIndex)
        assertEquals("code-0", first.images[0].code)
        assertEquals(1, checkpoints.size)
        val calls = mutableListOf<Int>()
        val result = PublishingUploadQueue(first.images).run(upload = { _, i -> calls += i; "code-$i" }, persist = { true }, changed = { _, _ -> })
        assertEquals(listOf(1, 2), calls)
        assertEquals(source.map { it.uri }, result.map { it.uri })
        assertTrue(result.all { it.stage == UploadStage.Uploaded })
    }

    @Test fun queueCancellationCheckpointsKnownImageAndDoesNotStartAnother() = runBlocking {
        val queue = PublishingUploadQueue((1..3).map { DraftImage("content://photos/$it") })
        var uploads = 0
        var checkpointed = false
        val worker = launch(start = CoroutineStart.UNDISPATCHED) {
            queue.run(upload = { _, _ -> uploads++; currentCoroutineContext().cancel(); "confirmed-code" },
                persist = { checkpointed = true; true }, changed = { _, _ -> })
            fail("cancelled queue must not complete")
        }
        worker.join()
        assertTrue(worker.isCancelled)
        assertTrue(checkpointed)
        assertEquals(1, uploads)
        assertEquals("confirmed-code", queue.images[0].code)
        assertEquals("", queue.images[1].code)
    }

    @Test fun queueStorageFailureStopsBeforeNextImageAndRetainsKnownCode() = runBlocking {
        val queue = PublishingUploadQueue(listOf(DraftImage("content://1"), DraftImage("content://2")))
        var uploads = 0
        try { queue.run(upload = { _, _ -> uploads++; "known" }, persist = { false }, changed = { _, _ -> }); fail() } catch (_: IOException) { }
        assertEquals(1, uploads)
        assertEquals("known", queue.images[0].code)
    }

    @Test fun fullyUploadedQueueDoesNotCallNetworkOrDuplicateCheckpoints() = runBlocking {
        val source = listOf(DraftImage("content://1", "known"))
        assertEquals(source, PublishingUploadQueue(source).run(upload = { _, _ -> error("duplicate upload") },
            persist = { error("unnecessary checkpoint") }, changed = { _, _ -> fail() }))
    }

    @Test fun missingCollectionEntryIsNotProofOfRemovalOnPartialPage() {
        assertFalse(cloudWriteConfirmed(remove = true, found = false, complete = false))
        assertTrue(cloudWriteConfirmed(remove = true, found = false, complete = true))
        assertFalse(cloudWriteConfirmed(remove = true, found = true, complete = true))
        assertTrue(cloudWriteConfirmed(remove = false, found = true, complete = false))
        assertFalse(cloudWriteConfirmed(remove = false, found = false, complete = true))
    }

    @Test fun cloudJournalRestoresOnlyAReviewRecordNeverAnActiveWrite() {
        val original = CloudWriteState("user-a", "123", "测试", true, busy = true)
        val restored = CloudWriteState.restore("user-a", original.encode())!!
        assertEquals("123", restored.threadId)
        assertEquals("user-a", restored.owner)
        assertTrue(restored.remove)
        assertTrue(restored.uncertain)
        assertFalse(restored.busy)
        assertFalse(restored.confirmed)
        assertFalse(original.encode().contains("user-a"))
    }

    @Test fun invalidCloudJournalCannotOfferAnInvalidMutation() {
        listOf("", "{", "{}", "{\"id\":\"0\"}", "{\"id\":\"url\"}").forEach { assertNull(CloudWriteState.restore("a", it)) }
    }

    @Test fun draftRestartRetainsOrderAndUploadedCodesButResetsTransientWork() {
        val original = PublishingDraft("owner", "测试", "标题", "正文", listOf(
            DraftImage("content://pictures/2", "#(pic,0123456789abcdef0123456789abcdef,20,30)\n"),
            DraftImage("content://pictures/1", stage = UploadStage.Uploading, percent = 45),
        ), sending = true, progress = "上传中", uncertain = true)
        val restored = PublishingDraft.decode("owner", original.encode(), "default")
        assertEquals(listOf("content://pictures/2", "content://pictures/1"), restored.images.map { it.uri })
        assertEquals(original.images[0].code, restored.images[0].code)
        assertEquals(UploadStage.Uploaded, restored.images[0].stage)
        assertEquals(UploadStage.Queued, restored.images[1].stage)
        assertEquals(0, restored.images[1].percent)
        assertTrue(restored.uncertain)
        assertFalse(restored.sending)
        assertEquals("", restored.progress)
    }

    @Test fun restoredDraftCapsSelectionAndRejectsNonDocumentUris() {
        val selection = (1..12).map { DraftImage("content://photos/$it") } + DraftImage("file:///private")
        val draft = PublishingDraft("a", images = listOf(DraftImage("https://remote")) + selection + selection)
        val restored = PublishingDraft.decode("a", draft.encode(), "")
        assertEquals(9, restored.images.size)
        assertEquals(9, restored.images.distinctBy { it.uri }.size)
        assertTrue(restored.images.all { it.uri.startsWith("content://") })
        assertEquals(PublishingDraft("a", "默认"), PublishingDraft.decode("a", "broken", "默认"))
    }

    @Test fun uploadProgressIsMonotonicAndBodyIsUnchanged() {
        val form = FormBody.Builder().add("pic", "中+&".repeat(6000)).build()
        val expected = Buffer().also { form.writeTo(it) }.readByteArray()
        val progress = mutableListOf<Int>()
        val wrapped = UploadProgressBody(form) { progress += it }
        val actual = Buffer().also { wrapped.writeTo(it) }.readByteArray()
        assertArrayEquals(expected, actual)
        assertEquals(form.contentLength(), wrapped.contentLength())
        assertEquals(form.contentType(), wrapped.contentType())
        assertEquals(0, progress.first())
        assertEquals(100, progress.last())
        assertTrue(progress.zipWithNext().all { (a, b) -> b >= a })
    }

    @Test fun uploadSinkFailureIsNotReportedAsCompletion() {
        val progress = mutableListOf<Int>()
        val body = UploadProgressBody(FormBody.Builder().add("pic", "x".repeat(20000)).build()) { progress += it }
        val sink = object : ForwardingSink(Buffer()) {
            override fun write(source: Buffer, byteCount: Long) { throw IOException("disconnected") }
        }.buffer()
        try { body.writeTo(sink); fail() } catch (_: IOException) { }
        assertFalse(progress.contains(100))
    }
}
