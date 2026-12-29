package com.tagaddod.fleet.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tagaddod.fleet.VoiceCaptureActivity
import com.tagaddod.fleet.data.Api
import com.tagaddod.fleet.data.Movement
import com.tagaddod.fleet.data.MovementStore
import com.tagaddod.fleet.data.Store
import com.tagaddod.fleet.data.VoiceParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * تفاصيل خروج المناديب: the day's departures and returns, from the bubble, from speech inside the
 * app, or typed, with the closing quantity of the same rep and client next to each row.
 */
@Composable
fun RepExitScreen(store: Store, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var day by remember { mutableStateOf(todayIso()) }
    var movements by remember { mutableStateOf(MovementStore.load(context)) }
    var closings by remember { mutableStateOf(listOf<Triple<String, String, Double>>()) }
    var adding by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Movement?>(null) }
    var clearAsk by remember { mutableStateOf(false) }
    var pasting by remember { mutableStateOf(false) }

    fun reload() {
        movements = MovementStore.load(context)
    }

    LaunchedEffect(Unit) { reload() }

    LaunchedEffect(day) {
        val token = store.token ?: return@LaunchedEffect
        withContext(Dispatchers.IO) {
            try {
                closings = Api.closeDays(token).map { Triple(it.repName, it.client, it.received) }
            } catch (_: Exception) {
            }
        }
    }

    val dayRows = movements.filter { it.day == day }
    val openCount = dayRows.count { it.open }
    val closedCount = dayRows.size - openCount
    val tons = dayRows.filter { !it.open }.sumOf { it.qty }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = "رجوع") }
                Text("تفاصيل خروج المناديب", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            }
        }

        item {
            Column(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp)).padding(12.dp)
            ) {
                RepDateRow(day) { day = it }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        context.startActivity(Intent(context, VoiceCaptureActivity::class.java))
                    }) { Text("🎤 سجّل بالصوت") }
                    TextButton(onClick = { adding = true }) { Text("إضافة حركة") }
                    TextButton(onClick = { pasting = true }) { Text("الصق قائمة") }
                    TextButton(onClick = { clearAsk = true }) { Text("مسح الجدول", color = MaterialTheme.colorScheme.error) }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "سجل خروج المناديب · عدد الحركات: ${dayRows.size} · النهاردة",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "مفتوحة: $openCount · مقفولة: $closedCount · إجمالي: ${fmt(tons)} طن",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (dayRows.isEmpty()) {
            item {
                Text(
                    "مفيش حركات في اليوم ده. دوس «سجّل بالصوت» أو أضف حركة بالكتابة.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        items(dayRows.size) { index ->
            val movement = dayRows[index]
            val quantity = closingFor(movement, closings)
            Column(
                Modifier.fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(14.dp))
                    .padding(12.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            movement.repName.ifBlank { "محتاج اسم المندوب" } + if (movement.localOnly) " (محلي)" else "",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Text(
                            movement.vehicles.joinToString(" + ").ifBlank { "بدون عربية" },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            listOfNotNull(
                                movement.client.takeIf { it.isNotBlank() }?.let { "العميل: $it" },
                                movement.departTime.takeIf { it.isNotBlank() }?.let { "اتحرك $it" },
                                movement.returnTime.takeIf { it.isNotBlank() }?.let { "رجع $it" }
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            "الكمية: $quantity",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        TextButton(onClick = {
                            val updated = movements.map {
                                if (it.id == movement.id) it.copy(open = !it.open) else it
                            }
                            MovementStore.save(context, updated)
                            reload()
                        }) { Text(if (movement.open) "تم" else "إعادة فتح", fontSize = 12.sp) }
                        TextButton(onClick = { renaming = movement }) { Text("الاسم", fontSize = 12.sp) }
                    }
                }
            }
        }
    }

    if (pasting) {
        PasteListDialog(
            onDismiss = { pasting = false },
            onAdd = { rows ->
                rows.forEach { MovementStore.add(context, it.copy(day = day)) }
                pasting = false
                reload()
            },
            defaultName = store.name,
            defaultPhone = store.phone
        )
    }

    if (adding) {
        AddMovementDialog(
            onDismiss = { adding = false },
            onAdd = { movement ->
                MovementStore.add(context, movement.copy(day = day))
                adding = false
                reload()
            },
            defaultName = store.name,
            defaultPhone = store.phone
        )
    }

    renaming?.let { movement ->
        var name by remember { mutableStateOf(movement.repName) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("اسم المندوب") },
            text = {
                Column {
                    Text(
                        "الاسم بيتحفظ محليًا للربط في الجدول ده بس بدون تعديل السجل أو الشيت.",
                        style = MaterialTheme.typography.labelSmall
                    )
                    OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val updated = movements.map {
                        if (it.id == movement.id) it.copy(repName = name.trim(), localOnly = true) else it
                    }
                    MovementStore.save(context, updated)
                    renaming = null
                    reload()
                }) { Text("حفظ", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("إلغاء") } }
        )
    }

    if (clearAsk) {
        AlertDialog(
            onDismissRequest = { clearAsk = false },
            title = { Text("مسح الجدول") },
            text = { Text("هيتمسح كل حركات اليوم من الشاشة. مفيش أي حاجة بتتأثر في Google Sheets.") },
            confirmButton = {
                TextButton(onClick = {
                    MovementStore.clearDay(context, day)
                    clearAsk = false
                    reload()
                }) { Text("امسح", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { clearAsk = false }) { Text("إلغاء") } }
        )
    }
}

