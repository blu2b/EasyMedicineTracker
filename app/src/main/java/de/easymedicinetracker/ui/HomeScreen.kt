package de.easymedicinetracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.easymedicinetracker.data.Medicine
import de.easymedicinetracker.data.Slot
import de.easymedicinetracker.data.Snapshot
import de.easymedicinetracker.logic.Schedule
import de.easymedicinetracker.logic.Texts
import java.time.LocalDate

/** Text und „erledigt“ für die Statusanzeige auf der Startseite. */
fun status(s: Snapshot, m: Medicine, today: LocalDate): Pair<String, Boolean> {
    val intakes = s.intakesOf(m.id)
    val dues = Schedule.dues(s.plansOf(m.id), today)
    if (dues.isEmpty()) {
        val last = intakes.maxByOrNull { it.takenAt } ?: return "Noch nichts erfasst" to false
        val day = if (last.takenAt.toLocalDate() == today) "heute" else Texts.shortDay(last.takenAt.toLocalDate())
        return "Zuletzt $day, ${Texts.time(last.takenAt)}" to false
    }
    val done = dues.count { Schedule.intakeFor(it, intakes) != null }
    return if (done == dues.size) "Heute erledigt" to true else "Heute $done von ${dues.size}" to false
}

@Composable
fun HomeScreen(vm: AppViewModel, s: Snapshot, onOpen: (Long) -> Unit, onNew: () -> Unit, onRestore: () -> Unit) {
    val today = rememberNow().toLocalDate()
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp).padding(top = 12.dp, bottom = 14.dp)) {
        Header("Medikamente", sub = Texts.day(today))
        if (s.medicines.isEmpty()) {
            Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                MedPhoto(vm.photos, null, 96.dp, 22.dp)
                Text("Noch kein Medikament angelegt", fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Text("Lege dein erstes Medikament mit Produkt, Foto und Medikationsplan an.", fontSize = 15.sp, color = Med.c.muted, textAlign = TextAlign.Center)
            }
        } else LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(s.medicines, key = { it.id }) { m -> MedicineCard(vm, s, m, today) { onOpen(m.id) } }
        }
        BigButton("Neues Medikament", icon = Icons.Outlined.Add, onClick = onNew)
        if (s.isEmpty) BigButton("Aus Backup wiederherstellen", Modifier.padding(top = 12.dp), primary = false, onClick = onRestore)
    }
}

