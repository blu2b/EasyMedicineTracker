package de.easymedicinetracker

import androidx.work.Configuration
import androidx.work.WorkManager
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class RemindersTest {
    /** Beim App-Start läuft refresh() vom Haupt-Thread aus. Es darf ihn nicht brauchen, um die Sperre freizugeben. */
    @Test fun `refresh haelt die Sperre nicht auf dem Haupt-Thread`() {
        val app = RuntimeEnvironment.getApplication()
        if (!WorkManager.isInitialized()) WorkManager.initialize(app, Configuration.Builder().build())
        val reminders = app.container.reminders
        MainScope().launch(start = CoroutineStart.UNDISPATCHED) { reminders.refresh() }
        runBlocking { withTimeout(10_000) { reminders.refresh() } }
    }
}
