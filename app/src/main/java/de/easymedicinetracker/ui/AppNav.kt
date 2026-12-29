package de.easymedicinetracker.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.launch

private const val HOME = "home"
private const val HISTORY = "history"
private const val BACKUP = "backup"
private const val DETAIL = "detail/{id}"
private const val EDIT = "edit"

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab(HOME, "Medikamente", Icons.Outlined.Medication),
    Tab(HISTORY, "Verlauf", Icons.AutoMirrored.Outlined.List),
    Tab(BACKUP, "Backup", Icons.Outlined.CloudUpload),
)

@Composable
fun AppNav(vm: AppViewModel, openMedicine: Long?, onOpened: () -> Unit) {
    val data by vm.data.collectAsState()
    val s = data
    if (s == null) { Box(Modifier.fillMaxSize().background(Med.c.bg)); return }
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val route = nav.currentBackStackEntryAsState().value?.destination?.route ?: HOME

    LaunchedEffect(Unit) {
        vm.messages.collect { m ->
            // Nicht warten: eine neue Meldung ersetzt die alte sofort.
            snackbar.currentSnackbarData?.dismiss()
            launch {
                val r = snackbar.showSnackbar(m.text, if (m.undo != null) "Rückgängig" else null, duration = if (m.undo != null) SnackbarDuration.Long else SnackbarDuration.Short)
                if (r == SnackbarResult.ActionPerformed) m.undo?.invoke()
            }
        }
    }
    LaunchedEffect(openMedicine) {
        if (openMedicine != null) { nav.navigate("detail/$openMedicine") { popUpTo(HOME) }; onOpened() }
    }
    AskForNotifications(s.plans.any { it.remind && !it.asNeeded })

    Column(Modifier.fillMaxSize().background(Med.c.bg)) {
        Box(Modifier.weight(1f)) {
            NavHost(nav, HOME, Modifier.fillMaxSize().statusBarsPadding().then(if (route == EDIT) Modifier.navigationBarsPadding().imePadding() else Modifier)) {
                composable(HOME) {
                    val restore = rememberRestoreLauncher(vm)
                    HomeScreen(vm, s, { nav.navigate("detail/$it") }, { vm.startDraft(null); nav.navigate(EDIT) }, restore)
                }
                composable(DETAIL, listOf(navArgument("id") { type = NavType.LongType })) { e ->
                    val m = s.medicines.firstOrNull { it.id == e.arguments?.getLong("id") }
                    if (m == null) LaunchedEffect(Unit) { nav.popBackStack(HOME, false) }
                    else DetailScreen(vm, s, m, { nav.popBackStack(HOME, false) }) { vm.startDraft(m.id); nav.navigate(EDIT) }
                }
                composable(EDIT) {
                    val d = vm.draft
                    // Nach einem Neustart des Prozesses gibt es keinen Entwurf mehr.
                    if (d == null) LaunchedEffect(Unit) { nav.popBackStack(HOME, false) }
                    else EditScreen(vm, d, { nav.popBackStack() }) { nav.popBackStack(HOME, false) }
                }
                composable(HISTORY) { HistoryScreen(vm, s) }
                composable(BACKUP) { BackupScreen(vm) }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = if (route == HOME) 72.dp else 4.dp)) {
                Snackbar(it, shape = RoundedCornerShape(16.dp), containerColor = Color(0xFF27282C), contentColor = Color.White, actionColor = Color(0xFF9BD3D6))
            }
        }
        if (route != EDIT) NavigationBar(containerColor = Med.c.card) {
            tabs.forEach { t ->
                NavigationBarItem(
                    selected = t.route == route || (t.route == HOME && route == DETAIL),
                    onClick = {
                        if (t.route == HOME) nav.popBackStack(HOME, false)
                        else nav.navigate(t.route) { popUpTo(HOME); launchSingleTop = true }
                    },
                    icon = { Icon(t.icon, null) }, label = { Text(t.label) },
                )
            }
        }
    }

    vm.sheet?.let { d -> s.medicines.firstOrNull { it.id == d.intake.medicineId }?.let { IntakeSheet(vm, d, it) } }
    vm.pendingRestore?.let { (_, b) ->
        ConfirmDialog(
            "Backup wiederherstellen?",
            "${b.medicines.size} Medikamente und ${b.intakes.size} Einnahmen aus der Datei ersetzen alles, was jetzt in der App steht.",
            "Ersetzen", vm::cancelRestore,
        ) { vm.confirmRestore() }
    }
}

/** Erst fragen, wenn es tatsächlich einen Plan mit Erinnerung gibt. */
@Composable
private fun AskForNotifications(needed: Boolean) {
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(needed) {
        if (needed && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
