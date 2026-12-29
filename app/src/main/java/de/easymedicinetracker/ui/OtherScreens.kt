package de.easymedicinetracker.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.easymedicinetracker.data.Snapshot
import de.easymedicinetracker.logic.Texts

@Composable
fun HistoryScreen(vm: AppViewModel, s: Snapshot) {
    val today = rememberNow().toLocalDate()
    var filter by rememberSaveable { mutableStateOf<Long?>(null) }
    val selected = filter?.takeIf { id -> s.medicines.any { it.id == id } }
    val medicines = remember(s) { s.medicines.associateBy { it.id } }
    val days = remember(s, selected) { s.intakes.filter { selected == null || it.medicineId == selected }.groupBy { it.takenAt.toLocalDate() }.toList() }
    Column(Modifier.fillMaxSize().padding(top = 12.dp)) {
        Box(Modifier.padding(horizontal = 18.dp)) { Header("Verlauf") }
        if (s.medicines.size > 1) LazyRow(contentPadding = PaddingValues(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { FilterChip(selected == null, { filter = null }, { Text("Alle") }) }
            items(s.medicines, key = { it.id }) { m -> FilterChip(selected == m.id, { filter = m.id }, { Text(m.name) }) }
        }
        if (days.isEmpty()) Box(Modifier.fillMaxSize().padding(32.dp), Alignment.Center) { Text("Noch keine Einnahme erfasst", color = Med.c.muted, fontSize = 16.sp) }
        else LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(days, key = { it.first.toString() }) { (day, list) ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Section(Texts.relativeDay(day, today))
                    MedCard {
                        list.forEachIndexed { index, i ->
                            if (index > 0) Line()
                            val m = medicines[i.medicineId]
                            Row(Modifier.fillMaxWidth().clickable(onClickLabel = "bearbeiten") { vm.openSheet(i) }.padding(12.dp, 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                                MedPhoto(vm.photos, m?.photo, 44.dp, 12.dp)
                                Column(Modifier.weight(1f)) {
                                    Text(m?.name.orEmpty(), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                    val sub = listOf(i.slot?.label.orEmpty(), Texts.dose(i.amount, i.unit, i.hint), i.note).filter { it.isNotBlank() }.joinToString(" · ")
                                    if (sub.isNotEmpty()) Text(sub, fontSize = 13.sp, color = Med.c.muted)
                                }
                                Text(Texts.time(i.takenAt), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }
}

fun targetName(uri: Uri): String = when (uri.authority) {
    "com.google.android.apps.docs.storage" -> "Google Drive"
    "com.android.externalstorage.documents", "com.android.providers.downloads.documents", "com.android.providers.media.documents" -> "Nur auf diesem Gerät"
    else -> "Anderer Speicherort"
}

@Composable
fun BackupScreen(vm: AppViewModel) {
    val st by vm.settings.collectAsState()
    val today = rememberNow().toLocalDate()
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { if (it != null) vm.setBackupTarget(it) }
    val open = rememberRestoreLauncher(vm)
    val uri = st.backupUri
    val last = st.lastBackup?.let { "${Texts.relativeDay(it.toLocalDate(), today)}, ${Texts.time(it)}" }
    fun choose() = create.launch("EasyMedicineTracker-Backup.csv")

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(top = 12.dp, bottom = 96.dp), Arrangement.spacedBy(12.dp)) {
        Header("Backup")
        MedCard(padding = 18.dp) {
            val ok = uri != null && st.backupError == null && last != null
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(if (ok) Med.c.okBg else Med.c.warnBg), Alignment.Center) {
                    Icon(if (ok) Icons.Outlined.Check else Icons.Outlined.CloudOff, null, tint = if (ok) Med.c.okFg else Med.c.warnFg)
                }
                Column(Modifier.weight(1f)) {
                    Text(when { uri == null -> "Noch kein Backup"; st.backupError != null -> "Backup fehlgeschlagen"; last == null -> "Noch nicht gesichert"; else -> "Gesichert" }, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        when {
                            uri == null -> "Lege einmal eine Datei in Google Drive an. Danach sichert die App von selbst dorthin."
                            st.backupError != null -> st.backupError + (last?.let { " Zuletzt gesichert: $it." } ?: "")
                            else -> last ?: "Tippe auf „Jetzt sichern“."
                        },
                        fontSize = 14.sp, color = Med.c.muted,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            if (uri == null) BigButton("Datei in Google Drive anlegen", icon = Icons.Outlined.CloudUpload) { choose() }
            else BigButton(if (vm.backingUp) "Sichere …" else "Jetzt sichern", icon = Icons.Outlined.CloudUpload, enabled = !vm.backingUp) { vm.backupNow() }
        }
        if (uri == null) Text("Tippe in der Dateiauswahl oben links auf das Menü und wähle dort „Drive“.", Modifier.padding(horizontal = 4.dp), fontSize = 13.sp, color = Med.c.muted)
        else {
            Section("Einstellungen")
            MedCard {
                Row(Modifier.toggleable(st.autoBackup, role = Role.Switch) { vm.setAutoBackup(it) }.padding(16.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Automatisch sichern", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text("Nach jeder Änderung", fontSize = 13.sp, color = Med.c.muted)
                    }
                    Switch(st.autoBackup, null)
                }
                Line()
                Row(Modifier.fillMaxWidth().clickable { choose() }.heightIn(min = 52.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    Text("Ziel", fontSize = 15.sp)
                    Text(targetName(uri), Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text("Ändern", color = Med.c.accent, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Section("Daten zurückholen")
        BigButton("Aus CSV wiederherstellen", icon = Icons.Outlined.SettingsBackupRestore, primary = false, onClick = open)
        Text("Die CSV-Datei lässt sich in Google Tabellen oder Excel öffnen. Fotos sind nicht enthalten und bleiben nur auf diesem Gerät.", Modifier.padding(horizontal = 4.dp), fontSize = 13.sp, color = Med.c.muted)
    }
}

/** Drive meldet CSV-Dateien je nach Herkunft mit unterschiedlichen Typen, deshalb keine Einschränkung. */
@Composable
fun rememberRestoreLauncher(vm: AppViewModel): () -> Unit {
    val l = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) vm.readBackup(it) }
    return { l.launch(arrayOf("*/*")) }
}
