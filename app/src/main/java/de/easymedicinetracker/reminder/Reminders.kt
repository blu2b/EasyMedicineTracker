package de.easymedicinetracker.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import de.easymedicinetracker.MainActivity
import de.easymedicinetracker.R
import de.easymedicinetracker.container
import de.easymedicinetracker.data.MedDao
import de.easymedicinetracker.data.Settings
import de.easymedicinetracker.data.Slot
import de.easymedicinetracker.data.Snapshot
import de.easymedicinetracker.logic.Due
import de.easymedicinetracker.logic.Schedule
import de.easymedicinetracker.logic.Texts
import de.easymedicinetracker.widget.MedWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

private const val CHANNEL = "reminders"
private const val SNOOZE_MINUTES = 30L

/** Es ist immer nur der nächste Wecker gestellt; beim Auslösen und nach jeder Änderung wird neu gerechnet. */
class Reminders(private val context: Context, private val dao: MedDao, private val settings: Settings) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val mutex = Mutex()

    init {
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, "Erinnerungen", NotificationManager.IMPORTANCE_HIGH).apply { description = "Fällige Medikamente" },
        )
    }

    /** Zeigt fällige Erinnerungen, räumt erledigte weg und stellt den nächsten Wecker. Nie auf dem Haupt-Thread, sonst hält er die Sperre, während er selbst wartet. */
    suspend fun refresh() = withContext(Dispatchers.Default) { mutex.withLock { refreshLocked() } }

    private suspend fun refreshLocked() {
        val s = dao.snapshot()
        val now = LocalDateTime.now()
        val last = settings.data.value.lastReminderCheck
        // Uhr zurückgestellt: nicht auf den alten Zeitpunkt warten.
        val from = if (last == null || last > now) now else last
        clearDone(s)
        Schedule.remindersDue(s, from, now).forEach { show(s, it) }
        settings.update { it.copy(lastReminderCheck = now) }
        val pi = PendingIntent.getBroadcast(context, 0, intent(ACTION_ALARM), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        when (val next = Schedule.nextReminder(s, now)) {
            null -> alarms.cancel(pi)
            else -> setAlarm(next, pi)
        }
    }

    suspend fun showAgain(key: DueKey) = mutex.withLock {
        val s = dao.snapshot()
        key.find(s)?.takeIf { Schedule.intakeFor(it, s.intakes) == null }?.let { show(s, it) }
    }

    fun snooze(key: DueKey) {
        notifications.cancel(key.tag, 0)
        setAlarm(LocalDateTime.now().plusMinutes(SNOOZE_MINUTES), pending(ACTION_AGAIN, key))
    }

    private fun setAlarm(at: LocalDateTime, pi: PendingIntent) {
        val millis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (alarms.canScheduleExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
    }

    private fun clearDone(s: Snapshot) {
        notifications.activeNotifications.forEach { n ->
            val key = n.tag?.let(DueKey::parse) ?: return@forEach
            val due = key.find(s)
            if (due == null || Schedule.intakeFor(due, s.intakes) != null) notifications.cancel(n.tag, n.id)
        }
    }

    private fun show(s: Snapshot, due: Due) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val med = s.medicines.firstOrNull { it.id == due.plan.medicineId } ?: return
        val key = DueKey(due.plan.id, due.slot, due.date)
        fun builder() = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_stat_pill)
        val open = PendingIntent.getActivity(
            context, 0,
            MainActivity.openMedicine(context, med.id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        notifications.notify(
            key.tag, 0,
            builder().setContentTitle(med.name)
                .setContentText("${due.slot.label}, ${Texts.time(due.slotTime.time)}: ${Texts.dose(due.plan)}")
                .setContentIntent(open).setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                // Auf dem Sperrbildschirm nicht verraten, welches Medikament es ist.
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(builder().setContentTitle("Medikation fällig").build())
                .addAction(0, "Jetzt erfassen", pending(ACTION_TAKE, key))
                .addAction(0, "In $SNOOZE_MINUTES Min.", pending(ACTION_SNOOZE, key))
                .build(),
        )
    }

    private fun intent(action: String) = Intent(context, ReminderReceiver::class.java).setAction(action)

    private fun pending(action: String, key: DueKey) = PendingIntent.getBroadcast(
        context, 0, intent(action).setData("due:${key.tag}".toUri()), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        const val ACTION_ALARM = "de.easymedicinetracker.ALARM"
        const val ACTION_AGAIN = "de.easymedicinetracker.AGAIN"
        const val ACTION_TAKE = "de.easymedicinetracker.TAKE"
        const val ACTION_SNOOZE = "de.easymedicinetracker.SNOOZE"
    }
}

/** Planzeit an einem Tag als Text, z. B. für die Mitteilung. */
data class DueKey(val planId: Long, val slot: Slot, val date: LocalDate) {
    val tag get() = "$planId/${slot.name}/$date"

    fun find(s: Snapshot): Due? {
        val plan = s.plans.firstOrNull { it.id == planId } ?: return null
        return plan.times.firstOrNull { it.slot == slot }?.let { Due(plan, it, date) }
    }

    companion object {
        fun parse(tag: String): DueKey? = runCatching {
            val (p, s, d) = tag.split('/')
            DueKey(p.toLong(), Slot.valueOf(s), LocalDate.parse(d))
        }.getOrNull()
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val c = context.container
        val key = intent.data?.schemeSpecificPart?.let(DueKey::parse)
        val result = goAsync()
        c.scope.launch {
            try {
                when (intent.action) {
                    Reminders.ACTION_ALARM -> c.reminders.refresh()
                    Reminders.ACTION_AGAIN -> key?.let { c.reminders.showAgain(it) }
                    Reminders.ACTION_SNOOZE -> key?.let { c.reminders.snooze(it) }
                    Reminders.ACTION_TAKE -> key?.find(c.repository.current())?.let { c.repository.take(it.plan.medicineId, due = it) }
                }
            } finally {
                result.finish()
            }
        }
    }
}

/** Nach Neustart, Update oder Zeitumstellung sind Wecker weg oder falsch gestellt. */
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        context.container.scope.launch {
            try {
                context.container.reminders.refresh()
                MedWidget.refresh(context)
            } finally { result.finish() }
        }
    }
}
