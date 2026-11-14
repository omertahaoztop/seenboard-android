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
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tr.omertahaoztop.focusdeck.api.ApiFailure
import tr.omertahaoztop.focusdeck.api.ApiResult
import tr.omertahaoztop.focusdeck.api.FocusdeckApi
import java.io.File
import java.lang.reflect.Proxy

class TestCaptureApp : Application(), CaptureHost {
    @Volatile var answer: ApiResult<*> = ApiResult.Err(ApiFailure.Uncertain("u"))
    val queue = CaptureQueue(
        createCaptureQueueStore(File.createTempFile("capq", ".json").also { it.delete() }, CoroutineScope(Job())),
    )
    private val api = Proxy.newProxyInstance(
        FocusdeckApi::class.java.classLoader,
        arrayOf(FocusdeckApi::class.java),
    ) { _, _, _ -> answer } as FocusdeckApi
    override val captureSender = CaptureSender(queue) { api to "p" }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = TestCaptureApp::class, sdk = [34])
class CaptureWorkerTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun run(): ListenableWorker.Result = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        TestListenableWorkerBuilder<CaptureWorker>(ctx).build().doWork()
    }

    @Test
    fun retriesWhileNotesRemain() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<TestCaptureApp>()
        app.queue.add("hi", java.time.OffsetDateTime.now(), "en")
        assertEquals(ListenableWorker.Result.retry(), run())
    }

    @Test
    fun succeedsWhenQueueEmpty() {
        assertEquals(ListenableWorker.Result.success(), run())
    }
}
