package de.easymedicinetracker.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import de.easymedicinetracker.data.Plan
import de.easymedicinetracker.data.Slot
import de.easymedicinetracker.data.SlotTime
import de.easymedicinetracker.logic.Texts
import de.easymedicinetracker.logic.UNITS

@Composable
fun EditScreen(vm: AppViewModel, d: MedicineDraft, onClose: () -> Unit, onDeleted: () -> Unit) {
    // -1 = kein Plan offen, sonst Index; plans.size = neuer Plan.
    var planIndex by rememberSaveable { mutableIntStateOf(-1) }
    if (planIndex >= 0) {
        PlanEditor(
            initial = d.plans.getOrNull(planIndex) ?: Plan(times = listOf(SlotTime(Slot.MORNING, Slot.MORNING.defaultTime))),
            existing = planIndex < d.plans.size,
            onBack = { planIndex = -1 },
            onDelete = { vm.draft = d.copy(plans = d.plans.filterIndexed { i, _ -> i != planIndex }); planIndex = -1 },
            onDone = { p -> vm.draft = d.copy(plans = if (planIndex < d.plans.size) d.plans.mapIndexed { i, o -> if (i == planIndex) p else o } else d.plans + p); planIndex = -1 },
        )
        return
    }
    val context = LocalContext.current
    val m = d.medicine
    var confirmDelete by remember { mutableStateOf(false) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) vm.importPhoto(vm.photos.cameraFile().toUri()) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) vm.importPhoto(uri) }

    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp).padding(top = 12.dp, bottom = 14.dp)) {
        Header(if (m.id == 0L) "Neues Medikament" else "Bearbeiten", onBack = onClose)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 12.dp), Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                MedPhoto(vm.photos, m.photo, 104.dp, 20.dp)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SmallButton("Aufnehmen", Icons.Outlined.PhotoCamera) {
                        runCatching { camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.files", vm.photos.cameraFile())) }
                    }
                    SmallButton("Aus Galerie") { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                }
            }
            Field("Name in der App", m.name) { vm.draft = d.copy(medicine = m.copy(name = it)) }
            Field("Genaues Produkt", m.product) { vm.draft = d.copy(medicine = m.copy(product = it)) }
            Field("PZN (optional)", m.pzn, digits = true) { vm.draft = d.copy(medicine = m.copy(pzn = it.filter(Char::isDigit).take(8))) }
            Section("Medikationsplan (optional)")
            MedCard {
                d.plans.forEachIndexed { i, p ->
                    Row(Modifier.fillMaxWidth().clickable { planIndex = i }.padding(16.dp, 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(Texts.times(p), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            Text(Texts.dose(p), fontSize = 14.sp, color = Med.c.muted)
                        }
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = Med.c.muted)
                    }
                    Line()
                }
                Row(Modifier.fillMaxWidth().clickable { planIndex = d.plans.size }.heightIn(min = 52.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Add, null, tint = Med.c.accent)
                    Text(if (d.plans.isEmpty()) "Plan hinzufügen" else "Weiteren Plan hinzufügen", color = Med.c.accent, fontWeight = FontWeight.SemiBold)
                }
            }
            if (d.plans.isEmpty()) Text("Ohne Plan erfasst du einfach, wann du es nimmst.", Modifier.padding(horizontal = 4.dp), fontSize = 14.sp, color = Med.c.muted)
            if (m.id != 0L) BigButton("Medikament löschen", primary = false, color = Med.c.danger) { confirmDelete = true }
        }
        BigButton("Medikament speichern", enabled = m.name.isNotBlank()) { vm.saveDraft(onClose) }
    }
    if (confirmDelete) ConfirmDialog("${m.name} löschen?", "Auch alle erfassten Einnahmen dieses Medikaments werden gelöscht. Das lässt sich nicht rückgängig machen.", "Löschen", { confirmDelete = false }) {
        confirmDelete = false
        vm.deleteMedicine(m.id, onDeleted)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlanEditor(initial: Plan, existing: Boolean, onBack: () -> Unit, onDelete: () -> Unit, onDone: (Plan) -> Unit) {
    var p by remember { mutableStateOf(initial) }
    // Beim Umschalten auf „Bei Bedarf“ und zurück bleiben die Zeiten erhalten.
    var fixed by remember { mutableStateOf(!initial.asNeeded) }
    var editSlot by remember { mutableStateOf<SlotTime?>(null) }
    var unitMenu by remember { mutableStateOf(false) }
    val result = p.copy(times = if (fixed) p.times.sortedBy { it.slot } else emptyList(), hint = p.hint.trim())
    val valid = !fixed || p.times.isNotEmpty()
    BackHandler(onBack = onBack)

    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp).padding(top = 12.dp, bottom = 14.dp)) {
        Header("Medikationsplan", onBack = onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 12.dp), Arrangement.spacedBy(12.dp)) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(true to "Feste Zeiten", false to "Bei Bedarf").forEachIndexed { i, (v, l) ->
                    SegmentedButton(fixed == v, { fixed = v }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(l) }
                }
            }
            if (fixed) {
                Section("Wann")
                MedCard {
                    Slot.entries.forEachIndexed { i, slot ->
                        if (i > 0) Line()
                        val t = p.times.firstOrNull { it.slot == slot }
                        Row(Modifier.fillMaxWidth().padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Row(
                                Modifier.weight(1f).toggleable(t != null, role = Role.Checkbox) { on ->
                                    p = p.copy(times = if (on) p.times + SlotTime(slot, slot.defaultTime) else p.times - t!!)
                                }.heightIn(min = 58.dp).padding(horizontal = 16.dp),
                                Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
                            ) {
                                Checkbox(t != null, null)
                                Text(slot.label, fontSize = 16.sp, fontWeight = if (t != null) FontWeight.SemiBold else FontWeight.Normal)
                            }
                            if (t != null) TimeChip(t.time, "Uhrzeit ändern") { editSlot = t }
                        }
                    }
                }
            }
            Section("Dosis")
            MedCard {
                Row(Modifier.padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Menge", Modifier.weight(1f), fontSize = 16.sp)
                    AmountStepper(p.amount) { p = p.copy(amount = it) }
                }
                Line()
                Box {
                    Row(Modifier.fillMaxWidth().clickable { unitMenu = true }.heightIn(min = 54.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Einheit", Modifier.weight(1f), fontSize = 16.sp)
                        Text(Texts.unit(p.unit, p.amount), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Icon(Icons.Outlined.KeyboardArrowDown, null, tint = Med.c.muted)
                    }
                    DropdownMenu(unitMenu, { unitMenu = false }) {
                        UNITS.forEach { (one, many) -> DropdownMenuItem({ Text(if (p.amount <= 1) one else many) }, { p = p.copy(unit = one); unitMenu = false }) }
                    }
                }
            }
            Field("Hinweis (optional), z. B. pro Nasenloch", p.hint) { p = p.copy(hint = it) }
            if (fixed) MedCard {
                Row(Modifier.toggleable(p.remind, role = Role.Switch) { p = p.copy(remind = it) }.padding(16.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Erinnern", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text("Mitteilung, solange nichts erfasst ist", fontSize = 13.sp, color = Med.c.muted)
                    }
                    Switch(p.remind, null)
                }
            }
            if (existing) BigButton("Plan entfernen", primary = false, color = Med.c.danger, onClick = onDelete)
        }
        if (valid) Text(
            "${Texts.times(result)}: ${Texts.dose(result)}",
            Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(14.dp)).background(Med.c.tint).padding(16.dp, 12.dp),
            fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
        )
        BigButton("Plan übernehmen", enabled = valid) { onDone(result) }
    }
    editSlot?.let { st -> TimeDialog(st.time, { editSlot = null }) { t -> p = p.copy(times = p.times.map { if (it.slot == st.slot) it.copy(time = t) else it }); editSlot = null } }
}
