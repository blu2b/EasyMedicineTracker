package de.easymedicinetracker

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Looper
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.drawToBitmap
import androidx.work.Configuration
import androidx.work.WorkManager
import de.easymedicinetracker.backup.Csv
import de.easymedicinetracker.data.*
import de.easymedicinetracker.reminder.Reminders
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.time.LocalDateTime
import java.time.LocalTime

/** Klickt sich durch die echte App. Bilder landen in app/build/screens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [37], qualifiers = "de-w390dp-h844dp-xhdpi")
class AppFlowTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val app get() = RuntimeEnvironment.getApplication()
    private val c get() = app.container

    @Before fun initWork() { if (!WorkManager.isInitialized()) WorkManager.initialize(app, Configuration.Builder().build()) }

    private fun shot(name: String) = save(name) { ui.onAllNodes(isRoot())[0].captureToImage().asAndroidBitmap() }
    private fun shotDialog(name: String) = save(name) { ui.runOnUiThread { ShadowDialog.getLatestDialog().window!!.decorView.drawToBitmap() } }
    private fun save(name: String, image: () -> Bitmap) {
        ui.waitForIdle()
        val f = File("build/screens/$name.png").apply { parentFile!!.mkdirs() }
        f.outputStream().use { image().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun waitText(t: String) = ui.waitUntil(10_000) { ui.onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun waitFor(done: () -> Boolean) = ui.waitUntil(10_000) { shadowOf(Looper.getMainLooper()).idle(); done() }
    private fun snapshot() = runBlocking { c.repository.current() }

    @Test fun `anlegen, erfassen, rueckgaengig, Verlauf`() {
        waitText("Noch kein Medikament"); shot("1-leer")
        ui.onNodeWithText("Neues Medikament").performClick()
        ui.onNodeWithText("Medikament speichern").assertIsNotEnabled()
        ui.onNodeWithText("Name in der App").performTextInput("Nasenspray")
        ui.onNodeWithText("Genaues Produkt").performTextInput("Mometason 50 µg")
        ui.onNodeWithText("Plan hinzufügen").performScrollTo().performClick()
        ui.onNodeWithText("Abends").performClick()
        ui.onNodeWithContentDescription("Mehr").performScrollTo().performClick()
        ui.onNodeWithText("Einheit").performScrollTo().performClick()
        ui.onNodeWithText("Sprühstöße").performClick()
        ui.onNodeWithText("Hinweis (optional)", substring = true).performScrollTo().performTextInput("pro Nasenloch")
        shot("2-plan")
        ui.onNodeWithText("Morgens und abends: 2 Sprühstöße pro Nasenloch").assertExists()
        ui.onNodeWithText("Plan übernehmen").performClick(); shot("3-neu")
        ui.onNodeWithText("Medikament speichern").performClick()
        waitText("Heute 0 von 2"); shot("4-start")

        ui.onNodeWithContentDescription("Nasenspray jetzt erfassen").performClick()
        waitText("Rückgängig"); shot("5-schnell")
        val i = snapshot().intakes.single()
        assertEquals(2.0, i.amount!!, 0.0); assertEquals("pro Nasenloch", i.hint)
        ui.onNodeWithText("Rückgängig").performClick()
        waitFor { snapshot().intakes.isEmpty() }

        ui.onNodeWithText("Morgens und abends").performClick()
        waitText("Medikation jetzt"); shot("6-auswahl")
        ui.onNodeWithText("Morgens").performClick()
        waitFor { snapshot().intakes.singleOrNull()?.slot == Slot.MORNING }
        ui.onNodeWithText("Anderer Zeitpunkt").performScrollTo().performClick()
        waitText("Medikation speichern"); shotDialog("7-zeitpunkt")
        ui.onNodeWithText("Medikation speichern").performClick()
        waitFor { snapshot().intakes.size == 2 }

        ui.onNodeWithText("Verlauf").performClick(); waitText("Heute"); shot("8-verlauf")
        ui.onNodeWithText("Backup").performClick(); waitText("Noch kein Backup"); shot("9-backup")
    }

    @Test fun `Medikament ohne Plan anlegen und erfassen`() {
        waitText("Noch kein Medikament")
        ui.onNodeWithText("Neues Medikament").performClick()
        ui.onNodeWithText("Name in der App").performTextInput("Creme")
        ui.onNodeWithText("Ohne Plan erfasst du einfach", substring = true).performScrollTo(); shot("10-ohne-plan")
        ui.onNodeWithText("Medikament speichern").performClick()
        waitText("Noch nichts erfasst"); ui.onNodeWithText("Bei Bedarf").assertExists()
        ui.onNodeWithContentDescription("Creme jetzt erfassen").performClick()
        waitText("Zuletzt heute")
        snapshot().intakes.single().let { assertNull(it.amount); assertNull(it.slot) }
        val id = snapshot().medicines.single().id
        runBlocking { c.repository.saveIntake(snapshot().intakes.single().copy(takenAt = LocalDateTime.now().minusDays(5).withSecond(0).withNano(0))) }
        waitText("Zuletzt vor 5 Tagen"); shot("11-start-ohne-plan")
        // Kein Tagesziel: Der Kreis bleibt offen und erfasst ohne Rückfrage.
        ui.onNodeWithContentDescription("Creme jetzt erfassen").performClick()
        waitFor { snapshot().intakesOf(id).size == 2 }
    }

    @Test fun `nach Erledigt fragt der Haken nach`() {
        val now = LocalTime.now().withSecond(0).withNano(0)
        runBlocking { c.repository.saveMedicine(Medicine(name = "Vitamin D3"), listOf(Plan(times = listOf(SlotTime(Slot.MORNING, now))))) }
        waitFor { ui.onAllNodesWithContentDescription("Vitamin D3 jetzt erfassen").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithContentDescription("Vitamin D3 jetzt erfassen").performClick()
        waitText("Heute erledigt"); shot("5b-erledigt")
        ui.onNodeWithContentDescription("Vitamin D3 zusätzlich erfassen").performClick()
        ui.onNodeWithText("Abbrechen").performClick()
        assertEquals(1, snapshot().intakes.size)
        ui.onNodeWithContentDescription("Vitamin D3 zusätzlich erfassen").performClick()
        ui.onNode(hasText("Zusätzlich erfassen") and hasClickAction()).performClick()
        waitFor { snapshot().intakes.size == 2 }
    }

    @Test fun `Erinnerung zeigen und direkt erfassen`() = runBlocking {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        // Planzeit liegt eine Minute zurück, die letzte Prüfung davor.
        val time = now.minusMinutes(1).takeIf { it.toLocalDate() == today }?.toLocalTime()?.withSecond(0)?.withNano(0) ?: LocalTime.MIDNIGHT
        val id = c.repository.saveMedicine(Medicine(name = "Testmittel"), listOf(Plan(times = listOf(SlotTime(Slot.MORNING, time)), activeFrom = now.minusDays(1))))
        c.settings.update { it.copy(lastReminderCheck = now.minusMinutes(5)) }
        c.reminders.refresh()
        val nm = app.getSystemService(NotificationManager::class.java)
        val n = nm.activeNotifications.single()
        assertEquals("Medikation fällig", n.notification.publicVersion.extras.getString("android.title"))
        assertNotNull(shadowOf(app.getSystemService(AlarmManager::class.java)).peekNextScheduledAlarm())

        app.sendBroadcast(shadowOf(n.notification.actions[0].actionIntent).savedIntent)
        waitFor { snapshot().intakes.size == 1 }
        assertEquals(id, snapshot().intakes.single().medicineId)
        waitFor { nm.activeNotifications.isEmpty() }
        // Zweites Antippen darf nicht doppelt erfassen.
        assertEquals(Reminders.ACTION_TAKE, shadowOf(n.notification.actions[0].actionIntent).savedIntent.action)
        val due = de.easymedicinetracker.reminder.DueKey.parse(n.tag)!!.find(snapshot())
        assertNull(c.repository.take(id, due = due))
    }

    @Test fun `Backup schreiben und zurueckholen`() = runBlocking {
        val id = c.repository.saveMedicine(Medicine(name = "Vitamin D3"), listOf(Plan()))
        c.repository.take(id)
        val before = c.repository.current()
        val out = java.io.ByteArrayOutputStream()
        val uri = Uri.parse("content://com.google.android.apps.docs.storage/document/1")
        shadowOf(app.contentResolver).registerOutputStream(uri, out)
        c.settings.update { it.copy(backupUri = uri) }
        assertTrue(c.backup.run())
        assertNull(c.settings.data.value.backupError); assertNotNull(c.settings.data.value.lastBackup)
        c.repository.deleteMedicine(id)
        assertTrue(c.repository.current().isEmpty)
        c.repository.restore(Csv.parse(out.toString("UTF-8"), before.plans.single().activeFrom))
        assertEquals(before, c.repository.snapshot.first())
    }

    @Test fun `Foto wird unter 500 KB gespeichert`() = runBlocking {
        val r = java.util.Random(1)
        val big = Bitmap.createBitmap(IntArray(2400 * 1800) { r.nextInt() or (0xFF shl 24) }, 2400, 1800, Bitmap.Config.ARGB_8888)
        val src = c.photos.cameraFile()
        src.outputStream().use { big.compress(Bitmap.CompressFormat.JPEG, 100, it) }
        val name = c.photos.import(Uri.fromFile(src))
        val size = File(app.filesDir, "photos/$name").length()
        assertTrue("$size", size in 1 until 500_000)
        assertNotNull(c.photos.load(name, 480))
    }
}
