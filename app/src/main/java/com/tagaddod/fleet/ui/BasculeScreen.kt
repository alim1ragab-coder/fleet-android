package com.tagaddod.fleet.ui

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.tagaddod.fleet.data.BasculeEntry
import com.tagaddod.fleet.data.BasculeLedger
import com.tagaddod.fleet.data.BasculeRow
import com.tagaddod.fleet.data.BasculeStore
import com.tagaddod.fleet.data.Store
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** البسكول والكارتات: the rep's custody balance, every deduction receipted, the rest shown at once. */
@Composable
fun BasculeScreen(store: Store, onBack: () -> Unit) {
    val context = LocalContext.current
    var ledger by remember { mutableStateOf(BasculeStore.load(context, store.phone)) }

    var date by remember { mutableStateOf(todayIso()) }
    var notes by remember { mutableStateOf("") }
    val bascules = remember { mutableStateListOf<RowDraft>() }
    val cards = remember { mutableStateListOf<RowDraft>() }
    var message by remember { mutableStateOf("") }
    var showCustody by remember { mutableStateOf(false) }
    var custodyInput by remember { mutableStateOf("") }
    var deleteId by remember { mutableStateOf<String?>(null) }
    var shareAfter by remember { mutableStateOf<BasculeEntry?>(null) }

    fun refresh() {
        ledger = BasculeStore.load(context, store.phone)
    }

    fun validateAndSave() {
        message = ""
        if (date.isBlank()) {
            message = "اختر التاريخ أولاً."
            return
        }
        val filledBascules = bascules.filter { it.name.isNotBlank() || it.amount.isNotBlank() || it.photos.isNotEmpty() }
        val filledCards = cards.filter { it.name.isNotBlank() || it.amount.isNotBlank() || it.photos.isNotEmpty() }
        if (filledBascules.isEmpty() && filledCards.isEmpty()) {
            message = "أدخل بيانات وزنة بسكول أو كارتة واحدة على الأقل."
            return
        }
        for (row in filledBascules) {
            if (row.name.isBlank()) {
                message = "اكتب اسم العميل / الميزان في خانة البسكول."
                return
            }
            val amount = row.amount.toDoubleOrNull()
            if (amount == null || amount <= 0) {
                message = "أدخل مبلغ البسكول للعميل ${row.name}."
                return
            }
            if (row.photos.isEmpty()) {
                message = "يجب إرفاق صورة إيصال البسكول للعميل ${row.name} قبل الحفظ."
                return
            }
        }
        for (row in filledCards) {
            val amount = row.amount.toDoubleOrNull()
            if (amount == null || amount <= 0) {
                message = "أدخل مبلغ الكارتة في خانة الكارتات."
                return
            }
            if (row.photos.isEmpty()) {
                message = "يجب إرفاق صورة إيصال الكارتة قبل الحفظ."
                return
            }
        }
        val totalBascules = filledBascules.sumOf { it.amount.toDoubleOrNull() ?: 0.0 }
        val totalCards = filledCards.sumOf { it.amount.toDoubleOrNull() ?: 0.0 }
        val total = totalBascules + totalCards
        if (total <= 0) {
            message = "أدخل مبلغاً أكبر من صفر للبسكول أو الكارتات."
            return
        }
        val entry = BasculeEntry(
            id = "led_" + System.currentTimeMillis().toString(36),
            date = date,
            bascules = filledBascules.map { BasculeRow(it.name.trim(), it.amount.toDoubleOrNull() ?: 0.0, it.photos.toList()) },
            cards = filledCards.map { BasculeRow(it.name.trim(), it.amount.toDoubleOrNull() ?: 0.0, it.photos.toList()) },
            notes = notes.trim(),
            totalDeducted = total,
            balanceBefore = ledger.currentBalance,
            balanceAfter = ledger.currentBalance - total,
            createdAt = nowIso()
        )
        ledger = BasculeStore.addEntry(context, store.phone, entry)
        message = "تم الحفظ وخصم ${fmt(total)} جنيه وتحديث الرصيد إلى ${fmt(entry.balanceAfter)} جنيه."
        bascules.clear()
        cards.clear()
        notes = ""
        date = todayIso()
        shareAfter = entry
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = "رجوع") }
                Text("البسكول والكارتات", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            }
        }

        item {
            Card2 {
                Text("الرصيد الحالي", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    "${fmt(ledger.currentBalance)} جنيه",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    "العهدة الثابتة: ${fmt(ledger.fixedCustody)} جنيه",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = {
                    custodyInput = if (ledger.fixedCustody > 0) fmt(ledger.fixedCustody) else ""
                    showCustody = true
                }) { Text("تحديد العهدة الثابتة") }
            }
        }

        item {
            Card2 {
                Text("حركة جديدة", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(8.dp))
                DateRow(date) { date = it }
                Spacer(Modifier.height(10.dp))
                Text("بسكول", style = MaterialTheme.typography.labelLarge)
                bascules.forEachIndexed { index, row ->
                    RowEditor(row, "اسم العميل / الميزان") { updated ->
                        if (updated == null) bascules.removeAt(index) else bascules[index] = updated
                    }
                }
                OutlinedButton(onClick = { bascules.add(RowDraft()) }) { Text("إضافة صف بسكول") }
                Spacer(Modifier.height(10.dp))
                Text("كارتات", style = MaterialTheme.typography.labelLarge)
                cards.forEachIndexed { index, row ->
                    RowEditor(row, "الكارتة أو البوابة (اختياري)") { updated ->
                        if (updated == null) cards.removeAt(index) else cards[index] = updated
                    }
                }
                OutlinedButton(onClick = { cards.add(RowDraft()) }) { Text("إضافة صف كارتة") }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("ملاحظات") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                val totalBascules = bascules.sumOf { it.amount.toDoubleOrNull() ?: 0.0 }
                val totalCards = cards.sumOf { it.amount.toDoubleOrNull() ?: 0.0 }
                Text(
                    "الإجمالي: ${fmt(totalBascules + totalCards)} جنيه · الرصيد بعد الخصم: ${fmt(ledger.currentBalance - totalBascules - totalCards)} جنيه",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (message.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(message, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(10.dp))
                Button(onClick = { validateAndSave() }, modifier = Modifier.fillMaxWidth()) { Text("حفظ ومشاركة البيان") }
            }
        }

        item {
            Text("آخر الحركات (${ledger.entries.size})", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        }
        items(ledger.entries.take(20).size) { index ->
            val entry = ledger.entries[index]
            Card2 {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text(fmtDate(entry.date), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "خصم ${fmt(entry.totalDeducted)} · الباقي ${fmt(entry.balanceAfter)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (entry.notes.isNotBlank()) {
                            Text(entry.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Row {
                        TextButton(onClick = { shareAfter = entry }) { Text("مشاركة") }
                        TextButton(onClick = { deleteId = entry.id }) {
                            Text("حذف", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }

    if (showCustody) {
        AlertDialog(
            onDismissRequest = { showCustody = false },
            title = { Text("تسوية العهدة") },
            text = {
                Column {
                    Text("أدخل مبلغ العهدة الجديد ليُعتمد مباشرة بدلاً من الرصيد السابق.")
                    OutlinedTextField(
                        value = custodyInput,
                        onValueChange = { custodyInput = it.filter { ch -> ch.isDigit() || ch == '.' } },
                        label = { Text("مبلغ العهدة (جنيه)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val value = custodyInput.toDoubleOrNull()
                    if (value == null || value < 0) {
                        message = "أدخل مبلغاً صحيحاً."
                    } else {
                        ledger = BasculeStore.setFixedCustody(context, store.phone, value)
                        message = "تم ضبط رصيد العهدة إلى ${fmt(value)} جنيه."
                    }
                    showCustody = false
                }) { Text("حفظ", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showCustody = false }) { Text("إلغاء") } }
        )
    }

    deleteId?.let { id ->
        val entry = ledger.entries.firstOrNull { it.id == id }
        AlertDialog(
            onDismissRequest = { deleteId = null },
            title = { Text("حذف حركة") },
            text = {
                Text(
                    "هتحذف حركة بتاريخ ${fmtDate(entry?.date ?: "")} بإجمالي مخصوم ${fmt(entry?.totalDeducted ?: 0.0)} جنيه وهيرجع الرصيد للعهدة. متأكد؟"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    ledger = BasculeStore.deleteEntry(context, store.phone, id)
                    deleteId = null
                    message = "تم حذف الحركة وإرجاع الرصيد."
                }) { Text("حذف وإرجاع الرصيد", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { deleteId = null }) { Text("إلغاء") } }
        )
    }

    shareAfter?.let { entry ->
        AlertDialog(
            onDismissRequest = { shareAfter = null },
            title = { Text("مشاركة البيان") },
            text = { Text("هيتم نسخ نص البيان وفتح شيت المشاركة مع صور الإيصالات.") },
            confirmButton = {
                TextButton(onClick = {
                    shareEntry(context, entry)
                    shareAfter = null
                }) { Text("مشاركة", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { shareAfter = null }) { Text("لاحقًا") } }
        )
    }
}

private data class RowDraft(
    val name: String = "",
    val amount: String = "",
    val photos: List<String> = emptyList()
)

@Composable
private fun RowEditor(draft: RowDraft, nameLabel: String, onChange: (RowDraft?) -> Unit) {
    val context = LocalContext.current
    var name by remember(draft) { mutableStateOf(draft.name) }
    var amount by remember(draft) { mutableStateOf(draft.amount) }
    var photos by remember(draft) { mutableStateOf(draft.photos) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            try {
                val file = ProofImage.prepare(context, uri)
                photos = photos + file.absolutePath
                onChange(draft.copy(name = name, amount = amount, photos = photos))
            } catch (_: Exception) {
            }
        }
    }
    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it
                    onChange(draft.copy(name = it, amount = amount, photos = photos))
                },
                label = { Text(nameLabel) },
                modifier = Modifier.weight(1f),
                singleLine = true
            )
            Spacer(Modifier.width(6.dp))
            OutlinedTextField(
                value = amount,
                onValueChange = {
                    amount = it.filter { ch -> ch.isDigit() || ch == '.' }
                    onChange(draft.copy(name = name, amount = amount, photos = photos))
                },
                label = { Text("المبلغ") },
                modifier = Modifier.width(110.dp),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { picker.launch("image/*") }) {
                Text(if (photos.isEmpty()) "إرفاق إيصال" else "إضافة صورة (${photos.size})")
            }
            photos.forEach { path ->
                val bmp = remember(path) { BitmapFactory.decodeFile(path) }
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "إيصال",
                        modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).padding(end = 4.dp),
                        contentScale = ContentScale.Crop
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { onChange(null) }) {
                Text("مسح الصف", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun DateRow(iso: String, onChange: (String) -> Unit) {
    val parts = iso.split("-")
    var day by remember(iso) { mutableStateOf(parts.getOrElse(2) { "" }) }
    var month by remember(iso) { mutableStateOf(parts.getOrElse(1) { "" }) }
    var year by remember(iso) { mutableStateOf(parts.getOrElse(0) { "" }) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = day,
            onValueChange = { day = it.filter { ch -> ch.isDigit() }.take(2); push(day, month, year, onChange) },
            label = { Text("يوم") }, modifier = Modifier.width(74.dp), singleLine = true
        )
        Spacer(Modifier.width(6.dp))
        OutlinedTextField(
            value = month,
            onValueChange = { month = it.filter { ch -> ch.isDigit() }.take(2); push(day, month, year, onChange) },
            label = { Text("شهر") }, modifier = Modifier.width(74.dp), singleLine = true
        )
        Spacer(Modifier.width(6.dp))
        OutlinedTextField(
            value = year,
            onValueChange = { year = it.filter { ch -> ch.isDigit() }.take(4); push(day, month, year, onChange) },
            label = { Text("سنة") }, modifier = Modifier.width(96.dp), singleLine = true
        )
        Spacer(Modifier.width(8.dp))
        TextButton(onClick = {
            val today = todayIso()
            day = today.substring(8, 10)
            month = today.substring(5, 7)
            year = today.substring(0, 4)
            onChange(today)
        }) { Text("النهاردة") }
    }
}

private fun push(day: String, month: String, year: String, onChange: (String) -> Unit) {
    val d = day.toIntOrNull() ?: return
    val m = month.toIntOrNull() ?: return
    val y = year.toIntOrNull() ?: return
    if (d in 1..31 && m in 1..12 && y in 2000..2100) {
        onChange(String.format(Locale.US, "%04d-%02d-%02d", y, m, d))
    }
}

@Composable
private fun Card2(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(14.dp)
    ) { content() }
}

private fun fmt(value: Double): String {
    val rounded = Math.round(value * 100.0) / 100.0
    return if (rounded == Math.floor(rounded)) rounded.toLong().toString() else String.format(Locale.US, "%.2f", rounded)
}

private fun fmtDate(iso: String): String {
    val parts = iso.split("-")
    return if (parts.size == 3) "${parts[2]}/${parts[1]}/${parts[0]}" else iso
}

private fun todayIso(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

private fun nowIso(): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).format(Date())

/**
 * The statement text, line for line as the web builds it, plus the receipt images themselves.
 */
private fun shareEntry(context: Context, entry: BasculeEntry) {
    val lines = mutableListOf<String>()
    lines.add("التاريخ : ${fmtDate(entry.date)}")
    lines.add("الباقي من اخر اوردر : ${fmt(entry.balanceBefore)} جنيه")
    entry.bascules.forEach { row ->
        lines.add("بسكول ${row.name} : ${fmt(row.amount)} جنيه")
    }
    entry.cards.forEach { row ->
        if (row.name.isBlank()) lines.add("كارتات : ${fmt(row.amount)} جنيه")
        else lines.add("كارتات ${row.name} : ${fmt(row.amount)} جنيه")
    }
    lines.add("باقي : ${fmt(entry.balanceAfter)} جنيه")
    if (entry.notes.isNotBlank()) lines.add("ملاحظات: ${entry.notes}")
    val text = lines.joinToString("\n")

    val uris = mutableListOf<Uri>()
    entry.bascules.forEachIndexed { rowIndex, row ->
        row.photos.forEachIndexed { photoIndex, path ->
            uriFor(context, path)?.let { uris.add(it) }
        }
    }
    entry.cards.forEach { row ->
        row.photos.forEach { path ->
            uriFor(context, path)?.let { uris.add(it) }
        }
    }

    try {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("TAGADDOD", text))
    } catch (_: Exception) {
    }

    val intent = if (uris.size > 1) {
        Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }
    } else if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).apply {
            type = "image/*"
            putExtra(Intent.EXTRA_STREAM, uris.first())
        }
    } else {
        Intent(Intent.ACTION_SEND).apply { type = "text/plain" }
    }
    intent.putExtra(Intent.EXTRA_TEXT, text)
    intent.putExtra(Intent.EXTRA_TITLE, "مصاريف ${fmtDate(entry.date)}")
    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(intent, "مصاريف ${fmtDate(entry.date)}"))
}

private fun uriFor(context: Context, path: String): Uri? {
    return try {
        val file = File(path)
        if (!file.exists()) null
        else FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
    } catch (_: Exception) {
        null
    }
}