/** The closing quantity for the same rep, day and client; the three messages come from the spec. */
private fun closingFor(movement: Movement, closings: List<Triple<String, String, Double>>): String {
    if (movement.repName.isBlank()) return "محتاج اسم المندوب"
    val matches = closings.filter {
        it.first.contains(movement.repName) && (movement.client.isBlank() || it.second == movement.client)
    }
    return when {
        matches.isEmpty() -> "مفيش تقفيل مطابق"
        matches.size > 1 -> "أكتر من تقفيل"
        else -> fmt(matches.first().third) + " كجم"
    }
}

@Composable
private fun AddMovementDialog(
    onDismiss: () -> Unit,
    onAdd: (Movement) -> Unit,
    defaultName: String,
    defaultPhone: String
) {
    var text by remember { mutableStateOf("") }
    var name by remember { mutableStateOf(defaultName) }
    var vehicles by remember { mutableStateOf("") }
    var client by remember { mutableStateOf("") }
    var depart by remember { mutableStateOf("") }
    var ret by remember { mutableStateOf("") }
    var qty by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("إضافة حركة") },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("اكتب الحركة (أو استخدم الصوت)") },
                    placeholder = { Text("عاطف — فنطاس محمود + جامبو عبد الرؤوف — العميل أشرف — اتحرك ١٢:٠٠ — رجع ١٩:٤٧") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(onClick = {
                    val parsed = VoiceParser.parse(text, todayIso(), defaultName, defaultPhone)
                    if (parsed != null) {
                        name = parsed.repName
                        vehicles = parsed.vehicles.joinToString(" + ")
                        client = parsed.client
                        depart = parsed.departTime
                        ret = parsed.returnTime
                        qty = if (parsed.qty > 0) parsed.qty.toString() else ""
                    }
                }) { Text("حلّل النص") }
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("المندوب") }, singleLine = true)
                OutlinedTextField(value = vehicles, onValueChange = { vehicles = it }, label = { Text("العربية") }, singleLine = true)
                OutlinedTextField(value = client, onValueChange = { client = it }, label = { Text("العميل") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = depart, onValueChange = { depart = it.filter { c -> c.isDigit() || c == ':' } },
                        label = { Text("اتحرك") }, modifier = Modifier.width(110.dp), singleLine = true
                    )
                    OutlinedTextField(
                        value = ret, onValueChange = { ret = it.filter { c -> c.isDigit() || c == ':' } },
                        label = { Text("رجع") }, modifier = Modifier.width(110.dp), singleLine = true
                    )
                    OutlinedTextField(
                        value = qty, onValueChange = { qty = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text("الكمية") }, modifier = Modifier.width(110.dp), singleLine = true
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val movement = Movement(
                    id = "mv_" + System.currentTimeMillis().toString(36),
                    day = todayIso(),
                    repName = name.trim(),
                    repPhone = defaultPhone,
                    open = ret.isBlank(),
                    vehicles = vehicles.split("+").map { it.trim() }.filter { it.isNotBlank() }.take(4),
                    client = client.trim(),
                    departTime = depart,
                    returnTime = ret,
                    qty = qty.toDoubleOrNull() ?: 0.0,
                    unit = "طن",
                    createdAt = VoiceParser.nowIso(),
                    rawText = text.trim(),
                    localOnly = name.isBlank()
                )
                onAdd(movement)
            }) { Text("سجّل الحركة", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

@Composable
private fun RepDateRow(iso: String, onChange: (String) -> Unit) {
    val parts = iso.split("-")
    var day by remember(iso) { mutableStateOf(parts.getOrElse(2) { "" }) }
    var month by remember(iso) { mutableStateOf(parts.getOrElse(1) { "" }) }
    var year by remember(iso) { mutableStateOf(parts.getOrElse(0) { "" }) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = day, onValueChange = { day = it.filter { c -> c.isDigit() }.take(2); pushRep(day, month, year, onChange) },
            label = { Text("يوم") }, modifier = Modifier.width(74.dp), singleLine = true
        )
        Spacer(Modifier.width(6.dp))
        OutlinedTextField(
            value = month, onValueChange = { month = it.filter { c -> c.isDigit() }.take(2); pushRep(day, month, year, onChange) },
            label = { Text("شهر") }, modifier = Modifier.width(74.dp), singleLine = true
        )
        Spacer(Modifier.width(6.dp))
        OutlinedTextField(
            value = year, onValueChange = { year = it.filter { c -> c.isDigit() }.take(4); pushRep(day, month, year, onChange) },
            label = { Text("سنة") }, modifier = Modifier.width(96.dp), singleLine = true
        )
        Spacer(Modifier.width(8.dp))
        TextButton(onClick = {
            val today = todayIso()
            day = today.substring(8, 10); month = today.substring(5, 7); year = today.substring(0, 4)
            onChange(today)
        }) { Text("النهاردة") }
    }
}

private fun pushRep(day: String, month: String, year: String, onChange: (String) -> Unit) {
    val d = day.toIntOrNull() ?: return
    val m = month.toIntOrNull() ?: return
    val y = year.toIntOrNull() ?: return
    if (d in 1..31 && m in 1..12 && y in 2000..2100) {
        onChange(String.format(Locale.US, "%04d-%02d-%02d", y, m, d))
    }
}

private fun todayIso(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

private fun fmt(value: Double): String {
    val rounded = Math.round(value * 100.0) / 100.0
    return if (rounded == Math.floor(rounded)) rounded.toLong().toString() else String.format(Locale.US, "%.2f", rounded)
}

/**
 * «الصق قائمة»: every line is one movement, reviewed before anything is added to the table.
 */
@Composable
private fun PasteListDialog(
    onDismiss: () -> Unit,
    onAdd: (List<Movement>) -> Unit,
    defaultName: String,
    defaultPhone: String
) {
    var text by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<Movement>>(emptyList()) }
    var error by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("الصق قائمة آخر اليوم") },
        text = {
            Column {
                Text(
                    "الزق قائمة آخر اليوم، كل سطر حركة واحدة. هتتراجع الأول قبل ما تتضاف للجدول.",
                    style = MaterialTheme.typography.labelSmall
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("القائمة") },
                    placeholder = { Text("عاطف أحمد — فنطاس محمود + جامبو عبد الرؤوف — العميل أشرف أبو العزم — اتحرك ١٢:٠٠ — رجع ١٩:٤٧") },
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                Row {
                    TextButton(onClick = {
                        error = ""
                        if (text.isBlank()) {
                            error = "الزق القائمة الأول."
                            return@TextButton
                        }
                        val parsed = text.split("\n").mapNotNull { line ->
                            if (line.isBlank()) null
                            else VoiceParser.parse(line, todayIso(), defaultName, defaultPhone)
                        }
                        rows = parsed
                        if (parsed.isEmpty()) error = "مفيش صفوف للمعاينة. ارجع للنص وعدّله."
                    }) { Text("حلّل القائمة") }
                }
                if (error.isNotBlank()) {
                    Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                }
                rows.forEachIndexed { index, row ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                row.repName.ifBlank { "بدون اسم" } + " · " + row.vehicles.joinToString(" + "),
                                style = MaterialTheme.typography.labelMedium
                            )
                            Text(
                                (row.client.takeIf { it.isNotBlank() }?.let { "العميل: $it · " } ?: "") +
                                    (if (row.open) "مفتوحة" else "مقفولة"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = { rows = rows.filterIndexed { i, _ -> i != index } }) {
                            Text("حذف", fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onAdd(rows) }, enabled = rows.isNotEmpty()) {
                Text("ضيف للجدول (${rows.size})", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}
