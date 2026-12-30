package de.easymedicinetracker

import android.app.Application
import android.content.Context
import de.easymedicinetracker.backup.Backup
import de.easymedicinetracker.data.MedDatabase
import de.easymedicinetracker.data.Photos
import de.easymedicinetracker.data.Repository
import de.easymedicinetracker.data.Settings
import de.easymedicinetracker.reminder.Reminders
import de.easymedicinetracker.widget.MedWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class AppContainer(context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val dao = MedDatabase.create(context).dao()
    val settings = Settings(context)
    val photos = Photos(context)
    val backup = Backup(context, dao, settings)
    val reminders = Reminders(context, dao, settings)
    val repository = Repository(dao, photos) {
        reminders.refresh()
        backup.requestAuto()
        MedWidget.refresh(context)
    }
}

class MedApp : Application() {
    val container by lazy { AppContainer(this) }
}

val Context.container: AppContainer get() = (applicationContext as MedApp).container
