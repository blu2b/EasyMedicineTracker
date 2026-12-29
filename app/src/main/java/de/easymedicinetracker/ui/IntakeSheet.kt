package de.easymedicinetracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.easymedicinetracker.data.Medicine
import de.easymedicinetracker.logic.Texts
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset

/** Eine Einnahme mit eigener Uhrzeit erfassen oder eine vorhandene korrigieren. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IntakeSheet(vm: AppViewModel, d: IntakeDraft, medicine: Medicine) {
    var i by remember(d) { mutableStateOf(d.intake) }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    val new = i.id == 0L
    val future = i.takenAt > LocalDateTime.now()
    ModalBottomSheet({ vm.sheet = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Med.c.bg) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 20.dp), Arrangement.spacedBy(16.dp)) {
            Column {
                Text(medicine.name, fontSize = 13.sp, color = Med.c.muted)
                Text(if (!new) "Einnahme bearbeiten" else d.due?.slot?.label ?: "Anderer Zeitpunkt", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PickField("Datum", Texts.shortDay(i.takenAt.toLocalDate()), Icons.Outlined.CalendarToday, Modifier.weight(1.15f)) { pickDate = true }
                PickField("Uhrzeit", Texts.time(i.takenAt), Icons.Outlined.Schedule, Modifier.weight(1f)) { pickTime = true }
            }
            if (future) Text("Der Zeitpunkt liegt in der Zukunft.", color = Med.c.danger, fontSize = 14.sp)
            i.amount?.let { a ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Dosis", fontSize = 13.sp, color = Med.c.muted)
                        Text("${Texts.unit(i.unit, a)} ${i.hint}".trim(), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    }
                    AmountStepper(a) { i = i.copy(amount = it) }
                }
            }
            Field("Notiz (optional)", i.note) { i = i.copy(note = it) }
            BigButton(if (new) "Medikation speichern" else "Änderung speichern", enabled = !future) { vm.saveSheet(i.copy(note = i.note.trim())) }
            if (new) BigButton("Abbrechen", primary = false) { vm.sheet = null }
            else BigButton("Einnahme löschen", primary = false, color = Med.c.danger) { vm.deleteIntake(d.intake) }
        }
    }
    if (pickTime) TimeDialog(i.takenAt.toLocalTime(), { pickTime = false }) { i = i.copy(takenAt = i.takenAt.toLocalDate().atTime(it)); pickTime = false }
    if (pickDate) {
        // Der DatePicker rechnet in UTC-Tagen.
        val state = rememberDatePickerState(i.takenAt.toLocalDate().atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
        DatePickerDialog(
            { pickDate = false },
            confirmButton = {
                TextButton({
                    state.selectedDateMillis?.let { i = i.copy(takenAt = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().atTime(i.takenAt.toLocalTime())) }
                    pickDate = false
                }) { Text("Übernehmen") }
            },
            dismissButton = { TextButton({ pickDate = false }) { Text("Abbrechen") } },
        ) { DatePicker(state) }
    }
}

@Composable
private fun PickField(label: String, value: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(modifier.clip(shape).background(Med.c.card).border(1.dp, Med.c.muted, shape).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 12.sp, color = Med.c.muted)
            Text(value, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
        Icon(icon, null, Modifier.size(20.dp), tint = Med.c.muted)
    }
}
