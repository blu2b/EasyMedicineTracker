package de.easymedicinetracker

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import de.easymedicinetracker.ui.AppNav
import de.easymedicinetracker.ui.AppViewModel
import de.easymedicinetracker.ui.MedTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = AppViewModel(container) as T
        }
    }
    private var openMedicine by mutableStateOf<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handle(intent)
        setContent {
            MedTheme { AppNav(vm, openMedicine) { openMedicine = null } }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onStart() {
        super.onStart()
        lifecycleScope.launch { container.reminders.refresh() }
    }

    private fun handle(intent: Intent) {
        openMedicine = intent.getLongExtra(EXTRA_MEDICINE, -1).takeIf { it > 0 }
    }

    companion object {
        private const val EXTRA_MEDICINE = "medicine"

        fun open(context: Context): Intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        fun openMedicine(context: Context, id: Long): Intent = open(context)
            // Eigene Adresse je Medikament, sonst teilen sich die PendingIntents ein Ziel.
            .setData("medicine:$id".toUri()).putExtra(EXTRA_MEDICINE, id)
    }
}
