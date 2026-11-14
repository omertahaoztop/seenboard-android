package tr.omertahaoztop.focusdeck

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class AppIconTest {
    @Test
    fun launcherUsesTheAppIcon() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        assertEquals(R.mipmap.ic_launcher, app.applicationInfo.icon)
    }
}
