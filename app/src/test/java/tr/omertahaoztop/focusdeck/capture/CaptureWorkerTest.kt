package tr.omertahaoztop.focusdeck.capture

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tr.omertahaoztop.focusdeck.api.ApiFailure
import tr.omertahaoztop.focusdeck.api.FocusdeckApi
import tr.omertahaoztop.focusdeck.api.ApiResult
import java.io.File
import java.lang.reflect.Proxy
import java.time.OffsetDateTime

class TestCaptureApp : Application(), CaptureHost {
    val queue by lazy {
        CaptureQueue(createCaptureQueueStore(File(filesDir, "worker-queue.json"), CoroutineScope(Job())))
    }
    private val api = Proxy.newProxyInstance(
        FocusdeckApi::class.java.classLoader,
        arrayOf(FocusdeckApi::class.java),
    ) { _, _, _ -> ApiResult.Err(ApiFailure.Uncertain("u")) } as FocusdeckApi
    override val captureSender by lazy { CaptureSender(queue) { api to "p" } }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = TestCaptureApp::class, sdk = [34])
class CaptureWorkerTest {
    private fun run(): ListenableWorker.Result = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        TestListenableWorkerBuilder<CaptureWorker>(ctx).build().doWork()
    }

    @Test
    fun retriesWhileNotesRemain() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<TestCaptureApp>()
        app.queue.add("hi", OffsetDateTime.now(), "en")
        assertEquals(ListenableWorker.Result.retry(), run())
    }

    @Test
    fun succeedsWhenQueueEmpty() {
        assertEquals(ListenableWorker.Result.success(), run())
    }

    @Test
    fun queueStoreIsSingletonBackedByNamedFile() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        assertSame(captureQueueStore(ctx), captureQueueStore(ctx))
        CaptureQueue(captureQueueStore(ctx)).add("hi", OffsetDateTime.now(), "en")
        assertTrue(File(ctx.filesDir, "capture-queue.json").exists())
    }
}
