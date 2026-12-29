package com.tagaddod.fleet.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tagaddod.fleet.VoiceCaptureActivity
import com.tagaddod.fleet.data.Api
import com.tagaddod.fleet.data.DispatchBook
import com.tagaddod.fleet.data.DispatchRecord
import com.tagaddod.fleet.data.ExitNote
import com.tagaddod.fleet.data.ExitNoteStore
import com.tagaddod.fleet.data.ExitRow
import com.tagaddod.fleet.data.ExitTable
import com.tagaddod.fleet.data.Movement
import com.tagaddod.fleet.data.MovementStore
import com.tagaddod.fleet.data.RepMovementQueue
import com.tagaddod.fleet.data.RepMovementRow
import com.tagaddod.fleet.data.Store
import com.tagaddod.fleet.data.VoiceParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * تفاصيل خروج المناديب: one working table, eight columns in his order, built from تحرك السيارات
 * (rep, vehicle, destination, departure) and تقفيل اليوم (client, received quantity), with the
 * return time from dictation or typed, and a tick for a finished row.
 *
 * Saving writes «حركات المناديب»: local first, then the server, one row per id so a re-save updates
 * the same row instead of adding a second one.
 */
@Composable
fun RepExitScreen(store: Store, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var day by remember { mutableStateOf(todayIso()) }
    var dispatches by remember { mutableStateOf(listOf<DispatchRecord>()) }
    var closings by remember { mutableStateOf(listOf<com.tagaddod.fleet.data.Closing>()) }
    var movements by remember { mutableStateOf(MovementStore.load(context)) }
    var notes by remember { mutableStateOf(ExitNoteStore.load(context)) }
    var loading by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf(RepMovementQueue.pendingCount(context)) }
    var editing by remember { mutableStateOf<ExitRow?>(null) }
    var adding by remember { mutableStateOf(false) }
    var pasting by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    fun loadSources() {
        val token = store.token ?: return
        loading = true
        scope.launch {
            try {
                val fresh = withContext(Dispatchers.IO) { Api.exitSources(token) }
                val local = withContext(Dispatchers.IO) { DispatchBook(context).history() }
                val seen = fresh.dispatches.map { it.fingerprint() }.toMutableSet()
                val extra = local.filter { it.createdAt.startsWith(day) && seen.add(it.fingerprint()) }
                dispatches = fresh.dispatches.filter { it.createdAt.startsWith(day) } + extra
                closings = fresh.closings
                error = ""
            } catch (err: Exception) {
                val local = withContext(Dispatchers.IO) { DispatchBook(context).history() }
                dispatches = local.filter { it.createdAt.startsWith(day) }
                error = "الإنترنت فاصل. الجدول بيقرأ من تحرك السيارات وتقفيل اليوم في Google Sheets."
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(day) { loadSources() }
    LaunchedEffect(Unit) { movements = MovementStore.load(context) }

    val rows = ExitTable.build(day, dispatches, movements, closings, notes)
    val doneCount = rows.count { it.done }
    val pendingQty = rows.count { it.receivedQty.isBlank() }

    fun putNote(row: ExitRow, note: ExitNote) {
        ExitNoteStore.put(context, row.key, note)
        notes = ExitNoteStore.load(context)
    }

    fun save() {
        val token = store.token
        if (token == null) {
            error = "سجل الدخول الأول عشان ترفع حركات المناديب."
            return
        }
        if (rows.isEmpty()) {
            status = "مفيش حركات في اليوم ده."
            return
        }
        saving = true
        status = ""
        error = ""
        val stamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).format(Date())
        rows.forEach { row ->
            RepMovementQueue.upsert(
                context,
                RepMovementRow(
                    id = rowId(row),
                    day = day,
                    repName = row.repName,
                    vehicle = row.vehicle,
                    client = row.client,
                    destination = row.destination,
                    departTime = row.departTime,
                    returnTime = row.returnTime,
                    orderedQty = row.orderedQty,
                    receivedQty = row.receivedQty,
                    done = row.done,
                    createdAt = stamp
                )
            )
        }
        pending = RepMovementQueue.pendingCount(context)
        scope.launch {
            val result = withContext(Dispatchers.IO) { RepMovementQueue.flush(context, token) }
            pending = RepMovementQueue.pendingCount(context)
            saving = false
            status = if (result.second.isBlank()) {
                "تم حفظ ${result.first} حركة في «حركات المناديب»."
            } else {
                "اتحفظت ${result.first} حركة. الباقي محفوظ على الموبايل وهيترفع أول ما الشبكة ترجع: ${result.second}"
            }
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = "رجوع") }
                Column(Modifier.weight(1f)) {
                    Text("تفاصيل خروج المناديب", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                    Text(
                        "جدول شغّال من تحرك السيارات وتقفيل اليوم · بيتحفظ في «حركات المناديب»",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            Column(
                Modifier.fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp))
                    .padding(12.dp)
            ) {
                RepDateRow(day) { day = it }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { context.startActivity(Intent(context, VoiceCaptureActivity::class.java)) }) {
                        Text("🎤 سجّل بالصوت")
                    }
                    TextButton(onClick = { adding = true }) { Text("إضافة حركة") }
                    TextButton(onClick = { pasting = true }) { Text("الصق قائمة") }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "الحركات: ${rows.size} · تم: $doneCount · من غير كمية: $pendingQty" +
                        if (pending > 0) " · في الانتظار للرفع: $pending" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (status.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(status, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                if (error.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(error, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(8.dp))
                Button(onClick = { save() }, enabled = !saving) {
                    Text(if (saving) "بيتحفظ…" else "حفظ الحركة")
                }
            }
        }

        item {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(14.dp))
                    .padding(vertical = 4.dp)
                    .horizontalScroll(rememberScrollState())
            ) {
                TableLine(
                    rep = "المندوب",
                    vehicle = "العربية",
                    destination = "الوجهة",
                    depart = "اتحرك الساعة كام",
                    ret = "رجع الساعة كام",
                    client = "اسم العميل",
                    ordered = "الكمية نازلة بكام",
                    received = "الكمية اللي جابها كام",
                    done = "تم",
                    header = true,
                    shaded = false,
                    warning = "",
                    onTick = null,
                    onClick = null
                )
                if (rows.isEmpty()) {
                    Text(
                        if (loading) "بيحمّل…" else "مفيش حركات في اليوم ده. سجّل بالصوت أو أضف حركة.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }
                rows.forEach { row ->
                    TableLine(
                        rep = row.repName.ifBlank { "—" },
                        vehicle = row.vehicle.ifBlank { "—" },
                        destination = row.destination.ifBlank { "—" },
                        depart = row.departTime.ifBlank { "—" },
                        ret = row.returnTime.ifBlank { "—" },
                        client = row.client.ifBlank { "—" },
                        ordered = row.orderedQty.ifBlank { "—" },
                        received = row.receivedQty.ifBlank { "—" },
                        done = if (row.done) "✓" else "",
                        header = false,
                        shaded = row.done,
                        warning = row.warning,
                        onTick = {
                            putNote(row, (notes[row.key] ?: ExitNote()).copy(done = !row.done))
                        },
                        onClick = { editing = row }
                    )
                }
            }
        }

        item {
            Text(
                "العميل والكمية المستلمة من تقفيل اليوم، والباقي من تحرك السيارات. لو المطابقة مش مؤكدة الخانة بتفضل فاضية وبيظهر تحذير — اكتبها بنفسك.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    editing?.let { row ->
        ReturnEditDialog(
            row = row,
            note = notes[row.key] ?: ExitNote(),
            onDismiss = { editing = null },
            onSave = { note ->
                putNote(row, note)
                editing = null
            }
        )
    }

    if (adding) {
        AddMovementDialog(
            onDismiss = { adding = false },
            onAdd = { movement ->
                if (ExitTable.isRestaurant(movement.rawText) || ExitTable.isRestaurant(movement.client)) {
                    status = "الوجهة فيها «مطاعم» — الحركة دي مش بتظهر في حركات المناديب."
                } else {
                    MovementStore.add(context, movement.copy(day = day))
                    movements = MovementStore.load(context)
                }
                adding = false
            },
            defaultName = store.name,
            defaultPhone = store.phone
        )
    }

    if (pasting) {
        PasteListDialog(
            onDismiss = { pasting = false },
            onAdd = { list ->
                val kept = list.filterNot {
                    ExitTable.isRestaurant(it.rawText) || ExitTable.isRestaurant(it.client)
                }
                kept.forEach { MovementStore.add(context, it.copy(day = day)) }
                if (kept.size < list.size) {
                    status = "اتشالت ${list.size - kept.size} حركة وجهتها فيها «مطاعم» — مش بتظهر في حركات المناديب."
                }
                pasting = false
                movements = MovementStore.load(context)
            },
            defaultName = store.name,
            defaultPhone = store.phone
        )
    }
}

/** The row's identity in the sheet: stable per dispatch and vehicle, so a re-save updates it. */
private fun rowId(row: ExitRow): String {
    val existing = row.key.split("|")
    val day = existing.getOrNull(0) ?: ""
    val origin = existing.getOrNull(1) ?: ""
    val plate = existing.getOrNull(2) ?: ""
    if (origin == "mv") return "rm_mv_$plate"
    return "rm_${day}_${origin}_$plate".replace(" ", "")
}

@Composable
private fun TableLine(
    rep: String,
    vehicle: String,
    destination: String,
    depart: String,
    ret: String,
    client: String,
    ordered: String,
    received: String,
    done: String,
    header: Boolean,
    shaded: Boolean,
    warning: String,
    onTick: (() -> Unit)?,
    onClick: (() -> Unit)?
) {
    val bg = when {
        header -> MaterialTheme.colorScheme.surfaceVariant
        shaded -> Color(0xFFDCFCE7)
        else -> Color.Transparent
    }
    val rowModifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    Row(
        Modifier
            .background(bg)
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .then(rowModifier),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Cell(rep + if (warning.isNotBlank() && !header) " ⚠" else "", 96.dp, header, warning)
        Cell(vehicle, 84.dp, header, "")
        Cell(destination, 92.dp, header, "")
        Cell(depart, 78.dp, header, "")
        Cell(ret, 78.dp, header, "")
        Cell(client, 96.dp, header, "")
        Cell(ordered, 84.dp, header, "")
        Cell(received, 84.dp, header, "")
        Box(Modifier.width(44.dp), contentAlignment = Alignment.Center) {
            if (header) {
                Text(done, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            } else if (onTick != null) {
                TextButton(onClick = onTick, contentPadding = PaddingValues(0.dp)) {
                    Text(done.ifBlank { "☐" }, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun Cell(text: String, width: androidx.compose.ui.unit.Dp, header: Boolean, warning: String) {
    Text(
        text,
        modifier = Modifier.width(width).padding(horizontal = 4.dp),
        fontSize = if (header) 11.sp else 12.sp,
        fontWeight = if (header) FontWeight.Bold else FontWeight.Normal,
        color = if (warning.isNotBlank() && !header) Color(0xFFB45309) else MaterialTheme.colorScheme.onSurface
    )
}

@Composable
private fun ReturnEditDialog(
    row: ExitRow,
    note: ExitNote,
    onDismiss: () -> Unit,
    onSave: (ExitNote) -> Unit
) {
    var ret by remember { mutableStateOf(note.returnTime.ifBlank { row.returnTime }) }
    var client by remember { mutableStateOf(note.client.ifBlank { row.client }) }
    var ordered by remember { mutableStateOf(note.orderedQty.ifBlank { row.orderedQty }) }
    var qty by remember { mutableStateOf(note.qty.ifBlank { row.receivedQty }) }
    var done by remember { mutableStateOf(note.done || row.done) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(row.repName.ifBlank { "حركة مندوب" }) },
        text = {
            Column {
                Text(
                    "الكمية المستلمة والعميل من تقفيل اليوم. عدّلهم هنا لو المطابقة غلط — التعديل ده للجدول بس.",
                    style = MaterialTheme.typography.labelSmall
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = ret,
                    onValueChange = { ret = it },
                    label = { Text("رجع الساعة كام") },
                    placeholder = { Text("19:47") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text)
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = client,
                    onValueChange = { client = it },
                    label = { Text("العميل") },
                    singleLine = true
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = ordered,
                    onValueChange = { ordered = it },
                    label = { Text("الكمية نازلة بكام") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = qty,
                    onValueChange = { qty = it },
                    label = { Text("الكمية اللي جابها كام") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
                Spacer(Modifier.height(6.dp))
                TextButton(onClick = { done = !done }) {
                    Text(if (done) "✓ تم" else "☐ مش تم")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    note.copy(
                        returnTime = ret.trim(),
                        client = client.trim(),
                        orderedQty = ordered.trim(),
                        qty = qty.trim(),
                        done = done
                    )
                )
            }) { Text("حفظ", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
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
