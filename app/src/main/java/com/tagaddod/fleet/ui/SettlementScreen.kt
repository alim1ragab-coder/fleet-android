package com.tagaddod.fleet.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import androidx.core.content.FileProvider
import com.tagaddod.fleet.data.Api
import com.tagaddod.fleet.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** تسوية العهدة: the day's cash, item by item, with the paper-form image it shares. */
@Composable
fun SettlementScreen(store: Store, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // The share image follows the app's theme, the way the web picks its palette.
    val palette = if (isSystemInDarkTheme()) SettlementImage.Palette.NIGHT else SettlementImage.Palette.CREAM

    var date by remember { mutableStateOf(todayIso()) }
    var received by remember { mutableStateOf("") }
    var prior by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var done by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    val items = remember { mutableStateListOf<ItemDraft>() }

    val receivedValue = received.toDoubleOrNull() ?: 0.0
    val priorValue = prior.toDoubleOrNull() ?: 0.0
    val spent = items.sumOf { (it.amount.toDoubleOrNull() ?: 0.0) + (it.gratuity.toDoubleOrNull() ?: 0.0) }
    val totalCash = receivedValue + priorValue
    val remaining = totalCash - spent

    fun submit() {
        error = ""
        done = ""
        if (date.isBlank()) {
            error = "اختر تاريخ التسوية."
            return
        }
        if (receivedValue < 0 || priorValue < 0) {
            error = "أدخل مبالغ صحيحة غير سالبة للمبلغ المستلم والرصيد السابق."
            return
        }
        val validItems = items.filter { it.name.isNotBlank() || it.amount.isNotBlank() }
        if (validItems.isEmpty()) {
            error = "أكمل البيان والمبلغ، وتأكد من صحة قيمة الإكرامية."
            return
        }
        if (validItems.size > 100) {
            error = "لا يمكن إضافة أكثر من 100 بند في التسوية."
            return
        }
        val token = store.token ?: run { error = "سجّل الدخول الأول."; return }
        saving = true
        val expenses = JSONArray()
        validItems.forEach { item ->
            expenses.put(
                JSONObject()
                    .put("name", item.name.trim())
                    .put("amount", item.amount.toDoubleOrNull() ?: 0.0)
                    .put("gratuity", item.gratuity.toDoubleOrNull() ?: 0.0)
            )
        }
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    Api.addSettlement(
                        token = token,
                        date = date,
                        receivedToday = receivedValue,
                        priorBalance = priorValue,
                        totalCash = totalCash,
                        expenses = expenses,
                        spent = spent,
                        remaining = remaining
                    )
                }
                done = "تم حفظ التسوية. جاري تجهيز الصورة."
                val bitmap = SettlementImage.render(
                    ctx = context,
                    dateIso = date,
                    repName = store.name.ifBlank { store.phone },
                    receivedToday = receivedValue,
                    priorBalance = priorValue,
                    lines = validItems.filter { (it.amount.toDoubleOrNull() ?: 0.0) >= 0 }.map {
                        SettlementImage.Line(it.name.trim(), it.amount.toDoubleOrNull() ?: 0.0)
                    },
                    gratuities = validItems.filter { (it.gratuity.toDoubleOrNull() ?: 0.0) > 0 }.map {
                        SettlementImage.Line("إكرامية ${it.name.trim()}", it.gratuity.toDoubleOrNull() ?: 0.0)
                    },
                    palette = palette
                )
                shareImage(context, bitmap, "تسوية_العهدة_$date.png")
                items.clear()
                received = ""
                prior = ""
            } catch (e: Exception) {
                error = e.message ?: "تعذر حفظ التسوية."
            } finally {
                saving = false
            }
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = "رجوع") }
                Text("تسوية العهدة", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            }
        }

        item {
            Column(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp)).padding(14.dp)
            ) {
                SettleDateRow(date) { date = it }
                Spacer(Modifier.height(6.dp))
                Text(
                    "المندوب: ${store.name.ifBlank { store.phone }}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = received, onValueChange = { received = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text("المبلغ المستلم اليوم") }, modifier = Modifier.weight(1f), singleLine = true
                    )
                    OutlinedTextField(
                        value = prior, onValueChange = { prior = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text("المتبقي من رحلات سابقة") }, modifier = Modifier.weight(1f), singleLine = true
                    )
                }
            }
        }

        item {
            Column(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp)).padding(14.dp)
            ) {
                Text("البنود", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                items.forEachIndexed { index, item ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = item.name,
                            onValueChange = { items[index] = item.copy(name = it) },
                            label = { Text("البيان / العميل") },
                            modifier = Modifier.weight(1f), singleLine = true
                        )
                        Spacer(Modifier.width(6.dp))
                        OutlinedTextField(
                            value = item.amount,
                            onValueChange = { items[index] = item.copy(amount = it.filter { c -> c.isDigit() || c == '.' }) },
                            label = { Text("المبلغ") }, modifier = Modifier.width(96.dp), singleLine = true
                        )
                        OutlinedTextField(
                            value = item.gratuity,
                            onValueChange = { items[index] = item.copy(gratuity = it.filter { c -> c.isDigit() || c == '.' }) },
                            label = { Text("إكرامية") }, modifier = Modifier.width(96.dp), singleLine = true
                        )
                        TextButton(onClick = { items.removeAt(index) }) {
                            Text("حذف", fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                TextButton(onClick = { items.add(ItemDraft()) }) { Text("إضافة بند") }
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("إجمالي النقدية: ${fmt(totalCash)}", style = MaterialTheme.typography.labelMedium)
                    Text("المصروفات: ${fmt(spent)}", style = MaterialTheme.typography.labelMedium)
                }
                Text(
                    "الرصيد المتبقي: ${fmt(remaining)} جنيه",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                if (error.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                if (done.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(done, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(10.dp))
                Button(onClick = { submit() }, enabled = !saving, modifier = Modifier.fillMaxWidth()) {
                    Text(if (saving) "جاري الحفظ..." else "حفظ ومشاركة التسوية")
                }
            }
        }
    }
}

private data class ItemDraft(
    val name: String = "",
    val amount: String = "",
    val gratuity: String = ""
)

@Composable
private fun SettleDateRow(iso: String, onChange: (String) -> Unit) {
    val parts = iso.split("-")
    var day by remember(iso) { mutableStateOf(parts.getOrElse(2) { "" }) }
    var month by remember(iso) { mutableStateOf(parts.getOrElse(1) { "" }) }
    var year by remember(iso) { mutableStateOf(parts.getOrElse(0) { "" }) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = day, onValueChange = { day = it.filter { c -> c.isDigit() }.take(2); pushSettle(day, month, year, onChange) },
            label = { Text("يوم") }, modifier = Modifier.width(74.dp), singleLine = true
        )
        Spacer(Modifier.width(6.dp))
        OutlinedTextField(
            value = month, onValueChange = { month = it.filter { c -> c.isDigit() }.take(2); pushSettle(day, month, year, onChange) },
            label = { Text("شهر") }, modifier = Modifier.width(74.dp), singleLine = true
        )
        Spacer(Modifier.width(6.dp))
        OutlinedTextField(
            value = year, onValueChange = { year = it.filter { c -> c.isDigit() }.take(4); pushSettle(day, month, year, onChange) },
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

private fun pushSettle(day: String, month: String, year: String, onChange: (String) -> Unit) {
    val d = day.toIntOrNull() ?: return
    val m = month.toIntOrNull() ?: return
    val y = year.toIntOrNull() ?: return
    if (d in 1..31 && m in 1..12 && y in 2000..2100) {
        onChange(String.format(Locale.US, "%04d-%02d-%02d", y, m, d))
    }
}

private fun shareImage(context: Context, bitmap: Bitmap, name: String) {
    val file = File(context.cacheDir, name)
    FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    val uri: Uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TITLE, "تسوية العهدة")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "تسوية العهدة"))
}

private fun todayIso(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

private fun fmt(value: Double): String {
    val rounded = Math.round(value * 100.0) / 100.0
    return if (rounded == Math.floor(rounded)) rounded.toLong().toString() else String.format(Locale.US, "%.2f", rounded)
}
