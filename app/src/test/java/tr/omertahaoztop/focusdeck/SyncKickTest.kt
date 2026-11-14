package tr.omertahaoztop.focusdeck

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tr.omertahaoztop.focusdeck.capture.CAPTURE_DRAIN_WORK
import tr.omertahaoztop.focusdeck.capture.enqueueCaptureDrain

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class SyncKickTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
    }

    private fun work(name: String): List<WorkInfo> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWork(name).get()

    @Test
    fun kickReplacesAWaitingDrainAndQueuesAReminderSync() {
        enqueueCaptureDrain(context)
        val waiting = work(CAPTURE_DRAIN_WORK).single().id
        kickSync(context)
        val drain = work(CAPTURE_DRAIN_WORK).single()
        assertNotEquals(waiting, drain.id)
        assertEquals(WorkInfo.State.ENQUEUED, drain.state)
        assertEquals(WorkInfo.State.ENQUEUED, work("reminder-sync-now").single().state)
    }

    @Test
    fun plainDrainKeepsTheWaitingOne() {
        enqueueCaptureDrain(context)
        val waiting = work(CAPTURE_DRAIN_WORK).single().id
        enqueueCaptureDrain(context)
        assertEquals(waiting, work(CAPTURE_DRAIN_WORK).single().id)
    }
}