@Composable
private fun MedicineCard(vm: AppViewModel, s: Snapshot, m: Medicine, today: LocalDate, onOpen: () -> Unit) {
    val (text, done) = status(s, m, today)
    val plans = s.plansOf(m.id)
    val shape = RoundedCornerShape(20.dp)
    var confirmExtra by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clip(shape).background(Med.c.card).border(1.dp, Med.c.line, shape).clickable(onClick = onOpen).padding(12.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        MedPhoto(vm.photos, m.photo, 76.dp, 14.dp)
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(m.name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(plans.joinToString(" · ") { Texts.times(it) }.ifEmpty { "Kein Plan" }, fontSize = 13.sp, color = Med.c.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            StatusPill(text, done)
        }
        // Offen: Kreis mit Rand. Gefüllt: für heute alles erledigt.
        val tap = { if (done) confirmExtra = true else { vm.take(m); Unit } }
        Box(
            Modifier.size(56.dp).clip(CircleShape).background(if (done) Med.c.accent else Med.c.card).border(2.dp, Med.c.accent, CircleShape)
                .clickable(role = Role.Button, onClick = tap),
            Alignment.Center,
        ) { Icon(Icons.Outlined.Check, if (done) "${m.name} zusätzlich erfassen" else "${m.name} jetzt erfassen", Modifier.size(28.dp), tint = if (done) Med.c.onAccent else Med.c.accent) }
    }
    // Wer den Haken nur entfernen will, soll nicht versehentlich doppelt erfassen.
    if (confirmExtra) AlertDialog(
        { confirmExtra = false }, title = { Text("Zusätzlich erfassen?") },
        text = { Text("${m.name} ist für heute schon erledigt. Eine Einnahme korrigieren oder löschen kannst du im Verlauf.") },
        confirmButton = { TextButton({ confirmExtra = false; vm.take(m) }) { Text("Zusätzlich erfassen") } },
        dismissButton = { TextButton({ confirmExtra = false }) { Text("Abbrechen") } },
    )
}

@Composable
fun DetailScreen(vm: AppViewModel, s: Snapshot, m: Medicine, onBack: () -> Unit, onEdit: () -> Unit) {
    val now = rememberNow()
    val plans = s.plansOf(m.id)
    val intakes = s.intakesOf(m.id)
    val dues = Schedule.dues(plans, now.toLocalDate())
    val preview = Schedule.intake(s, m.id, now)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Header(m.name, onBack = onBack) { IconButton(onEdit) { Icon(Icons.Outlined.Edit, "Medikament bearbeiten") } } }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                MedPhoto(vm.photos, m.photo, 96.dp, 18.dp)
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    if (m.product.isNotBlank()) Text(m.product, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    if (m.pzn.isNotBlank()) Text("PZN ${m.pzn}", fontSize = 13.sp, color = Med.c.muted)
                    plans.forEach { Text(listOf(Texts.times(it), Texts.dose(it)).joinToString(": "), fontSize = 13.sp, color = Med.c.muted) }
                }
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Med.c.accent).clickable(role = Role.Button) { vm.take(m) }.padding(20.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Medikation jetzt", color = Med.c.onAccent, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    val sub = listOf(Texts.dose(preview.amount, preview.unit, preview.hint), preview.slot?.let { "zählt für ${it.label}" }.orEmpty())
                    Text(sub.filter { it.isNotEmpty() }.joinToString(", ").ifEmpty { "Ohne Mengenangabe" }, color = Med.c.onAccent, fontSize = 15.sp)
                }
                Text(Texts.time(now), color = Med.c.onAccent, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        if (dues.isNotEmpty()) {
            item { Section("Nach Plan, heute") }
            item {
                MedCard {
                    dues.forEachIndexed { i, due ->
                        if (i > 0) Line()
                        val taken = Schedule.intakeFor(due, intakes)
                        val sub = when {
                            taken != null -> "geplant ${Texts.time(due.slotTime.time)}"
                            plans.count { !it.asNeeded } > 1 -> Texts.dose(due.plan)
                            else -> "Jetzt erfassen"
                        }
                        OptionRow(if (due.slot == Slot.EVENING || due.slot == Slot.NIGHT) Icons.Outlined.DarkMode else Icons.Outlined.LightMode, due.slot.label, sub, { if (taken != null) vm.openSheet(taken) else vm.take(m, due) }) {
                            if (taken != null) Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.Check, "Erfasst", Modifier.size(18.dp), tint = Med.c.okFg)
                                Text(" " + Texts.time(taken.takenAt), color = Med.c.okFg, fontWeight = FontWeight.SemiBold)
                            } else TimeChip(due.slotTime.time, "andere Uhrzeit wählen") { vm.openSheet(m.id, due) }
                        }
                    }
                }
            }
        }
        item {
            MedCard {
                OptionRow(Icons.Outlined.Schedule, "Anderer Zeitpunkt", "Datum und Uhrzeit wählen", { vm.openSheet(m.id) }) {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = Med.c.muted)
                }
            }
        }
    }
}

@Composable
private fun OptionRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String, onClick: () -> Unit, trailing: @Composable () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 68.dp).padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Med.c.soft), Alignment.Center) { Icon(icon, null, Modifier.size(21.dp)) }
    Column(Modifier.weight(1f)) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(sub, fontSize = 13.sp, color = Med.c.muted)
    }
    trailing()
}
