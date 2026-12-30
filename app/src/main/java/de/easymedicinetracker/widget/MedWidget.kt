package de.easymedicinetracker.widget

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import de.easymedicinetracker.MainActivity
import de.easymedicinetracker.R
import de.easymedicinetracker.container
import de.easymedicinetracker.data.Intake
import de.easymedicinetracker.data.Medicine
import de.easymedicinetracker.data.Snapshot
import de.easymedicinetracker.logic.Texts
import de.easymedicinetracker.logic.status
import de.easymedicinetracker.ui.Dark
import de.easymedicinetracker.ui.Light
import de.easymedicinetracker.ui.MedColors
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.util.concurrent.TimeUnit

private const val UNDO_SECONDS = 60L
private val MEDICINE = ActionParameters.Key<Long>("medicine")
private val INTAKE = ActionParameters.Key<Long>("intake")

private fun color(pick: (MedColors) -> Color): ColorProvider = ColorProvider(day = pick(Light), night = pick(Dark))

/** Alle Medikamente mit dem Kreis zum Abhaken, in derselben Reihenfolge wie in der App. */
class MedWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val c = context.container
        val first = c.repository.current()
        provideContent {
            // In der Komposition beobachten: Eine laufende Widget-Sitzung lädt oben nicht noch einmal.
            val s by c.repository.snapshot.collectAsState(first)
            val settings by c.settings.data.collectAsState()
            Content(s, s.intakes.firstOrNull { it.id == settings.widgetUndo })
        }
    }

    companion object {
        suspend fun refresh(context: Context) { runCatching { MedWidget().updateAll(context) } }
    }
}

@Composable
private fun Content(s: Snapshot, undo: Intake?) {
    val context = LocalContext.current
    Box(GlanceModifier.fillMaxSize().shape(R.drawable.widget_panel, color { it.bg }).cornerRadius(24.dp).padding(horizontal = 8.dp, vertical = 6.dp), Alignment.Center) {
        if (s.medicines.isEmpty()) Text(
            "Lege in der App dein erstes Medikament an",
            GlanceModifier.fillMaxWidth().padding(8.dp).clickable(actionStartActivity(MainActivity.open(context))),
            TextStyle(color { it.fg }, 15.sp),
        ) else LazyColumn(GlanceModifier.fillMaxSize()) {
            items(s.medicines, { it.id }) { m -> MedicineRow(s, m, undo?.takeIf { it.medicineId == m.id }) }
        }
    }
}

@Composable
private fun MedicineRow(s: Snapshot, m: Medicine, undo: Intake?) {
    val context = LocalContext.current
    val (text, done) = status(s, m, LocalDate.now())
    val open = actionStartActivity(MainActivity.openMedicine(context, m.id))
    Row(GlanceModifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(GlanceModifier.defaultWeight().clickable(open), verticalAlignment = Alignment.CenterVertically) {
            // Im schmalen Widget ist der Name wichtiger als das Foto.
            if (LocalSize.current.width >= 220.dp) {
                Photo(m.photo, 44.dp)
                Spacer(GlanceModifier.width(12.dp))
            }
            Column(GlanceModifier.defaultWeight()) {
                Text(m.name, maxLines = 1, style = TextStyle(color { it.fg }, 16.sp, FontWeight.Medium))
                Text(
                    if (undo != null) "Erfasst um ${Texts.time(undo.takenAt)}" else text, maxLines = 1,
                    style = TextStyle(if (undo != null || done) color { it.okFg } else color { it.muted }, 13.sp),
                )
            }
        }
        Spacer(GlanceModifier.width(8.dp))
        when {
            undo != null -> Circle(R.drawable.ic_undo, "${m.name}: Rückgängig", filled = false, border = false, actionRunCallback<UndoAction>(actionParametersOf(INTAKE to undo.id)))
            // Schon erledigt: Eine zusätzliche Einnahme gibt es nur bewusst in der App.
            done -> Circle(R.drawable.ic_check, "${m.name}: heute erledigt, öffnen", filled = true, border = true, open)
            else -> Circle(R.drawable.ic_check, "${m.name} jetzt erfassen", filled = false, border = true, actionRunCallback<TakeAction>(actionParametersOf(MEDICINE to m.id)))
        }
    }
}

