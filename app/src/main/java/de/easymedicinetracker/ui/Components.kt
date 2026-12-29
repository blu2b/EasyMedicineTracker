package de.easymedicinetracker.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.easymedicinetracker.data.Photos
import de.easymedicinetracker.logic.Texts
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.math.ceil
import kotlin.math.floor

@Composable
fun rememberNow(): LocalDateTime = produceState(LocalDateTime.now()) {
    while (true) { value = LocalDateTime.now(); delay(1000L * (60 - value.second)) }
}.value

@Composable
fun Header(title: String, sub: String? = null, onBack: (() -> Unit)? = null, action: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconButton(onBack, Modifier.offset(x = (-12).dp)) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Zurück") }
        Column(Modifier.weight(1f)) {
            if (sub != null) Text(sub, fontSize = 13.sp, color = Med.c.muted)
            Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        action()
    }
}

@Composable
fun Section(text: String) = Text(text, Modifier.padding(start = 4.dp, top = 6.dp), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Med.c.muted)

@Composable
fun MedCard(modifier: Modifier = Modifier, padding: Dp = 0.dp, content: @Composable ColumnScope.() -> Unit) = Column(
    modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Med.c.card).border(1.dp, Med.c.line, RoundedCornerShape(16.dp)).padding(padding),
    content = content,
)

@Composable
fun Line() = Box(Modifier.fillMaxWidth().height(1.dp).background(Med.c.line))

@Composable
fun BigButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, primary: Boolean = true, enabled: Boolean = true, color: Color? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val fg = when { !enabled -> Med.c.muted; primary -> Med.c.onAccent; else -> color ?: Med.c.fg }
    Row(
        modifier.fillMaxWidth().heightIn(min = 54.dp).clip(shape)
            .background(if (!primary) Med.c.card else if (enabled) Med.c.accent else Med.c.line)
            .then(if (primary) Modifier else Modifier.border(1.dp, Med.c.line, shape))
            .clickable(enabled, role = Role.Button, onClick = onClick).padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, tint = fg, modifier = Modifier.size(22.dp))
        Text(text, color = fg, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}

@Composable
fun SmallButton(text: String, icon: ImageVector? = null, onClick: () -> Unit) = OutlinedButton(
    onClick, Modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(12.dp), contentPadding = PaddingValues(horizontal = 14.dp),
    colors = ButtonDefaults.outlinedButtonColors(containerColor = Med.c.card, contentColor = Med.c.fg),
) {
    if (icon != null) { Icon(icon, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
    Text(text, fontWeight = FontWeight.SemiBold)
}

@Composable
fun TimeChip(time: LocalTime, label: String, onClick: () -> Unit) = Box(
    Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).background(Med.c.soft)
        .clickable(role = Role.Button, onClickLabel = label, onClick = onClick).padding(horizontal = 14.dp),
    contentAlignment = Alignment.Center,
) { Text(Texts.time(time), fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }

@Composable
fun StatusPill(text: String, ok: Boolean) = Text(
    text, Modifier.clip(RoundedCornerShape(50)).background(if (ok) Med.c.okBg else Med.c.soft).padding(horizontal = 10.dp, vertical = 4.dp),
    fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (ok) Med.c.okFg else Med.c.muted,
)

@Composable
fun MedPhoto(photos: Photos, name: String?, size: Dp, radius: Dp) {
    val image by produceState<ImageBitmap?>(null, name) { value = name?.let { photos.load(it, 480) }?.asImageBitmap() }
    Box(Modifier.size(size).clip(RoundedCornerShape(radius)).background(Med.c.tint), contentAlignment = Alignment.Center) {
        val i = image
        if (i != null) Image(i, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(Icons.Outlined.Medication, null, Modifier.size(size / 2), tint = Med.c.accent)
    }
}

@Composable
fun Field(label: String, value: String, modifier: Modifier = Modifier, digits: Boolean = false, onChange: (String) -> Unit) = OutlinedTextField(
    value, onChange, modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true, shape = RoundedCornerShape(14.dp),
    keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, keyboardType = if (digits) KeyboardType.Number else KeyboardType.Text),
    colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = Med.c.card, unfocusedContainerColor = Med.c.card),
)

/** Menge mit Plus/Minus; Antippen der Zahl erlaubt freie Eingabe wie 0,5 oder 25. */
@Composable
fun AmountStepper(amount: Double, onChange: (Double) -> Unit) {
    var dialog by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedIconButton({ onChange(if (amount > 1) ceil(amount) - 1 else amount) }, Modifier.size(48.dp), enabled = amount > 1, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, Med.c.line)) { Icon(Icons.Outlined.Remove, "Weniger") }
        Box(Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Menge eingeben") { dialog = true }, contentAlignment = Alignment.Center) {
            Text(Texts.amount(amount), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        OutlinedIconButton({ onChange(floor(amount) + 1) }, Modifier.size(48.dp), enabled = amount < 9999, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, Med.c.line)) { Icon(Icons.Outlined.Add, "Mehr") }
    }
    if (dialog) {
        var text by remember { mutableStateOf(Texts.amount(amount)) }
        val parsed = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it < 100_000 }
        AlertDialog(
            { dialog = false }, title = { Text("Menge") },
            text = { OutlinedTextField(text, { text = it }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)) },
            confirmButton = { TextButton({ onChange(parsed!!); dialog = false }, enabled = parsed != null) { Text("Übernehmen") } },
            dismissButton = { TextButton({ dialog = false }) { Text("Abbrechen") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeDialog(initial: LocalTime, onDismiss: () -> Unit, onPick: (LocalTime) -> Unit) {
    val state = rememberTimePickerState(initial.hour, initial.minute, is24Hour = true)
    AlertDialog(
        onDismiss, title = { Text("Uhrzeit wählen") }, text = { TimePicker(state) },
        confirmButton = { TextButton({ onPick(LocalTime.of(state.hour, state.minute)) }) { Text("Übernehmen") } },
        dismissButton = { TextButton(onDismiss) { Text("Abbrechen") } },
    )
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) = AlertDialog(
    onDismiss, title = { Text(title) }, text = { Text(text) },
    confirmButton = { TextButton(onConfirm) { Text(confirm, color = Med.c.danger) } },
    dismissButton = { TextButton(onDismiss) { Text("Abbrechen") } },
)
