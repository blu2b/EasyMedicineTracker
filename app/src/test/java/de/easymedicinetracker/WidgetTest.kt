package de.easymedicinetracker

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.appwidget.AppWidgetHostView
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.action.actionParametersOf
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.compose
import androidx.work.Configuration
import androidx.work.WorkManager
import de.easymedicinetracker.data.*
import de.easymedicinetracker.widget.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [37], qualifiers = "de-w390dp-h844dp-xhdpi")
class WidgetTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val c get() = app.container
    private val glanceId = object : GlanceId {}
    private fun take(id: Long) = runBlocking { TakeAction().onAction(app, glanceId, actionParametersOf(ActionParameters.Key<Long>("medicine") to id)) }
    private fun undo(id: Long) = runBlocking { UndoAction().onAction(app, glanceId, actionParametersOf(ActionParameters.Key<Long>("intake") to id)) }
    private fun intakes() = runBlocking { c.repository.current().intakes }

    @Before fun initWork() { if (!WorkManager.isInitialized()) WorkManager.initialize(app, Configuration.Builder().build()) }

    @OptIn(ExperimentalGlanceRemoteViewsApi::class)
    private fun shot(name: String, rows: Int = 3, w: Int = 350, h: Int = 190) {
        val views = runBlocking { MedWidget().compose(app, size = DpSize(w.dp, h.dp)) }
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val host = AppWidgetHostView(activity)
        activity.setContentView(host)
        val view = views.apply(activity, host).also(host::addView)
        repeat(4) {
            host.measure(View.MeasureSpec.makeMeasureSpec(w * 2, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h * 2, View.MeasureSpec.EXACTLY))
            host.layout(0, 0, w * 2, h * 2)
            shadowOf(android.os.Looper.getMainLooper()).idle()
        }
        fun lists(v: View): List<AbsListView> = if (v is AbsListView) listOf(v) else if (v is ViewGroup) (0 until v.childCount).flatMap { lists(v.getChildAt(it)) } else emptyList()
        assertEquals(rows, lists(view).sumOf { it.childCount })
        val b = Bitmap.createBitmap(w * 2, h * 2, Bitmap.Config.ARGB_8888)
        host.draw(Canvas(b))
        File("build/screens/$name.png").apply { parentFile!!.mkdirs() }.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun `erfassen, Doppeltipp, rueckgaengig`() {
        shot("w1-leer", rows = 0, h = 90)
        val now = LocalTime.now().withSecond(0).withNano(0)
        val (spray, vit, ibu) = runBlocking {
            listOf(
                c.repository.saveMedicine(Medicine(name = "Nasenspray"), listOf(Plan(times = listOf(SlotTime(Slot.EVENING, now)), amount = 2.0, unit = "Sprühstoß"))),
                c.repository.saveMedicine(Medicine(name = "Vitamin D3"), listOf(Plan(times = listOf(SlotTime(Slot.MORNING, now))))),
                c.repository.saveMedicine(Medicine(name = "Ibuprofen 400 mg"), listOf(Plan())),
            )
        }
        take(vit); shot("w2-offen")
        take(spray); take(spray)
        assertEquals(listOf(spray, vit).sorted(), intakes().map { it.medicineId }.sorted())
        val i = intakes().first { it.medicineId == spray }
        assertEquals(Slot.EVENING, i.slot); assertEquals(2.0, i.amount!!, 0.0)
        shot("w3-erfasst"); shot("w4-schmal", w = 170, h = 190)

        undo(intakes().first { it.medicineId == vit }.id)
        assertEquals("abgelaufenes Rückgängig löscht nichts", 2, intakes().size)
        undo(i.id)
        assertEquals(listOf(vit), intakes().map { it.medicineId })
        assertNull(c.settings.data.value.widgetUndo)
        take(ibu); assertEquals(2, intakes().size)
    }
}