@Composable
private fun Circle(icon: Int, label: String, filled: Boolean, border: Boolean, action: Action) {
    val inner = if (filled) color { it.accent } else if (border) color { it.card } else color { it.tint }
    Box(
        GlanceModifier.size(48.dp).shape(R.drawable.widget_circle, inner).cornerRadius(24.dp).clickable(action).semantics { contentDescription = label },
        Alignment.Center,
    ) {
        if (border) Image(ImageProvider(R.drawable.widget_ring), null, GlanceModifier.fillMaxSize(), colorFilter = ColorFilter.tint(color { it.accent }))
        Image(ImageProvider(icon), null, GlanceModifier.size(24.dp), colorFilter = ColorFilter.tint(if (filled) color { it.onAccent } else color { it.accent }))
    }
}

/** Runde Formen als eigene Zeichnung statt nur durch Beschneiden mit cornerRadius (das bleibt für Tipp-Effekt und Fotos). */
private fun GlanceModifier.shape(drawable: Int, color: ColorProvider) = background(ImageProvider(drawable), ContentScale.FillBounds, ColorFilter.tint(color))

@Composable
private fun Photo(name: String?, size: Dp) {
    val photos = LocalContext.current.container.photos
    val image by produceState<Bitmap?>(null, name) { value = name?.let { photos.load(it, 132) } }
    Box(GlanceModifier.size(size).shape(R.drawable.widget_tile, color { it.tint }).cornerRadius(12.dp), Alignment.Center) {
        val b = image
        if (b != null) Image(ImageProvider(b), null, GlanceModifier.fillMaxSize().cornerRadius(12.dp), ContentScale.Crop)
        else Image(ImageProvider(R.drawable.ic_stat_pill), null, GlanceModifier.size(24.dp), colorFilter = ColorFilter.tint(color { it.accent }))
    }
}

private val actionMutex = Mutex()

class TakeAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) = actionMutex.withLock {
        val c = context.container
        val id = parameters[MEDICINE] ?: return@withLock
        // Doppeltipp, bevor das Widget neu gezeichnet ist: nur einmal erfassen.
        val undo = c.settings.data.value.widgetUndo
        if (undo != null && c.repository.current().intakes.any { it.id == undo && it.medicineId == id }) return@withLock
        val i = c.repository.take(id) ?: return@withLock
        c.settings.update { it.copy(widgetUndo = i.id) }
        MedWidget.refresh(context)
        WorkManager.getInstance(context).enqueueUniqueWork(
            "widget-undo", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<UndoExpiredWorker>().setInitialDelay(UNDO_SECONDS, TimeUnit.SECONDS).setInputData(workDataOf("intake" to i.id)).build(),
        )
        Unit
    }
}

class UndoAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) = actionMutex.withLock {
        val c = context.container
        val id = parameters[INTAKE] ?: return@withLock
        // Ist die Frist abgelaufen, das Widget aber noch nicht neu gezeichnet, nichts mehr löschen.
        if (c.settings.data.value.widgetUndo != id) return@withLock
        c.settings.update { it.copy(widgetUndo = null) }
        c.repository.deleteIntake(id)
    }
}

/** Nach einer Minute wird aus „Rückgängig“ wieder der normale Kreis. */
class UndoExpiredWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        applicationContext.container.settings.update { if (it.widgetUndo == inputData.getLong("intake", 0)) it.copy(widgetUndo = null) else it }
        MedWidget.refresh(applicationContext)
        return Result.success()
    }
}

class MedWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MedWidget()
}
