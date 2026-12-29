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
import androidx.core.content.FileProvider
import com.tagaddod.fleet.data.Api
import com.tagaddod.fleet.data.Store
import com.tagaddod.fleet.data.XlsxWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * السجلات: the month at a glance, then the rep's trips and the extra days behind those numbers.
 * Tapping a rep's card opens that rep's trips, per the brief.
 */
@Composable
fun RecordsScreen(store: Store, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var view by remember { mutableStateOf("home") }
    var month by remember { mutableStateOf(SimpleDateFormat("yyyy-MM", Locale.US).format(Date())) }
    var rows by remember { mutableStateOf(Api.RecordsSnapshot()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var selectedRep by remember { mutableStateOf<String?>(null) }
    var showQuantities by remember { mutableStateOf(false) }
    var decide by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    var search by remember { mutableStateOf("") }
    var fromDate by remember { mutableStateOf("") }
    var toDate by remember { mutableStateOf("") }

    fun load() {
        val token = store.token ?: return
        loading = true
        error = ""
        scope.launch {
            try {
                rows = withContext(Dispatchers.IO) { Api.records(token) }
            } catch (e: Exception) {
                error = e.message ?: "تعذر تحميل السجلات."
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) { load() }

    val monthStart = "$month-01"
    val monthEnd = "$month-" + String.format(Locale.US, "%02d", daysInMonth(month))
    val monthTrips = rows.trips.filter { it.date in monthStart..monthEnd }
    val monthExtras = rows.extras.filter { it.date in monthStart..monthEnd }
    val monthClosings = rows.closings.filter { it.date in monthStart..monthEnd }
    val repNames = (monthTrips.map { it.repName } + monthExtras.map { it.repName }).filter { it.isNotBlank() }.distinct()

    fun exportTrips() {
        val list = if (selectedRep != null) monthTrips.filter { it.repName == selectedRep } else monthTrips
        val file = File(context.cacheDir, "تقرير_رحلات_المناديب_${monthStart}_${monthEnd}.xlsx")
        XlsxWriter.write(
            file = file,
            sheetName = "الرحلات",
            header = listOf("التاريخ", "المندوب", "المكان", "العميل", "البدل"),
            rows = list.map { listOf(it.date, it.repName, it.place, it.client, it.allowance) }
        )
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "تقرير الرحلات"))
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { if (view == "home") onBack() else { view = "home"; selectedRep = null } }) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = "رجوع")
                }
                Text(
                    when (view) {
                        "trips" -> "الرحلات" + (selectedRep?.let { " · $it" } ?: "")
                        "extra" -> "الأيام الإضافية"
                        else -> "السجلات"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        if (error.isNotBlank()) {
            item { Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }

        when (view) {
            "home" -> {
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("home" to "الملخص", "trips" to "الرحلات", "extra" to "الإضافي").forEach { (id, label) ->
                            TextButton(onClick = { view = id; selectedRep = null }) {
                                Text(
                                    label,
                                    color = if (view == id) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = if (view == id) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
                item { MonthPicker(month) { month = it } }
                item {
                    Column(
                        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp)).padding(14.dp)
                    ) {
                        Text(
                            if (store.role == "admin") "ملخص الشهر كله" else "ملخصك أنت · ${store.name}",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            "إحصائيات ${if (store.role == "admin") "جميع المناديب" else "حسابك فقط"} خلال ${monthLabel(month)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatBox("أيام بدل السفر", monthTrips.size.toString(), "الإجمالي: ${fmt(monthTrips.sumOf { it.allowance })} جنيه", Modifier.weight(1f))
                            StatBox("إضافي معتمد", monthExtras.count { it.status == "approved" }.toString(), "تمت الموافقة عليها", Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatBox("إضافي معلّق", monthExtras.count { it.status == "pending" }.toString(), "بانتظار المراجعة", Modifier.weight(1f))
                            StatBox(
                                "الكميات المستلمة",
                                fmt(monthClosings.sumOf { it.received }),
                                "من ${monthClosings.size} تقفيل",
                                Modifier.weight(1f)
                            )
                        }
                        TextButton(onClick = { showQuantities = true }) { Text("التفاصيل", fontSize = 12.sp) }
                    }
                }
                item {
                    Column(
                        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp)).padding(14.dp)
                    ) {
                        Text("المناديب في الشهر", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        Text(
                            "دوس على اسم المندوب تفتح رحلاته.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        if (repNames.isEmpty()) {
                            Text("مفيش حركة في الشهر ده.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        repNames.forEach { rep ->
                            val trips = monthTrips.filter { it.repName == rep }
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(rep, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    Text(
                                        "${trips.size} رحلة · ${fmt(trips.sumOf { it.allowance })} جنيه بدل",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(onClick = {
                                    selectedRep = rep
                                    view = "trips"
                                }) { Text("رحلاته", fontSize = 12.sp) }
                            }
                        }
                    }
                }
                item {
                    val clientCounts = monthTrips.groupingBy { it.client }.eachCount().entries.sortedByDescending { it.value }.take(6)
                    val regionCounts = monthTrips.groupingBy { it.place }.eachCount().entries.sortedByDescending { it.value }.take(6)
                    Column(
                        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp)).padding(14.dp)
                    ) {
                        Text("أكثر العملاء زيارةً في الشهر", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        if (clientCounts.isEmpty()) {
                            Text("مفيش زيارات مسجلة.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        clientCounts.forEach { entry ->
                            BarRow(entry.key, entry.value, monthTrips.size)
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("أكثر المناطق سفرًا في الشهر", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        regionCounts.forEach { entry -> BarRow(entry.key, entry.value, monthTrips.size) }
                    }
                }
            }

            "trips" -> {
                item {
                    Column(Modifier.fillMaxWidth()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = fromDate, onValueChange = { fromDate = it },
                                label = { Text("من تاريخ") }, modifier = Modifier.width(140.dp), singleLine = true
                            )
                            OutlinedTextField(
                                value = toDate, onValueChange = { toDate = it },
                                label = { Text("إلى تاريخ") }, modifier = Modifier.width(140.dp), singleLine = true
                            )
                        }
                        OutlinedTextField(
                            value = search, onValueChange = { search = it },
                            label = { Text("بحث") },
                            placeholder = { Text("اسم المندوب أو العميل أو المكان...") },
                            modifier = Modifier.fillMaxWidth(), singleLine = true
                        )
                        Row {
                            TextButton(onClick = { exportTrips() }) { Text("تصدير Excel", fontSize = 12.sp) }
                            TextButton(onClick = { load() }) { Text("تحديث", fontSize = 12.sp) }
                        }
                    }
                }
                val filtered = monthTrips.filter { trip ->
                    (selectedRep == null || trip.repName == selectedRep) &&
                        (fromDate.isBlank() || trip.date >= fromDate) &&
                        (toDate.isBlank() || trip.date <= toDate) &&
                        (search.isBlank() || listOf(trip.repName, trip.client, trip.place).any { it.contains(search, true) })
                }
                if (filtered.isEmpty()) {
                    item { Text("مفيش رحلات مطابقة.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                items(filtered.size) { index ->
                    val trip = filtered[index]
                    Row(
                        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp)).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("${fmtDate(trip.date)} · ${trip.repName}", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text(
                                "${trip.place} · ${trip.client}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text("${fmt(trip.allowance)} ج", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        TextButton(onClick = { decide = Triple("trip", trip.id, trip.repName) }) {
                            Text("حذف", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            "extra" -> {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("pending" to "معلّق", "approved" to "معتمد", "rejected" to "مرفوض").forEach { (id, label) ->
                            TextButton(onClick = { search = "" }) { Text(label, fontSize = 12.sp) }
                        }
                    }
                }
                val extras = monthExtras.filter { selectedRep == null || it.repName == selectedRep }
                if (extras.isEmpty()) {
                    item { Text("مفيش أيام إضافية في الشهر ده.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                items(extras.size) { index ->
                    val extra = extras[index]
                    Column(
                        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp)).padding(12.dp)
                    ) {
                        Text("${fmtDate(extra.date)} · ${extra.repName}", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(extra.reason, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            when (extra.status) {
                                "approved" -> "معتمد"
                                "rejected" -> "مرفوض"
                                else -> "معلّق"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (extra.status == "pending") {
                            Row {
                                TextButton(onClick = { decide = Triple("approve", extra.id, extra.repName) }) { Text("قبول", fontSize = 12.sp) }
                                TextButton(onClick = { decide = Triple("reject", extra.id, extra.repName) }) {
                                    Text("رفض", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showQuantities) {
        AlertDialog(
            onDismissRequest = { showQuantities = false },
            title = { Text("تفاصيل الكميات المستلمة (${monthClosings.size})") },
            text = {
                LazyColumn(Modifier.height(320.dp)) {
                    items(monthClosings.size) { index ->
                        val row = monthClosings[index]
                        Column(Modifier.padding(vertical = 4.dp)) {
                            Text("${fmtDate(row.date)} · ${row.client}", style = MaterialTheme.typography.labelMedium)
                            Text(
                                "عربية ${row.vehicle} · مطلوب ${fmt(row.order)} · مستلم ${fmt(row.received)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showQuantities = false }) { Text("تمام") } }
        )
    }

    decide?.let { (kind, id, rep) ->
        val token = store.token
        AlertDialog(
            onDismissRequest = { decide = null },
            title = { Text(if (kind == "trip") "حذف رحلة" else if (kind == "approve") "قبول يوم إضافي" else "رفض يوم إضافي") },
            text = {
                Text(
                    when (kind) {
                        "trip" -> "هتحذف رحلة للمندوب $rep والبدل هينقص. متأكد؟"
                        "approve" -> "هتقبل اليوم الإضافي للمندوب $rep. متأكد؟"
                        else -> "هترفض اليوم الإضافي للمندوب $rep. متأكد؟"
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    decide = null
                    if (token == null) return@TextButton
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                when (kind) {
                                    "trip" -> Api.deleteTrip(token, id)
                                    "approve" -> Api.reviewExtra(token, id, "approved")
                                    else -> Api.reviewExtra(token, id, "rejected")
                                }
                            }
                            load()
                        } catch (e: Exception) {
                            error = e.message ?: "تعذر تنفيذ العملية."
                        }
                    }
                }) { Text("تأكيد", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { decide = null }) { Text("إلغاء") } }
        )
    }
}

@Composable
private fun StatBox(title: String, value: String, sub: String, modifier: Modifier = Modifier) {
    Column(
        modifier.background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)).padding(10.dp)
    ) {
        Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun BarRow(label: String, value: Int, total: Int) {
    val share = if (total > 0) value.toFloat() / total else 0f
    Column(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label.ifBlank { "بدون اسم" }, style = MaterialTheme.typography.labelMedium)
            Text("$value · ${(share * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(3.dp))
        Row(
            Modifier.fillMaxWidth().height(6.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp))
        ) {
            Spacer(
                Modifier.fillMaxWidth(share.coerceIn(0.02f, 1f)).height(6.dp)
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp))
            )
        }
    }
}

@Composable
private fun MonthPicker(month: String, onChange: (String) -> Unit) {
    var year by remember(month) { mutableStateOf(month.take(4).toIntOrNull() ?: 2026) }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { year -= 1; onChange(String.format(Locale.US, "%04d-%s", year, month.substring(5))) }) { Text("-") }
            Text(monthLabel(month), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = { year += 1; onChange(String.format(Locale.US, "%04d-%s", year, month.substring(5))) }) { Text("+") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("01", "02", "03", "04", "05", "06").forEach { m ->
                TextButton(onClick = { onChange("${month.take(4)}-$m") }) {
                    Text(monthName(m.toInt()), fontSize = 11.sp, color = if (month.endsWith(m)) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("07", "08", "09", "10", "11", "12").forEach { m ->
                TextButton(onClick = { onChange("${month.take(4)}-$m") }) {
                    Text(monthName(m.toInt()), fontSize = 11.sp, color = if (month.endsWith(m)) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private fun monthName(m: Int): String = listOf(
    "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
    "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"
).getOrElse(m - 1) { "" }

private fun monthLabel(month: String): String =
    monthName(month.substring(5, 7).toIntOrNull() ?: 1) + " " + month.take(4)

private fun daysInMonth(month: String): Int {
    val cal = Calendar.getInstance()
    cal.set(Calendar.YEAR, month.take(4).toIntOrNull() ?: 2026)
    cal.set(Calendar.MONTH, (month.substring(5, 7).toIntOrNull() ?: 1) - 1)
    return cal.getActualMaximum(Calendar.DAY_OF_MONTH)
}

private fun fmtDate(iso: String): String {
    val parts = iso.split("-")
    return if (parts.size == 3) "${parts[2]}/${parts[1]}/${parts[0]}" else iso
}

private fun fmt(value: Double): String {
    val rounded = Math.round(value * 100.0) / 100.0
    return if (rounded == Math.floor(rounded)) rounded.toLong().toString() else String.format(Locale.US, "%.2f", rounded)
}
